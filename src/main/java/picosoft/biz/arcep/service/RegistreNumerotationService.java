package picosoft.biz.arcep.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import picosoft.biz.arcep.client.currentuser.model.CurrentUser;
import picosoft.biz.arcep.controller.errors.BadRequestAlertException;
import picosoft.biz.arcep.domain.shared.Client;
import picosoft.biz.arcep.domain.shared.RegistreNumerotation;
import picosoft.biz.arcep.domain.shared.enumeration.StatutRessourceNumerotation;
import picosoft.biz.arcep.domain.shared.enumeration.TypeRessourceNumerotation;
import picosoft.biz.arcep.repository.RegistreNumerotationRepository;
import picosoft.biz.arcep.service.dto.RegistreNumerotationDTO;
import picosoft.biz.arcep.service.dto.RessourceAttribueeDTO;
import picosoft.biz.arcep.service.mapper.RegistreNumerotationMapper;

import javax.transaction.Transactional;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Le registre des ressources de numerotation attribuees par l'ARCEP (codes USSD, MMSI,
 * blocs PQ, numeros courts, numeros d'urgence, codes ISPC).
 *
 * Decisions du 21/10/2026 :
 *   - la ressource est saisie par le technicien a l'Etude technique, et validee par le
 *     circuit (validation du rapport, signatures) ;
 *   - elle entre au registre a la CLOTURE du dossier, une seule fois ;
 *   - le Chef Centre, et lui seul, en change ensuite le statut, toujours avec un motif ;
 *   - un registre commun a tous les types, filtre par type a l'ecran.
 *
 * Le service ne connait aucun type de dossier : chaque service de dossier lui donne ce
 * qu'il attribue (inscrire) et ce que ses autres dossiers portent (attribueesAilleurs).
 */
@Service
@Transactional
public class RegistreNumerotationService {

    private final Logger log = LoggerFactory.getLogger(RegistreNumerotationService.class);

    /** Le role qui gere les statuts du registre (le meme nom que cote front). */
    static final String ROLE_GESTION = "role_chef_centre";

    /** Les erreurs du registre, nommees comme celles des dossiers (UssdErrors...). */
    private static final String ENTITE = "REGISTRE.ERROR.CLASS";
    private static final String NON_AUTORISE = "REGISTRE.ERROR.OBJECT_NOT_AUTHORIZED";
    private static final String NON_VALIDE = "REGISTRE.ERROR.OBJECT_NOT_VALID";
    private static final String INTROUVABLE = "REGISTRE.ERROR.OBJECT_NOT_FOUND";

    /** Une ressource qu'un dossier clos attribue, et son format s'il en a un. */
    public record RessourceAInscrire(String code, String format) { }

    /** Une ressource portee par un dossier, pour le controle des conflits. */
    public record RessourceSurDossier(TypeRessourceNumerotation type, String code, Long demandeId,
                                      String reference, String activityName, Boolean endProcess,
                                      String operateur) { }

    private final RegistreNumerotationRepository registreNumerotationRepository;
    private final RegistreNumerotationMapper registreNumerotationMapper;
    private final CurrentUser currentUser;

    public RegistreNumerotationService(RegistreNumerotationRepository registreNumerotationRepository,
                                       RegistreNumerotationMapper registreNumerotationMapper,
                                       CurrentUser currentUser) {
        this.registreNumerotationRepository = registreNumerotationRepository;
        this.registreNumerotationMapper = registreNumerotationMapper;
        this.currentUser = currentUser;
    }

    /**
     * Inscrit au registre les ressources qu'un dossier clos attribue.
     *
     * Une seule fois par dossier (type et identifiant) : un second passage ne double pas
     * les lignes, et ne defait pas un statut que le Chef Centre aurait deja change. Une
     * ressource vide ou repetee est ignoree.
     */
    public void inscrire(TypeRessourceNumerotation type, Long demandeId, String reference,
                         Client titulaire, String service, List<RessourceAInscrire> ressources) {
        if (type == null || demandeId == null
                || registreNumerotationRepository.existsByTypeRessourceAndDemandeId(type, demandeId)) {
            return;
        }
        String operateur = operateurDe(titulaire);
        String rccm = titulaire == null ? null : titulaire.getTradeRegisterNumber();
        ZonedDateTime maintenant = ZonedDateTime.now();

        List<RegistreNumerotation> lignes = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        for (RessourceAInscrire r : ressources == null ? List.<RessourceAInscrire>of() : ressources) {
            String code = r == null || r.code() == null ? null : r.code().trim();
            if (code == null || code.isEmpty() || !vus.add(code)) {
                continue;
            }
            RegistreNumerotation ligne = new RegistreNumerotation();
            ligne.setTypeRessource(type);
            ligne.setCode(code);
            ligne.setFormat(estRenseigne(r.format()) ? r.format().trim() : null);
            ligne.setStatut(StatutRessourceNumerotation.ATTRIBUE);
            ligne.setOperateur(operateur);
            ligne.setOperateurRccm(rccm);
            ligne.setDemandeId(demandeId);
            ligne.setReferenceDossier(reference);
            ligne.setDateAttribution(maintenant);
            ligne.setService(estRenseigne(service) ? service.trim() : null);
            ligne.setDateStatut(maintenant);
            lignes.add(ligne);
        }
        if (lignes.isEmpty()) {
            log.warn("Dossier {} {} clos sans ressource attribuee : rien n'entre au registre.", type, reference);
            return;
        }
        registreNumerotationRepository.saveAll(lignes);
        log.info("Dossier {} {} clos : {} ressource(s) inscrite(s) au registre.", type, reference, lignes.size());
    }

    /**
     * Le registre, filtre sur le type, l'operateur (contient, sans tenir compte de la
     * casse), le statut et la ressource (contient, espaces ignores). Chaque filtre est
     * facultatif.
     */
    public List<RegistreNumerotationDTO> lister(TypeRessourceNumerotation type, String operateur,
                                                StatutRessourceNumerotation statut, String code) {
        String operateurCherche = estRenseigne(operateur) ? operateur.trim().toLowerCase() : null;
        String codeCherche = estRenseigne(code) ? code.replaceAll("\\s+", "") : null;
        return registreNumerotationRepository.findAll(Sort.by(Sort.Order.asc("typeRessource"),
                        Sort.Order.asc("code"), Sort.Order.asc("id"))).stream()
                .filter(l -> type == null || type == l.getTypeRessource())
                .filter(l -> statut == null || statut == l.getStatut())
                .filter(l -> operateurCherche == null
                        || (l.getOperateur() != null && l.getOperateur().toLowerCase().contains(operateurCherche)))
                .filter(l -> codeCherche == null || (l.getCode() != null && l.getCode().contains(codeCherche)))
                .map(registreNumerotationMapper::toDto)
                .collect(Collectors.toList());
    }

    /**
     * Change le statut d'une ressource du registre. Reserve au Chef Centre, motif
     * obligatoire ; le registre garde le dernier changement : motif, date et auteur.
     */
    public RegistreNumerotationDTO changerStatut(Long id, StatutRessourceNumerotation statut, String motif) {
        if (!estChefCentre()) {
            throw new BadRequestAlertException(
                    "Seul le Chef Centre peut changer le statut d'une ressource du registre",
                    ENTITE, NON_AUTORISE);
        }
        if (statut == null) {
            throw new BadRequestAlertException("Le nouveau statut est obligatoire", ENTITE, NON_VALIDE);
        }
        if (!estRenseigne(motif)) {
            throw new BadRequestAlertException("Le motif du changement de statut est obligatoire",
                    ENTITE, NON_VALIDE);
        }
        RegistreNumerotation ligne = registreNumerotationRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException("Ressource introuvable au registre",
                        ENTITE, INTROUVABLE));
        ligne.setStatut(statut);
        ligne.setMotifStatut(motif.trim());
        ligne.setDateStatut(ZonedDateTime.now());
        ligne.setStatutModifiePar(currentUser.nomPourCommentaire());
        return registreNumerotationMapper.toDto(registreNumerotationRepository.save(ligne));
    }

    /**
     * Les ressources de ces types deja attribuees hors du dossier (typeDossier, demandeId).
     *
     * Deux sources, la premiere l'emportant pour une meme ressource d'un meme dossier :
     *   1. le registre, hors ressources retirees -- une ressource RETIREE peut etre
     *      attribuee de nouveau ;
     *   2. `surDossiers`, ce que les autres dossiers portent (en cours, ou anterieurs au
     *      registre), tel que le service du type le lit dans ses tables.
     * Un dossier inscrit au registre n'est lu que la : ses ressources retirees ne
     * reviennent pas par la seconde source.
     */
    public List<RessourceAttribueeDTO> attribueesAilleurs(Collection<TypeRessourceNumerotation> types,
                                                          TypeRessourceNumerotation typeDossier, Long demandeId,
                                                          List<RessourceSurDossier> surDossiers) {
        Map<String, RessourceAttribueeDTO> parCle = new LinkedHashMap<>();
        Set<String> dossiersInscrits = new HashSet<>();

        for (RegistreNumerotation r : registreNumerotationRepository.findHors(types, typeDossier,
                demandeId == null ? -1L : demandeId)) {
            if (r.getDemandeId() != null) {
                dossiersInscrits.add(r.getTypeRessource() + "|" + r.getDemandeId());
            }
            if (r.getStatut() == StatutRessourceNumerotation.RETIRE) {
                continue;
            }
            parCle.putIfAbsent(r.getTypeRessource() + "|" + r.getCode() + "|" + r.getDemandeId(),
                    new RessourceAttribueeDTO(r.getCode(), r.getDemandeId(), r.getReferenceDossier(), null, true,
                            RessourceAttribueeDTO.ORIGINE_REGISTRE,
                            r.getStatut() == null ? null : r.getStatut().name(), r.getOperateur(),
                            r.getTypeRessource() == null ? null : r.getTypeRessource().name()));
        }
        for (RessourceSurDossier s : surDossiers == null ? List.<RessourceSurDossier>of() : surDossiers) {
            if (s == null || !estRenseigne(s.code()) || dossiersInscrits.contains(s.type() + "|" + s.demandeId())) {
                continue;
            }
            String code = s.code().trim();
            parCle.putIfAbsent(s.type() + "|" + code + "|" + s.demandeId(),
                    new RessourceAttribueeDTO(code, s.demandeId(), s.reference(), s.activityName(), s.endProcess(),
                            RessourceAttribueeDTO.ORIGINE_DOSSIER, null, s.operateur(),
                            s.type() == null ? null : s.type().name()));
        }
        return new ArrayList<>(parCle.values());
    }

    /** L'operateur d'un dossier : sa raison sociale, sinon le nom du titulaire. */
    public static String operateurDe(Client titulaire) {
        if (titulaire == null) {
            return null;
        }
        return estRenseigne(titulaire.getCompany()) ? titulaire.getCompany() : titulaire.getClientName();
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
