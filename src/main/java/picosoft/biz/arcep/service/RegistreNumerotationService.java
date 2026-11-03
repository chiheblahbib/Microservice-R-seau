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
import picosoft.biz.arcep.service.dto.ImportRegistreDTO;
import picosoft.biz.arcep.service.dto.RegistreNumerotationDTO;
import picosoft.biz.arcep.service.dto.RessourceRegistreDTO;
import picosoft.biz.arcep.service.dto.RessourceAttribueeDTO;
import picosoft.biz.arcep.service.mapper.RegistreNumerotationMapper;

import javax.transaction.Transactional;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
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
 * Decisions du 02/11/2026 : une ressource inscrite au registre (hors RETIRE) ne peut plus
 * etre attribuee a l'Etude (exigerHorsRegistre) ; une ressource seulement portee par un
 * autre dossier en cours reste un avertissement. Les ressources attribuees avant la
 * plateforme entrent par ajouter et importer, reserves au Chef Centre.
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
    private static final String DEJA_INSCRITE = "REGISTRE.ERROR.RESSOURCE_DEJA_INSCRITE";

    /** Le service d'une ligne reprise des fichiers de la DRRRS, quand le fichier n'en dit rien. */
    private static final String SERVICE_REPRISE = "Reprise des attributions anterieures";
    private static final int LONGUEUR_COLONNE = 255;
    private static final DateTimeFormatter DATE_FRANCAISE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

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

    /**
     * Refuse les ressources deja inscrites au registre (hors RETIRE) et hors de ce dossier.
     * Les numeros courts et les numeros d'urgence occupent le meme plan.
     */
    public void exigerHorsRegistre(TypeRessourceNumerotation typeDossier, Long demandeId, Collection<String> ressources) {
        Set<String> cherchees = new HashSet<>();
        for (String r : ressources == null ? List.<String>of() : ressources) {
            String code = FormesNumerotation.sansEspaces(r);
            if (estRenseigne(code)) {
                cherchees.add(code);
            }
        }
        if (cherchees.isEmpty()) {
            return;
        }
        Set<String> vues = new HashSet<>();
        List<String> prises = new ArrayList<>();
        for (RegistreNumerotation r : registreNumerotationRepository.findHors(planDe(typeDossier), typeDossier,
                demandeId == null ? -1L : demandeId)) {
            String code = FormesNumerotation.sansEspaces(r.getCode());
            if (r.getStatut() != StatutRessourceNumerotation.RETIRE && cherchees.contains(code) && vues.add(code)) {
                prises.add(code + " (" + (estRenseigne(r.getOperateur()) ? r.getOperateur() : "operateur inconnu")
                        + (estRenseigne(r.getReferenceDossier()) ? ", " + r.getReferenceDossier() : "") + ")");
            }
        }
        if (!prises.isEmpty()) {
            throw new BadRequestAlertException("Deja inscrit au registre, ne peut pas etre attribue de nouveau : "
                    + String.join(", ", prises), ENTITE, DEJA_INSCRITE);
        }
    }

    /** Inscrit une ressource attribuee avant la plateforme. Reserve au Chef Centre. */
    public RegistreNumerotationDTO ajouter(RessourceRegistreDTO ressource) {
        List<RegistreNumerotation> inscrites = new ArrayList<>();
        ImportRegistreDTO resultat = traiter(java.util.Collections.singletonList(ressource), false, inscrites);
        if (resultat.getErreurs() > 0) {
            throw new BadRequestAlertException(resultat.getLignes().get(0).getMotif(), ENTITE, NON_VALIDE);
        }
        return registreNumerotationMapper.toDto(inscrites.get(0));
    }

    /**
     * Import d'une liste de ressources, reserve au Chef Centre. En simulation, rien n'est
     * ecrit. Sinon, tout ou rien : une seule ligne refusee, et aucune n'entre au registre.
     */
    public ImportRegistreDTO importer(List<RessourceRegistreDTO> lignes, boolean simulation) {
        return traiter(lignes, simulation, new ArrayList<>());
    }

    private ImportRegistreDTO traiter(List<RessourceRegistreDTO> lignes, boolean simulation,
                                      List<RegistreNumerotation> inscrites) {
        if (!estChefCentre()) {
            throw new BadRequestAlertException("Seul le Chef Centre peut inscrire une ressource au registre",
                    ENTITE, NON_AUTORISE);
        }
        // Ce qui occupe deja le registre, plus ce que les lignes precedentes du fichier vont y mettre.
        Set<String> prises = new HashSet<>();
        for (RegistreNumerotation r : registreNumerotationRepository.findAll()) {
            if (r.getStatut() != StatutRessourceNumerotation.RETIRE && r.getTypeRessource() != null) {
                prises.add(cleDePlan(r.getTypeRessource(), FormesNumerotation.sansEspaces(r.getCode())));
            }
        }

        ImportRegistreDTO resultat = new ImportRegistreDTO();
        ZonedDateTime maintenant = ZonedDateTime.now();
        List<RegistreNumerotation> aInscrire = new ArrayList<>();
        int rang = 0;
        for (RessourceRegistreDTO d : lignes == null ? List.<RessourceRegistreDTO>of() : lignes) {
            rang++;
            String motif = null;
            RegistreNumerotation ligne = new RegistreNumerotation();
            try {
                remplir(ligne, d, maintenant);
                if (!prises.add(cleDePlan(ligne.getTypeRessource(), ligne.getCode()))) {
                    motif = "ressource deja inscrite au registre, ou presente deux fois dans le fichier";
                }
            } catch (IllegalArgumentException e) {
                motif = e.getMessage();
            }
            if (motif == null) {
                aInscrire.add(ligne);
            } else {
                resultat.setErreurs(resultat.getErreurs() + 1);
            }
            resultat.getLignes().add(new ImportRegistreDTO.Ligne(rang, d == null ? null : d.getTypeRessource(),
                    d == null ? null : d.getCode(), motif == null, motif));
        }
        if (!simulation && resultat.getErreurs() == 0 && !aInscrire.isEmpty()) {
            inscrites.addAll(registreNumerotationRepository.saveAll(aInscrire));
            resultat.setInseres(inscrites.size());
            log.info("{} ressource(s) inscrite(s) au registre par {}.", inscrites.size(), currentUser.nomPourCommentaire());
        }
        return resultat;
    }

    /** Lit et controle une ligne ; un refus sort en IllegalArgumentException, avec son motif. */
    private void remplir(RegistreNumerotation ligne, RessourceRegistreDTO d, ZonedDateTime maintenant) {
        if (d == null) {
            throw new IllegalArgumentException("ligne vide");
        }
        TypeRessourceNumerotation type = lireEnum(TypeRessourceNumerotation.class, d.getTypeRessource());
        if (type == null) {
            throw new IllegalArgumentException("type de ressource absent ou inconnu");
        }
        String code = FormesNumerotation.sansEspaces(d.getCode());
        if (!estRenseigne(code)) {
            throw new IllegalArgumentException("ressource absente");
        }
        String forme = formeInvalide(type, code);
        if (forme != null) {
            throw new IllegalArgumentException(code + " : forme attendue, " + forme);
        }
        if (!estRenseigne(d.getOperateur())) {
            throw new IllegalArgumentException("operateur absent");
        }
        StatutRessourceNumerotation statut = StatutRessourceNumerotation.ATTRIBUE;
        if (estRenseigne(d.getStatut())) {
            statut = lireEnum(StatutRessourceNumerotation.class, d.getStatut());
            if (statut == null || statut == StatutRessourceNumerotation.RETIRE) {
                throw new IllegalArgumentException("statut " + d.getStatut() + " : ATTRIBUE, ACTIF ou SUSPENDU attendu");
            }
        }
        for (String v : new String[] {d.getOperateur(), d.getOperateurRccm(), d.getFormat(), d.getReferenceDossier(), d.getService()}) {
            if (v != null && v.trim().length() > LONGUEUR_COLONNE) {
                throw new IllegalArgumentException("valeur trop longue (" + LONGUEUR_COLONNE + " caracteres au plus)");
            }
        }
        ligne.setTypeRessource(type);
        ligne.setCode(code);
        ligne.setFormat(nettoyer(d.getFormat()));
        ligne.setStatut(statut);
        ligne.setOperateur(d.getOperateur().trim());
        ligne.setOperateurRccm(nettoyer(d.getOperateurRccm()));
        ligne.setReferenceDossier(nettoyer(d.getReferenceDossier()));
        ligne.setDateAttribution(estRenseigne(d.getDateAttribution()) ? lireDate(d.getDateAttribution()) : maintenant);
        ligne.setService(estRenseigne(d.getService()) ? d.getService().trim() : SERVICE_REPRISE);
        ligne.setDateStatut(maintenant);
        ligne.setStatutModifiePar(currentUser.nomPourCommentaire());
    }

    /** La forme attendue si la ressource ne la respecte pas, sinon null. */
    private static String formeInvalide(TypeRessourceNumerotation type, String code) {
        switch (type) {
            case CODE_USSD:
                return DemandeUssdService.estCodeUssd(code) ? null : "*123# ou *123*4#";
            case MMSI:
                return FormesNumerotation.estMmsi(code) ? null : FormesNumerotation.FORME_MMSI;
            case CODE_ISPC:
                return FormesNumerotation.estCodeIspc(code) ? null : FormesNumerotation.FORME_ISPC;
            default:
                return FormesNumerotation.estChiffres(code) ? null : FormesNumerotation.FORME_CHIFFRES;
        }
    }

    private static List<TypeRessourceNumerotation> planDe(TypeRessourceNumerotation type) {
        return type == TypeRessourceNumerotation.NUMERO_COURT || type == TypeRessourceNumerotation.NUMERO_COURT_URGENCE
                ? List.of(TypeRessourceNumerotation.NUMERO_COURT, TypeRessourceNumerotation.NUMERO_COURT_URGENCE)
                : List.of(type);
    }

    private static String cleDePlan(TypeRessourceNumerotation type, String code) {
        return planDe(type).get(0) + "|" + code;
    }

    private static <E extends Enum<E>> E lireEnum(Class<E> classe, String valeur) {
        if (!estRenseigne(valeur)) {
            return null;
        }
        try {
            return Enum.valueOf(classe, valeur.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static ZonedDateTime lireDate(String valeur) {
        String v = valeur.trim();
        try {
            return (v.contains("/") ? LocalDate.parse(v, DATE_FRANCAISE) : LocalDate.parse(v)).atStartOfDay(ZoneId.systemDefault());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("date " + valeur + " : yyyy-MM-dd ou dd/MM/yyyy attendu");
        }
    }

    private static String nettoyer(String v) {
        return estRenseigne(v) ? v.trim() : null;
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
