package picosoft.biz.arcep.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import picosoft.biz.arcep.client.currentuser.model.CurrentUser;
import picosoft.biz.arcep.controller.errors.BadRequestAlertException;
import picosoft.biz.arcep.controller.errors.UssdErrors;
import picosoft.biz.arcep.domain.shared.Client;
import picosoft.biz.arcep.domain.ussd.CodeUssd;
import picosoft.biz.arcep.domain.ussd.CodeUssdAttribution;
import picosoft.biz.arcep.domain.ussd.DemandeUssd;
import picosoft.biz.arcep.domain.ussd.RegistreCodeUssd;
import picosoft.biz.arcep.domain.ussd.enumeration.StatutCodeUssd;
import picosoft.biz.arcep.repository.RegistreCodeUssdRepository;
import picosoft.biz.arcep.service.dto.RegistreCodeUssdDTO;
import picosoft.biz.arcep.service.mapper.RegistreCodeUssdMapper;

import javax.transaction.Transactional;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Le registre des codes USSD attribues par l'ARCEP.
 *
 * Decisions du 21/10/2026 :
 *   - les codes a attribuer sont saisis par le technicien a l'Etude technique, et
 *     valides par le circuit (validation du rapport, signatures) ;
 *   - ils entrent au registre a la CLOTURE du dossier, une seule fois ;
 *   - le Chef Centre, et lui seul, en change ensuite le statut, toujours avec un motif.
 */
@Service
@Transactional
public class RegistreCodeUssdService {

    private final Logger log = LoggerFactory.getLogger(RegistreCodeUssdService.class);

    /** Le role qui gere les statuts du registre (le meme nom que cote front). */
    static final String ROLE_GESTION = "role_chef_centre";

    private final RegistreCodeUssdRepository registreCodeUssdRepository;
    private final RegistreCodeUssdMapper registreCodeUssdMapper;
    private final CurrentUser currentUser;

    public RegistreCodeUssdService(RegistreCodeUssdRepository registreCodeUssdRepository,
                                   RegistreCodeUssdMapper registreCodeUssdMapper,
                                   CurrentUser currentUser) {
        this.registreCodeUssdRepository = registreCodeUssdRepository;
        this.registreCodeUssdMapper = registreCodeUssdMapper;
        this.currentUser = currentUser;
    }

    /**
     * Inscrit au registre les codes qu'un dossier clos attribue.
     *
     * Une seule fois par dossier : un second passage ne double pas les lignes, et ne
     * defait pas un statut que le Chef Centre aurait deja change. Les codes sont ceux
     * du tableau « Codes USSD a attribuer » ; un dossier anterieur, qui n'a que le code
     * attribue ligne a ligne sur ses codes sollicites, inscrit ceux-la.
     */
    public void inscrireAttributions(DemandeUssd demande) {
        if (demande == null || demande.getId() == null
                || registreCodeUssdRepository.existsByDemandeId(demande.getId())) {
            return;
        }

        List<String[]> attribues = new ArrayList<>();
        if (demande.getAttributions() != null && !demande.getAttributions().isEmpty()) {
            for (CodeUssdAttribution a : demande.getAttributions()) {
                attribues.add(new String[] {a.getCode(), a.getFormat()});
            }
        } else if (demande.getCodes() != null) {
            // Un dossier ancien n'a qu'un format pour tous ses codes (formatCodes) ; sinon
            // chaque ligne porte le sien.
            boolean formatParLigne = demande.getCodes().stream().anyMatch(c -> estRenseigne(c.getFormat()));
            for (CodeUssd c : demande.getCodes()) {
                attribues.add(new String[] {c.getCodeAttribue(),
                        formatParLigne ? c.getFormat() : demande.getFormatCodes()});
            }
        }

        Client titulaire = demande.getClient();
        String operateur = titulaire == null ? null
                : (estRenseigne(titulaire.getCompany()) ? titulaire.getCompany() : titulaire.getClientName());
        String rccm = titulaire == null ? null : titulaire.getTradeRegisterNumber();
        ZonedDateTime maintenant = ZonedDateTime.now();

        List<RegistreCodeUssd> lignes = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        for (String[] attribue : attribues) {
            String code = DemandeUssdService.normaliserCode(attribue[0]);
            if (code == null || !vus.add(code)) {
                continue;
            }
            RegistreCodeUssd ligne = new RegistreCodeUssd();
            ligne.setCode(code);
            ligne.setFormat(estRenseigne(attribue[1]) ? attribue[1].trim() : null);
            ligne.setStatut(StatutCodeUssd.ATTRIBUE);
            ligne.setOperateur(operateur);
            ligne.setOperateurRccm(rccm);
            ligne.setDemandeId(demande.getId());
            ligne.setReferenceDossier(demande.getReference());
            ligne.setDateAttribution(maintenant);
            ligne.setService(demande.getDescriptionServices());
            ligne.setDateStatut(maintenant);
            lignes.add(ligne);
        }
        if (lignes.isEmpty()) {
            log.warn("Dossier USSD {} clos sans code attribue : rien n'entre au registre.", demande.getReference());
            return;
        }
        registreCodeUssdRepository.saveAll(lignes);
        log.info("Dossier USSD {} clos : {} code(s) inscrit(s) au registre.", demande.getReference(), lignes.size());
    }

    /**
     * Le registre, filtre sur l'operateur (contient, sans tenir compte de la casse),
     * le statut et le code (contient, espaces ignores). Chaque filtre est facultatif.
     */
    public List<RegistreCodeUssdDTO> lister(String operateur, StatutCodeUssd statut, String code) {
        String operateurCherche = estRenseigne(operateur) ? operateur.trim().toLowerCase() : null;
        String codeCherche = DemandeUssdService.normaliserCode(code);
        return registreCodeUssdRepository.findAll(Sort.by(Sort.Order.asc("code"), Sort.Order.asc("id"))).stream()
                .filter(l -> statut == null || statut == l.getStatut())
                .filter(l -> operateurCherche == null
                        || (l.getOperateur() != null && l.getOperateur().toLowerCase().contains(operateurCherche)))
                .filter(l -> codeCherche == null || (l.getCode() != null && l.getCode().contains(codeCherche)))
                .map(registreCodeUssdMapper::toDto)
                .collect(Collectors.toList());
    }

    /**
     * Change le statut d'un code du registre. Reserve au Chef Centre, motif obligatoire ;
     * le registre garde le dernier changement : motif, date et auteur.
     */
    public RegistreCodeUssdDTO changerStatut(Long id, StatutCodeUssd statut, String motif) {
        if (!estChefCentre()) {
            throw new BadRequestAlertException(
                    "Seul le Chef Centre peut changer le statut d'un code du registre",
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_AUTHORIZED);
        }
        if (statut == null) {
            throw new BadRequestAlertException("Le nouveau statut du code est obligatoire",
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_VALID);
        }
        if (!estRenseigne(motif)) {
            throw new BadRequestAlertException("Le motif du changement de statut est obligatoire",
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_VALID);
        }
        RegistreCodeUssd ligne = registreCodeUssdRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(UssdErrors.OBJECT_NOT_FOUND,
                        UssdErrors.CLASS, UssdErrors.OBJECT_NOT_FOUND));
        ligne.setStatut(statut);
        ligne.setMotifStatut(motif.trim());
        ligne.setDateStatut(ZonedDateTime.now());
        ligne.setStatutModifiePar(currentUser.nomPourCommentaire());
        return registreCodeUssdMapper.toDto(registreCodeUssdRepository.save(ligne));
    }

    /**
     * Les lignes du registre qui ne viennent pas du dossier `demandeId`, tous statuts
     * confondus : DemandeUssdService.codesAttribuesAilleurs en tire les conflits.
     */
    public List<RegistreCodeUssd> lignesHors(Long demandeId) {
        return registreCodeUssdRepository.findHors(demandeId == null ? -1L : demandeId);
    }

    /**
     * Vrai si l'utilisateur courant a le role du Chef Centre : liste du kernel, sinon jeton
     * Keycloak (voir CurrentUser.aLeRole). Aucun service ne verifiait encore un role cote
     * serveur : la forme exacte de la liste du kernel n'est pas connue.
     */
    boolean estChefCentre() {
        return currentUser.aLeRole(ROLE_GESTION);
    }

    private static boolean estRenseigne(String v) {
        return v != null && !v.isBlank();
    }
}
