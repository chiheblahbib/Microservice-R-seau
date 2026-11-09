package picosoft.biz.arcep.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import picosoft.biz.arcep.Workflow.service.WorkflowService;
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
 *   - le Directeur DRRRS, et lui seul, en change ensuite le statut, toujours avec un motif (a
 *     l'origine le Directeur DRRRS, absent des circuits refaits depuis le 28/10/2026) ;
 *   - un registre commun a tous les types, filtre par type a l'ecran.
 *
 * Decisions du 02/11/2026 : une ressource inscrite au registre (hors RETIRE) ne peut plus
 * etre attribuee a l'Etude (exigerRessourcesLibres) ; une ressource seulement portee par un
 * autre dossier en cours reste un avertissement. Les ressources attribuees avant la
 * plateforme entrent par ajouter et importer, reserves au Directeur DRRRS.
 *
 * Decisions du 04/11/2026 (exigerRessourcesLibres) :
 *   - un renouvellement ou une modification reconduit la ressource de son titulaire ;
 *   - le premier dossier qui passe la derniere validation garde la ressource : apres elle, le
 *     circuit ne revient plus a l'Etude. Les autres y retournent en choisir une autre.
 *
 * Le service ne connait aucun type de dossier : chaque service de dossier lui donne ce
 * qu'il attribue (inscrire) et ce que ses autres dossiers portent (attribueesAilleurs).
 */
@Service
@Transactional
public class RegistreNumerotationService {

    private final Logger log = LoggerFactory.getLogger(RegistreNumerotationService.class);

    /** Le role qui gere les statuts du registre (le meme nom que cote front). */
    static final String ROLE_GESTION = "role_directeur_drrrs";

    /**
     * Les roles des agents qui font l'Etude technique (profils agent.infra.reseau et
     * agent.technique du front). Decision du 09/11/2026 : le registre ne se consulte qu'a
     * l'Etude -- ces agents, et le Directeur DRRRS qui le gere. Le demandeur qui depose en
     * ligne n'y a pas acces, ni les autres acteurs du circuit.
     */
    static final List<String> ROLES_ETUDE = List.of("role_agent_infra_reseau", "role_agent_technique");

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

    /** Les natures qui portent sur une autorisation existante. */
    private static final Set<String> NATURES_SUR_EXISTANT = Set.of("RENOUVELLEMENT", "MODIFICATION");

    /** Les decisions qui rapprochent un dossier de l'ordre de recette. Retourner et Pour Revision restent libres. */
    private static final Set<String> DECISIONS_QUI_ENGAGENT = Set.of(
            "Flow_pour_validation", "Flow_traitement_valider", "Flow_dm_valider", "Flow_dj_valider");

    /**
     * Les taches d'ou aucun flux ne revient a l'Etude, les memes dans les six circuits : le
     * dossier ira jusqu'a la cloture avec sa ressource, qui lui est donc reservee.
     */
    private static final Set<String> TACHES_SANS_RETOUR = Set.of("Task_ordre_recette", "Task_preuve_paiement",
            "Task_visa_se1", "Task_visa_se", "Task_signature_presidence", "Task_classement");

    /** Une ressource qu'un dossier clos attribue, et son format s'il en a un. */
    public record RessourceAInscrire(String code, String format) { }

    /** Une ressource portee par un dossier, pour le controle des conflits. */
    public record RessourceSurDossier(TypeRessourceNumerotation type, String code, Long demandeId,
                                      String reference, String activityName, Boolean endProcess,
                                      String operateur, String wfProcessId) { }

    /**
     * Le dossier pour lequel on regarde une ressource : sa nature (l'enum de son type) et son
     * titulaire disent s'il peut reconduire une ressource inscrite.
     */
    public record DossierConsulte(Long id, Enum<?> nature, Client titulaire) {
        boolean surAutorisationExistante() {
            return nature != null && NATURES_SUR_EXISTANT.contains(nature.name());
        }
    }

    private final RegistreNumerotationRepository registreNumerotationRepository;
    private final RegistreNumerotationMapper registreNumerotationMapper;
    private final CurrentUser currentUser;
    private final WorkflowService workflowService;

    public RegistreNumerotationService(RegistreNumerotationRepository registreNumerotationRepository,
                                       RegistreNumerotationMapper registreNumerotationMapper,
                                       CurrentUser currentUser,
                                       WorkflowService workflowService) {
        this.registreNumerotationRepository = registreNumerotationRepository;
        this.registreNumerotationMapper = registreNumerotationMapper;
        this.currentUser = currentUser;
        this.workflowService = workflowService;
    }

    /**
     * Inscrit au registre les ressources qu'un dossier clos attribue.
     *
     * Une seule fois par dossier (type et identifiant) : un second passage ne double pas
     * les lignes, et ne defait pas un statut que le Directeur DRRRS aurait deja change. Une
     * ressource vide ou repetee est ignoree. Une reconduction reprend la ligne de la ressource :
     * son statut, que seul le Directeur DRRRS change, vaut ainsi pour la ressource entiere.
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

        List<RegistreNumerotation> existantes = registreNumerotationRepository.findHors(planDe(type), type, demandeId);
        List<RegistreNumerotation> lignes = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        for (RessourceAInscrire r : ressources == null ? List.<RessourceAInscrire>of() : ressources) {
            String code = r == null || r.code() == null ? null : r.code().trim();
            if (code == null || code.isEmpty() || !vus.add(code)) {
                continue;
            }
            RegistreNumerotation ligne = ligneAReconduire(existantes, type, code, titulaire, reference);
            if (ligne == null) {
                ligne = new RegistreNumerotation();
                ligne.setTypeRessource(type);
                ligne.setCode(code);
                ligne.setStatut(StatutRessourceNumerotation.ATTRIBUE);
                ligne.setDateStatut(maintenant);
            }
            ligne.setFormat(estRenseigne(r.format()) ? r.format().trim() : ligne.getFormat());
            ligne.setOperateur(operateur);
            ligne.setOperateurRccm(rccm);
            ligne.setDemandeId(demandeId);
            ligne.setReferenceDossier(reference);
            ligne.setDateAttribution(maintenant);
            ligne.setService(estRenseigne(service) ? service.trim() : ligne.getService());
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
     * La ligne qu'un dossier clos reprend : meme ressource, meme type, meme operateur. Le circuit
     * a refuse la ressource d'un autre operateur ; une telle ligne vient donc d'un ajout du Chef
     * Centre apres le dernier controle : le dossier clos ne peut plus revenir, le journal le dit.
     */
    private RegistreNumerotation ligneAReconduire(List<RegistreNumerotation> existantes, TypeRessourceNumerotation type,
                                                  String code, Client titulaire, String reference) {
        String cherche = FormesNumerotation.sansEspaces(code);
        for (RegistreNumerotation e : existantes) {
            if (e.getStatut() == StatutRessourceNumerotation.RETIRE
                    || !cherche.equals(FormesNumerotation.sansEspaces(e.getCode()))) {
                continue;
            }
            if (e.getTypeRessource() == type && memeOperateur(e, titulaire)) {
                return e;
            }
            log.warn("Ressource {} inscrite deux fois : pour {} ({}), et par le dossier {} qui vient de se clore.",
                    code, e.getOperateur(), e.getReferenceDossier(), reference);
        }
        return null;
    }

    /**
     * Le registre, filtre sur le type, l'operateur (contient, sans tenir compte de la
     * casse), le statut et la ressource (contient, espaces ignores). Chaque filtre est
     * facultatif.
     */
    public List<RegistreNumerotationDTO> lister(TypeRessourceNumerotation type, String operateur,
                                                StatutRessourceNumerotation statut, String code) {
        exigerAccesAuRegistre();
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
     * Change le statut d'une ressource du registre. Reserve au Directeur DRRRS, motif
     * obligatoire ; le registre garde le dernier changement : motif, date et auteur.
     */
    public RegistreNumerotationDTO changerStatut(Long id, StatutRessourceNumerotation statut, String motif) {
        if (!estGestionnaire()) {
            throw new BadRequestAlertException(
                    "Seul le Directeur DRRRS peut changer le statut d'une ressource du registre",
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
     * reviennent pas par la seconde source. De meme pour un dossier clos dont la ressource a
     * ete reconduite par un dossier suivant.
     *
     * Chaque ressource dit ce qu'elle est pour `dossier` : interdite, ou reconduite (voir
     * RessourceAttribueeDTO). Portee par un autre dossier en cours, elle n'est interdite que
     * si celui-ci ne peut plus revenir a l'Etude ; sinon, elle reste une alerte.
     */
    public List<RessourceAttribueeDTO> attribueesAilleurs(Collection<TypeRessourceNumerotation> types,
                                                          TypeRessourceNumerotation typeDossier, DossierConsulte dossier,
                                                          List<RessourceSurDossier> surDossiers) {
        Long demandeId = dossier == null ? null : dossier.id();
        Map<String, RessourceAttribueeDTO> parCle = new LinkedHashMap<>();
        Set<String> dossiersInscrits = new HashSet<>();
        Set<String> ressourcesInscrites = new HashSet<>();

        for (RegistreNumerotation r : registreNumerotationRepository.findHors(types, typeDossier,
                demandeId == null ? -1L : demandeId)) {
            if (r.getDemandeId() != null) {
                dossiersInscrits.add(r.getTypeRessource() + "|" + r.getDemandeId());
            }
            ressourcesInscrites.add(r.getTypeRessource() + "|" + FormesNumerotation.sansEspaces(r.getCode()));
            if (r.getStatut() == StatutRessourceNumerotation.RETIRE) {
                continue;
            }
            boolean reconduite = reconductible(r, typeDossier, dossier);
            parCle.putIfAbsent(r.getTypeRessource() + "|" + r.getCode() + "|" + r.getDemandeId(),
                    new RessourceAttribueeDTO(r.getCode(), r.getDemandeId(), r.getReferenceDossier(), null, true,
                            RessourceAttribueeDTO.ORIGINE_REGISTRE,
                            r.getStatut() == null ? null : r.getStatut().name(), r.getOperateur(),
                            r.getTypeRessource() == null ? null : r.getTypeRessource().name(),
                            !reconduite, reconduite));
        }
        List<RessourceSurDossier> lus = surDossiers == null ? List.of() : surDossiers;
        Map<String, String> taches = tachesActives(lus);
        for (RessourceSurDossier s : lus) {
            if (s == null || !estRenseigne(s.code()) || dossiersInscrits.contains(s.type() + "|" + s.demandeId())) {
                continue;
            }
            String code = s.code().trim();
            boolean clos = Boolean.TRUE.equals(s.endProcess());
            if (clos && ressourcesInscrites.contains(s.type() + "|" + FormesNumerotation.sansEspaces(code))) {
                continue;
            }
            String tache = taches.get(s.wfProcessId());
            boolean reservee = !clos && tache != null && TACHES_SANS_RETOUR.contains(tache);
            parCle.putIfAbsent(s.type() + "|" + code + "|" + s.demandeId(),
                    new RessourceAttribueeDTO(code, s.demandeId(), s.reference(), s.activityName(), s.endProcess(),
                            RessourceAttribueeDTO.ORIGINE_DOSSIER, null, s.operateur(),
                            s.type() == null ? null : s.type().name(), reservee, false));
        }
        return new ArrayList<>(parCle.values());
    }

    /** La cle de la tache active des dossiers encore en cours. */
    Map<String, String> tachesActives(List<RessourceSurDossier> surDossiers) {
        Set<String> enCours = new HashSet<>();
        for (RessourceSurDossier s : surDossiers) {
            if (s != null && s.wfProcessId() != null && !Boolean.TRUE.equals(s.endProcess())) {
                enCours.add(s.wfProcessId());
            }
        }
        return workflowService.getClesTachesActives(enCours);
    }

    /**
     * Un renouvellement ou une modification porte sur une autorisation existante : son titulaire
     * garde sa ressource, sauf suspendue -- au Directeur DRRRS de lever d'abord la suspension. Meme
     * type seulement : un numero d'urgence ne se reconduit pas en numero court.
     */
    static boolean reconductible(RegistreNumerotation r, TypeRessourceNumerotation typeDossier, DossierConsulte dossier) {
        return dossier != null && dossier.surAutorisationExistante()
                && r.getTypeRessource() == typeDossier
                && r.getStatut() != StatutRessourceNumerotation.SUSPENDU
                && memeOperateur(r, dossier.titulaire());
    }

    /** Par le RCCM quand les deux cotes l'ont, sinon par le nom : une ligne reprise peut ne pas l'avoir. */
    private static boolean memeOperateur(RegistreNumerotation r, Client titulaire) {
        if (titulaire == null) {
            return false;
        }
        String rccm = titulaire.getTradeRegisterNumber();
        if (estRenseigne(r.getOperateurRccm()) && estRenseigne(rccm)) {
            return r.getOperateurRccm().trim().equalsIgnoreCase(rccm.trim());
        }
        String nom = operateurDe(titulaire);
        return estRenseigne(r.getOperateur()) && estRenseigne(nom) && r.getOperateur().trim().equalsIgnoreCase(nom.trim());
    }

    /** Vrai si cette decision rapproche le dossier de l'ordre de recette : ses ressources doivent etre libres. */
    public static boolean engageLesRessources(String decision) {
        return decision != null && DECISIONS_QUI_ENGAGENT.contains(decision);
    }

    /**
     * Refuse les ressources que ce dossier ne peut pas emporter : inscrites au registre (hors
     * RETIRE et hors reconduction), ou reservees par un dossier qui ne peut plus revenir a
     * l'Etude. A appeler tant que le dossier peut encore y retourner en choisir une autre.
     * Les numeros courts et les numeros d'urgence occupent le meme plan.
     */
    public void exigerRessourcesLibres(TypeRessourceNumerotation typeDossier, DossierConsulte dossier,
                                       Collection<String> ressources, List<RessourceSurDossier> surDossiers) {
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
        for (RessourceAttribueeDTO r : attribueesAilleurs(planDe(typeDossier), typeDossier, dossier, surDossiers)) {
            String code = FormesNumerotation.sansEspaces(r.getCode());
            if (Boolean.TRUE.equals(r.getInterdite()) && cherchees.contains(code) && vues.add(code)) {
                prises.add(code + " (" + (estRenseigne(r.getOperateur()) ? r.getOperateur() : "operateur inconnu")
                        + (estRenseigne(r.getReference()) ? ", " + r.getReference() : "") + ")");
            }
        }
        if (!prises.isEmpty()) {
            throw new BadRequestAlertException("Ressource deja prise, ce dossier ne peut pas avancer avec : "
                    + String.join(", ", prises) + ". Il doit en recevoir une autre a l'Etude technique.",
                    ENTITE, DEJA_INSCRITE);
        }
    }

    /** Inscrit une ressource attribuee avant la plateforme. Reserve au Directeur DRRRS. */
    public RegistreNumerotationDTO ajouter(RessourceRegistreDTO ressource) {
        List<RegistreNumerotation> inscrites = new ArrayList<>();
        ImportRegistreDTO resultat = traiter(java.util.Collections.singletonList(ressource), false, inscrites);
        if (resultat.getErreurs() > 0) {
            throw new BadRequestAlertException(resultat.getLignes().get(0).getMotif(), ENTITE, NON_VALIDE);
        }
        return registreNumerotationMapper.toDto(inscrites.get(0));
    }

    /**
     * Import d'une liste de ressources, reserve au Directeur DRRRS. En simulation, rien n'est
     * ecrit. Sinon, tout ou rien : une seule ligne refusee, et aucune n'entre au registre.
     */
    public ImportRegistreDTO importer(List<RessourceRegistreDTO> lignes, boolean simulation) {
        return traiter(lignes, simulation, new ArrayList<>());
    }

    private ImportRegistreDTO traiter(List<RessourceRegistreDTO> lignes, boolean simulation,
                                      List<RegistreNumerotation> inscrites) {
        if (!estGestionnaire()) {
            throw new BadRequestAlertException("Seul le Directeur DRRRS peut inscrire une ressource au registre",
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
     * Vrai si l'utilisateur courant a le role du Directeur DRRRS : liste du kernel, sinon jeton
     * Keycloak (voir CurrentUser.aLeRole). Aucun service ne verifiait encore un role cote
     * serveur : la forme exacte de la liste du kernel n'est pas connue.
     */
    boolean estGestionnaire() {
        return currentUser.aLeRole(ROLE_GESTION);
    }

    /** Consulter le registre : les agents de l'Etude et le Directeur DRRRS (voir ROLES_ETUDE). */
    private void exigerAccesAuRegistre() {
        if (!estGestionnaire() && ROLES_ETUDE.stream().noneMatch(currentUser::aLeRole)) {
            throw new BadRequestAlertException(
                    "Le registre de numerotation ne se consulte qu'a l'Etude technique",
                    ENTITE, NON_AUTORISE);
        }
    }

    private static boolean estRenseigne(String v) {
        return v != null && !v.isBlank();
    }
}
