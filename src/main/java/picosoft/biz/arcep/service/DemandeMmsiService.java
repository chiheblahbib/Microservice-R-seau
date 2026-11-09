package picosoft.biz.arcep.service;

import picosoft.biz.arcep.domain.mmsi.BesoinMmsi;
import picosoft.biz.arcep.client.kernel.model.objects.AttachementInputDTO;
import picosoft.biz.arcep.client.kernel.model.global.GetRequestFileDefinitionDTO;
import picosoft.biz.arcep.client.kernel.model.global.AclClassFilesDto;
import java.util.Set;
import java.util.HashSet;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import picosoft.biz.arcep.Workflow.domain.BpmJob;
import picosoft.biz.arcep.Workflow.service.WorkflowService;
import picosoft.biz.arcep.client.currentuser.model.CurrentUser;
import picosoft.biz.arcep.client.kernel.intercomm.KernelInterface;
import picosoft.biz.arcep.client.kernel.model.acl.AclClass;
import picosoft.biz.arcep.client.kernel.model.acl.Permission;
import picosoft.biz.arcep.client.kernel.model.acl.AclObjectIdentity;
import picosoft.biz.arcep.client.kernel.model.objects.PublicAttachementDto;
import picosoft.biz.arcep.client.referentiel.ReferentielInterface;
import picosoft.biz.arcep.client.referentiel.model.ParametreDTO;
import picosoft.biz.arcep.client.referentiel.model.ParametresPage;
import picosoft.biz.arcep.controller.errors.BadRequestAlertException;
import picosoft.biz.arcep.controller.errors.MmsiErrors;
import picosoft.biz.arcep.domain.mmsi.DemandeMmsi;
import picosoft.biz.arcep.domain.shared.Commentaire;
import picosoft.biz.arcep.domain.shared.enumeration.TypeRessourceNumerotation;
import picosoft.biz.arcep.service.dto.RessourceAttribueeDTO;
import picosoft.biz.arcep.repository.CommentaireRepository;
import picosoft.biz.arcep.repository.DemandeMmsiRepository;
import picosoft.biz.arcep.service.criteria.DemandeMmsiCriteria;
import picosoft.biz.arcep.domain.mmsi.enumeration.*;
import picosoft.biz.arcep.service.dto.ApplicantDTO;
import picosoft.biz.arcep.service.dto.BesoinMmsiDTO;
import picosoft.biz.arcep.service.dto.DemandeMmsiDTO;
import picosoft.biz.arcep.service.dto.DemandeMmsiInputDTO;
import picosoft.biz.arcep.service.dto.DemandeMmsiOutputDTO;
import picosoft.biz.arcep.service.mapper.DemandeMmsiInputMapper;
import picosoft.biz.arcep.service.mapper.DemandeMmsiMapper;
import picosoft.biz.arcep.service.mapper.DemandeMmsiOutputMapper;

import javax.transaction.Transactional;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Service metier de la demande de numero d'identification du service mobile
 * maritime (MMSI) pour station radioelectrique de navire.
 *
 * TRANSPOSE DE DemandeUssdService, lui-meme transpose de DemandeReseauService,
 * le modele abouti du DRRRS : meme mecanique de circuit, ligne a ligne. Ne lui
 * sont propres que les regles du formulaire (exigerPourSoumission), la cle des
 * frais de dossier au referentiel (MMSI, faute d'annexe tarifaire) et les
 * enfants a rattacher (les besoins coches). Une correction de la mecanique du
 * reseau ou de l'USSD est a reporter ici.
 *
 * La transaction canonique reproduit celle de HomologationService :
 *   1. resoudre l'AclClass ;
 *   2. persister l'entite et obtenir sa reference du kernel ;
 *   3. appeler le moteur (_initAndNextTask au premier depot, _nextTask ensuite) ;
 *   4. repousser auteurs et lecteurs vers le kernel (applySecurity) et rattacher
 *      l'AclObjectIdentity.
 */
@Service
@Transactional
public class DemandeMmsiService {

    private final Logger log = LoggerFactory.getLogger(DemandeMmsiService.class);

    private final DemandeMmsiRepository demandeMmsiRepository;
    private final DemandeMmsiQueryService demandeMmsiQueryService;
    private final DemandeMmsiMapper demandeMmsiMapper;
    private final DemandeMmsiInputMapper demandeMmsiInputMapper;
    private final DemandeMmsiOutputMapper demandeMmsiOutputMapper;
    private final CommentaireRepository commentaireRepository;
    private final KernelInterface kernelInterface;
    private final WorkflowService workflowService;
    private final CurrentUser currentUser;
    private final ReferentielInterface referentielInterface;
    private final RegistreNumerotationService registreNumerotationService;

    public DemandeMmsiService(DemandeMmsiRepository demandeMmsiRepository,
                                      DemandeMmsiQueryService demandeMmsiQueryService,
                                      DemandeMmsiMapper demandeMmsiMapper,
                                      DemandeMmsiInputMapper demandeMmsiInputMapper,
                                      DemandeMmsiOutputMapper demandeMmsiOutputMapper,
                                      CommentaireRepository commentaireRepository,
                                      KernelInterface kernelInterface,
                                      WorkflowService workflowService,
                                      CurrentUser currentUser,
                                      ReferentielInterface referentielInterface,
                                      RegistreNumerotationService registreNumerotationService) {
        this.registreNumerotationService = registreNumerotationService;
        this.demandeMmsiRepository = demandeMmsiRepository;
        this.demandeMmsiQueryService = demandeMmsiQueryService;
        this.demandeMmsiMapper = demandeMmsiMapper;
        this.demandeMmsiInputMapper = demandeMmsiInputMapper;
        this.demandeMmsiOutputMapper = demandeMmsiOutputMapper;
        this.commentaireRepository = commentaireRepository;
        this.kernelInterface = kernelInterface;
        this.workflowService = workflowService;
        this.currentUser = currentUser;
        this.referentielInterface = referentielInterface;
    }

    // ------------------------------------------------------------------ CRUD

    /**
     * Cree le dossier, ou le met a jour si le DTO porte deja un identifiant.
     *
     * Dans ce second cas on CHARGE l'instance geree avant d'appliquer les
     * modifications : construire une entite detachee puis la merger ferait lever
     * a Hibernate "a collection with cascade=all-delete-orphan was no longer
     * referenced", la collection du DTO etant une instance differente.
     */
    public DemandeMmsiDTO save(DemandeMmsiDTO dto) {
        dto.setMmsiAttribue(mmsiDuServeur(dto.getId(), dto.getMmsiAttribue()));
        if (dto.getId() != null) {
            Optional<DemandeMmsi> existant = demandeMmsiRepository.findById(dto.getId());
            if (existant.isPresent()) {
                DemandeMmsi gere = existant.get();
                demandeMmsiMapper.partialUpdate(gere, dto);
                rattacherEnfants(gere);
                return demandeMmsiMapper.toDto(demandeMmsiRepository.save(gere));
            }
        }
        DemandeMmsi entity = demandeMmsiMapper.toEntity(dto);
        rattacherEnfants(entity);
        return demandeMmsiMapper.toDto(demandeMmsiRepository.save(entity));
    }

    public DemandeMmsiDTO update(Long id, DemandeMmsiDTO dto) {
        dto.setMmsiAttribue(mmsiDuServeur(id, dto.getMmsiAttribue()));
        DemandeMmsi entity = demandeMmsiRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(MmsiErrors.OBJECT_NOT_FOUND,
                        MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_FOUND));
        demandeMmsiMapper.partialUpdate(entity, dto);
        rattacherEnfants(entity);
        return demandeMmsiMapper.toDto(demandeMmsiRepository.save(entity));
    }

    /**
     * Pose l'etape courante et note qui traite le dossier.
     *
     * Transpose d'AsiService.updateStep, comme DemandeReseauService.updateStep.
     * Le circuit n'est PAS sollicite : c'est un marquage, pas une transition.
     * `sid` peut etre nul -- on retombe alors sur le SID de l'employe courant.
     */
    public DemandeMmsiDTO updateStep(Long id, Long step, String username, String sid) {
        DemandeMmsi entity = demandeMmsiRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(MmsiErrors.OBJECT_NOT_FOUND,
                        MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_FOUND));
        entity.setStep(step);
        entity.setAssignee(username);
        entity.setTraitedBy(username);
        entity.setSidTraitedBy(sid != null ? sid : currentUser.getEmployeSid());
        return demandeMmsiMapper.toDto(demandeMmsiRepository.save(entity));
    }

    public Page<DemandeMmsiDTO> findAll(DemandeMmsiCriteria criteria, Pageable pageable, Integer size) {
        return demandeMmsiQueryService.findByCriteria(criteria, pageable, size);
    }

    /**
     * Le dossier pour l'ecran de SAISIE, avec ce que le kernel autorise.
     *
     * A la difference de byId, cette lecture ne refuse RIEN. byId sert
     * l'ecran de detail et applique la regle du gabarit -- un acces NONE
     * est une erreur. Ici on renseigne la permission et on laisse le
     * formulaire en tirer les consequences rubrique par rubrique, ce qui
     * est precisement ce que la map `components` du circuit decrit.
     */
    public Optional<DemandeMmsiDTO> findOne(Long id) {
        AclClass aclClass = aclClassOuNull();
        return demandeMmsiRepository.findById(id).map(entity -> {
            DemandeMmsiDTO dto = demandeMmsiMapper.toDto(entity);
            String permission = permissionSur(aclClass, entity.getId());
            // La regle de byId (09/11/2026) : sans aucun droit au kernel sur un dossier qui a son
            // identite ACL, il ne se lit pas -- un compte connecte ne lit pas les dossiers des autres.
            if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
                throw new BadRequestAlertException(MmsiErrors.OBJECT_NOT_AUTHORIZED,
                        MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_AUTHORIZED);
            }
            dto.setUserPermission(permission);

            // L'IDENTITE ACL, et pas seulement la permission -- correctif du
            // reseau du 24/09/2026. C'est cette lecture que le formulaire
            // appelle (GET /demande-mmsis/{id}) : sans classId, le front ne
            // demande jamais GetAllAttachement et « Pieces du dossier » reste
            // vide. Une piece rattachee au kernel se demande par le couple
            // (classId, objectId).
            //
            // Pose seulement si le kernel a repondu : on ne fabrique pas une
            // identite qu'on n'a pas, meme vide.
            if (aclClass != null) {
                dto.setClassId(aclClass.getId());
                dto.setClassName(aclClass.getClasse());
            }
            return dto;
        });
    }

    /**
     * La classe ACL du dossier MMSI, ou null si le kernel se tait.
     *
     * Resolue UNE fois par lecture : `findOne` en a besoin deux fois -- pour
     * interroger checkSecurity et pour poser l'identite sur le DTO -- et deux
     * appels rendraient la meme reponse au prix d'un aller-retour de plus.
     */
    private AclClass aclClassOuNull() {
        try {
            return kernelInterface.getaclClassByClassName(DemandeMmsi.class.getName());
        } catch (Exception e) {
            log.warn("classe ACL du dossier MMSI indisponible : {}", e.toString());
            return null;
        }
    }

    /**
     * Ce que le kernel accorde a l'utilisateur courant, ou null s'il se tait.
     *
     * Null n'est pas un refus, c'est une absence de reponse : classe ACL
     * pas encore declaree, ou kernel injoignable. L'ecran retombe alors
     * sur son comportement d'avant plutot que de se verrouiller sur une
     * donnee qu'il n'a pas. Verrouiller sur un silence ferait passer une
     * panne d'infrastructure pour un refus de droits.
     */
    private String permissionSur(AclClass aclClass, Long id) {
        if (id == null || aclClass == null) { return null; }
        try {
            return kernelInterface.checkSecurity(aclClass.getSimpleName(), id, currentUser.getSid());
        } catch (Exception e) {
            log.warn("checkSecurity indisponible pour le dossier {} : {}", id, e.toString());
            return null;
        }
    }

    /**
     * Le dossier tel que CET utilisateur a le droit de le voir.
     *
     * Repris de AsiService.asiById : resoudre la classe ACL, demander au
     * kernel la permission de l'utilisateur courant sur cet objet, refuser
     * si elle est NONE, puis la poser sur le DTO. Le front lit ensuite
     * `userPermission` exactement comme sur un dossier ASI.
     *
     * Le refus ne vaut que si l'objet porte deja une identite ACL : un
     * dossier tout juste cree n'en a pas encore, et le kernel n'a alors
     * rien a repondre -- l'interdire fermerait l'ecran a son propre auteur.
     *
     * Ecart assume avec le gabarit : le test est ecrit dans l'autre sens,
     * Permission.NONE.name().equals(permission). Celui d'ASI appelle
     * .equals sur la reponse du kernel et leve un NullPointerException si
     * elle est nulle. Meme comportement pour toute reponse non nulle.
     */
    public DemandeMmsiOutputDTO byId(Long id) {
        DemandeMmsi entity = demandeMmsiRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(MmsiErrors.OBJECT_NOT_FOUND,
                        MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_FOUND));

        AclClass aclClass = kernelInterface.getaclClassByClassName(DemandeMmsi.class.getName());
        if (aclClass == null) {
            throw new BadRequestAlertException(MmsiErrors.ACL_CLASS_NOT_FOUND,
                    MmsiErrors.CLASS, MmsiErrors.ACL_CLASS_NOT_FOUND);
        }

        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), id, currentUser.getSid());

        if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
            throw new BadRequestAlertException(MmsiErrors.OBJECT_NOT_AUTHORIZED,
                    MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_AUTHORIZED);
        }

        DemandeMmsiOutputDTO output = demandeMmsiOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());
        output.setUserPermission(permission);
        return output;
    }

    /**
     * Supprime le dossier et ses enfants structurels (demandeur, representant,
     * besoins coches) par cascade.
     *
     * Refuse si le dossier est engage : un circuit demarre laisse une instance
     * Flowable et des entrees ACL derriere lui, et une attribution delivree est
     * un document qui ne doit pas disparaitre en silence.
     */
    public void delete(Long id, AclClass aclClass) {
        DemandeMmsi entity = demandeMmsiRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(MmsiErrors.OBJECT_NOT_FOUND,
                        MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_FOUND));
        // Un brouillon ne s'efface que par son auteur (09/11/2026) : le kernel en decide.
        if (entity.getAclObjectIdentity() != null) {
            exigerLaMain(entity, aclClass);
        }

        if (entity.getWfProcessID() != null) {
            throw new BadRequestAlertException(MmsiErrors.OBJECT_ENGAGED,
                    MmsiErrors.CLASS, MmsiErrors.OBJECT_ENGAGED);
        }
        // Une attribution delivree est un document officiel : le dossier qui la
        // porte ne s'efface pas, meme si son circuit est termine.
        if (entity.getAttestations() != null && !entity.getAttestations().isEmpty()) {
            throw new BadRequestAlertException(MmsiErrors.OBJECT_ENGAGED,
                    MmsiErrors.CLASS, MmsiErrors.OBJECT_ENGAGED);
        }
        // Pas de garde par besoin : les cases cochees ne portent pas de circuit
        // propre. Le MMSI est attribue au dossier, et c'est le circuit du dossier --
        // teste juste au-dessus -- qui protege la suppression.
        demandeMmsiRepository.delete(entity);
    }

    // -------------------------------------------------------------- workflow

    /**
     * Ce qui manque pour soumettre, enonce d'un seul coup.
     *
     * Ces contraintes ne peuvent pas vivre en @NotBlank sur le DTO : le meme DTO
     * sert au brouillon, qui est legitimement partiel. La distinction brouillon /
     * soumission n'existe qu'ici, au niveau du service.
     *
     * On rassemble TOUS les manques avant de repondre : renvoyer la premiere
     * erreur venue obligerait l'usager a soumettre autant de fois qu'il a
     * d'oublis.
     *
     * Seule methode de validation propre au formulaire MMSI, avec appartientAuBloc.
     */
    public void exigerPourSoumission(DemandeMmsiInputDTO input) {
        List<String> manques = new ArrayList<>();

        // ----- le demandeur, rubrique 1
        //
        // Le demandeur peut etre une societe ou un particulier. La raison sociale
        // va dans `company`, le nom d'une personne physique dans `clientName` :
        // n'exiger que le premier interdisait a un particulier de deposer.
        if (input.getClient() == null
                || (estVide(input.getClient().getCompany())
                    && estVide(input.getClient().getClientName()))) {
            manques.add("l'identite du demandeur");
        }

        // ----- le representant, rubrique 2
        //
        // Il vit sur `applicant`, la table partagee : UNE SEULE personne par
        // dossier, en paire avec le `client` qui porte la structure. Le nom et
        // les prenoms s'y fondent dans `applicantName`, comme chez ASI.
        ApplicantDTO r = input.getApplicant();
        if (r == null) {
            manques.add("le representant de l'operateur ou de l'exploitant");
        } else {
            if (estVide(r.getApplicantName())) { manques.add("le representant : l'identite"); }
            if (estVide(r.getQualification())) { manques.add("le representant : la fonction"); }
            if (estVide(r.getEmail()))         { manques.add("le representant : l'adresse electronique"); }
            if (estVide(r.getAddress()))       { manques.add("le representant : l'adresse permanente"); }
        }

        // ----- la nature de la demande
        //
        // ABSENTE DU FORMULAIRE OFFICIEL, qui n'a ni case « nouvelle demande »
        // ni case « renouvellement ». Le dossier la porte pourtant, et l'ecran
        // la pose a NOUVEAU par defaut : l'exiger ne bloque personne. Un
        // renouvellement doit en revanche nommer le titre anterieur, sans quoi
        // l'instruction ne peut pas le retrouver. Un seul message par manque :
        // l'ancienne version annoncait deux fois « la nature de la demande ».
        if (input.getNatureDemande() == null) {
            manques.add("la nature de la demande");
        } else if (input.getNatureDemande() == NatureDemande.RENOUVELLEMENT
                && estVide(input.getReferenceAutorisationAnterieure())) {
            manques.add("la reference de l'autorisation a renouveler");
        }

        // ----- la caracteristique de la station, rubrique 3
        //
        // Quatre blocs mutuellement exclusifs, A a D : la categorie dit lequel,
        // les cases cochees disent ce qui y est demande.
        if (input.getCategorie() == null) {
            manques.add("la categorie de station (navire, cotiere, aeronef ou aide a la navigation)");
        }

        // Le MOBILE (nom, immatriculation) n'est PAS exige : le formulaire ne le
        // nomme jamais, et les blocs C et D ne portent pas sur un navire. Le MMSI
        // ATTRIBUE non plus : c'est le resultat du dossier, saisi a l'Etude
        // Technique.

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre soumis, il manque : " + String.join(", ", manques),
                    MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les donnees metier, sur le dossier tel qu'il va etre enregistre. Decision du 02/11/2026 :
     * le depot ne porte que la declaration ; le service les saisit a l'Etude technique, et
     * elles sont exigees quand il transmet (un retour reste libre).
     */
    private void exigerDonneesMetier(DemandeMmsi entity) {
        List<String> manques = new ArrayList<>();

        // Au moins une case : un MMSI se demande pour un besoin precis, et un
        // dossier qui n'en coche aucune ne dit pas lequel.
        if (entity.getBesoins() == null || entity.getBesoins().isEmpty()) {
            manques.add("au moins un besoin coche (rubrique 3)");
        } else {
            for (int i = 0; i < entity.getBesoins().size(); i++) {
                BesoinMmsi b = entity.getBesoins().get(i);
                if (b == null || b.getBesoin() == null) {
                    manques.add("le besoin n" + (i + 1) + " : la valeur");
                } else if (entity.getCategorie() != null
                        && !appartientAuBloc(b.getBesoin(), entity.getCategorie())) {
                    // COHERENCE ENTRE LE BLOC ET LES CASES : cocher une case du
                    // bloc « aeronefs » apres avoir declare une station cotiere
                    // est une erreur de saisie que rien d'autre ne rattraperait.
                    // Signalee ici plutot que par une contrainte en base, qui
                    // aurait refuse les brouillons a moitie remplis.
                    manques.add("un besoin du bloc " + entity.getCategorie().name()
                            + " a la place de " + b.getBesoin().name());
                }
            }
        }

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre transmis, il manque : " + String.join(", ", manques),
                    MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Vrai si la case cochee appartient au bloc de la categorie.
     *
     * Les valeurs de TypeBesoinMmsi sont nommees d'apres leur bloc : NAVIRE_,
     * COTIERE_, AERONEF_, et pour le bloc D ATON_ et ATIS. Le nom suffit donc,
     * sans table de correspondance a maintenir a cote de l'enumeration -- ou
     * elle aurait fini par diverger. Le bloc D, le seul a melanger deux formes,
     * est controle lui aussi : l'ancienne version le laissait passer sans examen.
     */
    private static boolean appartientAuBloc(TypeBesoinMmsi besoin, CategorieStation categorie) {
        String nom = besoin.name();
        switch (categorie) {
            case NAVIRE:          return nom.startsWith("NAVIRE_");
            case COTIERE:         return nom.startsWith("COTIERE_");
            case AERONEF:         return nom.startsWith("AERONEF_");
            case AIDE_NAVIGATION: return nom.startsWith("ATON_") || "ATIS".equals(nom);
            default:              return true;
        }
    }

    /** Vrai pour une chaine nulle, vide ou faite d'espaces. */
    private static boolean estVide(String v) {
        return v == null || v.trim().isEmpty();
    }

    private void exigerPiecesObligatoires(DemandeMmsiInputDTO input, AclClass aclClass) {
        List<GetRequestFileDefinitionDTO> attendues;
        try {
            AclClassFilesDto referentiel =
                    kernelInterface.getFileDefinitionsByClassName(aclClass.getSimpleName());
            attendues = referentiel == null ? null : referentiel.getRequestFileDefinition();
        } catch (Exception e) {
            log.warn("Referentiel des pieces injoignable pour {} : {}. "
                    + "La soumission n'est pas bloquee.", aclClass.getSimpleName(), e.getMessage());
            return;
        }
        if (attendues == null || attendues.isEmpty()) {
            return;
        }

        Set<String> fournies = new HashSet<>();
        if (input.getAttachements() != null) {
            for (AttachementInputDTO piece : input.getAttachements()) {
                if (piece != null && piece.getReqFileDefName() != null) {
                    fournies.add(piece.getReqFileDefName());
                }
            }
        }
        // Pieces publiees lors d'un enregistrement precedent -- declarees par le client.
        if (input.getLabelsPostAttachments() != null) {
            for (String nom : input.getLabelsPostAttachments().split("[,;]")) {
                if (!nom.trim().isEmpty()) { fournies.add(nom.trim()); }
            }
        }

        List<String> manquantes = new ArrayList<>();
        for (GetRequestFileDefinitionDTO d : attendues) {
            if (Boolean.TRUE.equals(d.getFileRequired())
                    && !fournies.contains(d.getName())
                    && !fournies.contains(d.getLabel())) {
                manquantes.add(d.getLabel() != null ? d.getLabel() : d.getName());
            }
        }

        if (!manquantes.isEmpty()) {
            throw new BadRequestAlertException(
                    "Pieces obligatoires absentes : " + String.join(", ", manquantes),
                    MmsiErrors.CLASS, MmsiErrors.PIECES_MANQUANTES);
        }
    }

    /** Montant des frais de dossier MMSI dans le referentiel : type et cle du parametre. */
    private static final String TYPE_FRAIS_DOSSIER = "FRAIS_DOSSIER_DRRRS";
    private static final String CLE_FRAIS_MMSI = "MMSI";
    private static final String DEVISE_PAR_DEFAUT = "XAF";

    /**
     * Arrete le montant des frais de dossier, au DEPOT et une seule fois.
     *
     * Le formulaire MMSI n'a pas d'annexe tarifaire -- celui du navire, dont il
     * partage la liste de pieces, en a une, mais elle ne s'applique pas ici : le
     * montant est celui que tient le referentiel (parametre de type
     * FRAIS_DOSSIER_DRRRS, cle MMSI, en XAF). Il est arrete ICI, et nulle part
     * ailleurs : le laisser au navigateur reviendrait a laisser le demandeur
     * fixer le prix de sa propre demande.
     *
     * Le montant n'est pose que s'il est absent : un dossier deja depose garde
     * le sien, faute de quoi une revision du referentiel reecrirait le prix de
     * dossiers deja instruits, voire deja payes.
     *
     * Un parametre absent ou illisible, ou un referentiel muet, ne bloque PAS le
     * depot : le dossier part sans montant et c'est journalise (log.warn).
     */
    void arreterFraisDossier(DemandeMmsiInputDTO input) {
        if (input.getFraisDossier() == null) {
            input.setFraisDossier(fraisDossierDuReferentiel());
        }
        if (estVide(input.getDeviseFrais())) {
            input.setDeviseFrais(DEVISE_PAR_DEFAUT);
        }
    }

    /**
     * Le montant tenu par le referentiel, ou null s'il n'y est pas, s'il est
     * illisible ou si le referentiel ne repond pas -- chaque cas est journalise.
     */
    private BigDecimal fraisDossierDuReferentiel() {
        List<ParametreDTO> lignes;
        try {
            ParametresPage page = referentielInterface.getParametres(TYPE_FRAIS_DOSSIER, CLE_FRAIS_MMSI);
            lignes = (page == null || page.getContent() == null) ? List.of() : page.getContent();
        } catch (Exception e) {
            log.warn("Frais de dossier MMSI : referentiel injoignable (parametre {} / {}) : {}. "
                    + "Le dossier est depose sans montant.", TYPE_FRAIS_DOSSIER, CLE_FRAIS_MMSI, e.getMessage());
            return null;
        }

        String valeur = lignes.stream()
                .filter(p -> CLE_FRAIS_MMSI.equals(p.getCle()))
                .map(ParametreDTO::getValeur)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .orElse(null);
        if (valeur == null) {
            log.warn("Frais de dossier MMSI absents du referentiel (parametre {} / {}). "
                    + "Le dossier est depose sans montant.", TYPE_FRAIS_DOSSIER, CLE_FRAIS_MMSI);
            return null;
        }

        BigDecimal montant = montantOuNull(valeur);
        if (montant == null) {
            log.warn("Frais de dossier MMSI illisibles dans le referentiel (parametre {} / {}) : « {} ». "
                    + "Le dossier est depose sans montant.", TYPE_FRAIS_DOSSIER, CLE_FRAIS_MMSI, valeur);
        }
        return montant;
    }

    /**
     * « 50 000 » devient 50000 : les espaces, insecables compris, sont ignores.
     * Tout autre caractere, ou un montant negatif, rend la valeur illisible (null).
     */
    private static BigDecimal montantOuNull(String valeur) {
        StringBuilder chiffres = new StringBuilder();
        for (char c : valeur.toCharArray()) {
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c)) {
                chiffres.append(c);
            }
        }
        try {
            BigDecimal montant = new BigDecimal(chiffres.toString());
            return montant.signum() < 0 ? null : montant;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Premier depot : cree le dossier et demarre le circuit processMmsi.
     */
    public DemandeMmsiOutputDTO initAndSubmit(DemandeMmsiInputDTO input, AclClass aclClass) throws Exception {
        input.setMmsiAttribue(mmsiDuServeur(input.getId(), input.getMmsiAttribue()));
        exigerPourSoumission(input);
        if (aclClass == null) {
            throw new BadRequestAlertException(MmsiErrors.ACL_CLASS_NOT_FOUND,
                    MmsiErrors.CLASS, MmsiErrors.ACL_CLASS_NOT_FOUND);
        }
        // Un dossier existant ne se soumet une premiere fois que s'il est encore un brouillon, et
        // par son auteur (09/11/2026) : ni le brouillon d'un autre, ni un circuit relance.
        if (input.getId() != null) {
            demandeMmsiRepository.findById(input.getId()).ifPresent(d -> {
                if (d.getWfProcessID() != null) {
                    throw new BadRequestAlertException(MmsiErrors.OBJECT_ENGAGED,
                            MmsiErrors.CLASS, MmsiErrors.OBJECT_ENGAGED);
                }
                if (d.getAclObjectIdentity() != null) {
                    exigerLaMain(d, aclClass);
                }
            });
        }
        exigerPiecesObligatoires(input, aclClass);

        input.setCreatedDate(ZonedDateTime.now());
        input.setSendedDate(ZonedDateTime.now());
        arreterFraisDossier(input);

        DemandeMmsi entity = toEntityOrLoad(input);
        entity = demandeMmsiRepository.save(entity);

        DemandeMmsiOutputDTO output = demandeMmsiOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());

        if (entity.getReference() == null) {
            entity.setReference(kernelInterface.getSequenceNumberByClass(
                    new JSONObject(output).toString(), aclClass.getClasse()));
            output.setReference(entity.getReference());
        }

        publierPiecesJointes(input, output, entity, aclClass);

        output.setAgentDecision(currentUser.nomPourCommentaire());
        // Le destinataire des notifications du demandeur en ligne (retour, paiement, cloture).
        output.setDemandeurEnLigne(demandeurEnLigne(entity));
        BpmJob bpmJob = workflowService._initAndNextTask(aclClass.getFwProcess(),
                input.getDecision(), input.getWfComment(), output, aclClass);

        entity = appliquerRetourMoteur(bpmJob, aclClass);

        saveWorkflowCommentaire(input.getCommentaire(), entity, aclClass);

        return demandeMmsiOutputMapper.toDto(entity);
    }

    /**
     * Transitions suivantes : le dossier existe et son instance de process tourne.
     */
    public DemandeMmsiOutputDTO submit(DemandeMmsiInputDTO input, AclClass aclClass) throws Exception {
        input.setMmsiAttribue(mmsiDuServeur(input.getId(), input.getMmsiAttribue()));
        if (aclClass == null) {
            throw new BadRequestAlertException(MmsiErrors.ACL_CLASS_NOT_FOUND,
                    MmsiErrors.CLASS, MmsiErrors.ACL_CLASS_NOT_FOUND);
        }
        if (input.getId() == null) {
            throw new BadRequestAlertException(MmsiErrors.OBJECT_NOT_VALID,
                    MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_VALID);
        }

        DemandeMmsi entity = demandeMmsiRepository.findById(input.getId())
                .orElseThrow(() -> new BadRequestAlertException(MmsiErrors.OBJECT_NOT_FOUND,
                        MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_FOUND));

        // Le dossier complet n'est exige qu'a la saisie -- premiere tache, ou
        // retour de la Numerotation. Aux etapes suivantes (Numerotation, Chef
        // Centre, Technique...) l'agent decide sur un dossier deja complet et
        // n'en renvoie pas forcement tout le graphe : comme isValidHomologation,
        // on ne rejoue pas la validation de depot.
        if (enSaisie(entity)) {
            exigerPourSoumission(input);
            exigerPiecesObligatoires(input, aclClass);
        }
        // A l'Etude technique, le MMSI attribue part avec la decision, qui l'imprime.
        if (aLEtudeTechnique(entity)) {
            exigerMmsiAttribue(input.getMmsiAttribue());
        }
        // Tant que le dossier peut revenir a l'Etude, il n'avance qu'avec une ressource encore
        // libre : au registre, et sur les dossiers qui ne peuvent plus y revenir.
        if (RegistreNumerotationService.engageLesRessources(input.getDecision())) {
            registreNumerotationService.exigerRessourcesLibres(TypeRessourceNumerotation.MMSI,
                    new RegistreNumerotationService.DossierConsulte(entity.getId(), entity.getNatureDemande(), entity.getClient()),
                    java.util.Collections.singletonList(input.getMmsiAttribue() != null ? input.getMmsiAttribue() : entity.getMmsiAttribue()), ressourcesSurAutresDossiers(entity.getId()));
        }

        // C'est le kernel qui dit qui peut faire avancer ce dossier, et lui
        // seul. Repris d'AsiService.submitAsi : sans WRITE ni INH_WRITE la
        // transition est refusee ici, quelle que soit la decision demandee.
        //
        // C'est le PENDANT SERVEUR du bandeau de decisions, qui ne s'affiche
        // cote front que sur un userPermission a WRITE. Une garde d'ecran
        // seule se contourne avec un appel direct : les deux vont ensemble.
        //
        // Le droit est rejoue a chaque transition -- appliquerRetourMoteur
        // repousse les authors et readers que le moteur rend pour la tache
        // suivante -- donc l'acteur de la tache en cours est toujours auteur.
        exigerLaMain(entity, aclClass);

        demandeMmsiInputMapper.partialUpdate(entity, input);
        if (aLaTache(entity, TACHE_ETUDE_FACTURATION) && !FLUX_RETOUR_ETUDE.equals(input.getDecision())) {
            exigerDonneesMetier(entity);
        }
        if (aLaTache(entity, TACHE_PREUVE_PAIEMENT)) {
            exigerPreuvePaiement(entity);
        }
        entity = demandeMmsiRepository.save(entity);

        DemandeMmsiOutputDTO output = demandeMmsiOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());

        publierPiecesJointes(input, output, entity, aclClass);

        // La variable `data` que lisent les ecouteurs du circuit -- dont la decharge,
        // sur l'« Accepter » de la Numerotation -- porte ainsi le nom de l'agent qui decide.
        output.setAgentDecision(currentUser.nomPourCommentaire());
        // Le destinataire des notifications du demandeur en ligne (retour, paiement, cloture).
        output.setDemandeurEnLigne(demandeurEnLigne(entity));
        // La fiche de facturation (« Pour Validation » de l'Etude technique) et l'ordre de
        // recette (« Pour Validation » de l'Ordre de Recette) impriment le code comptable des
        // frais de dossier tenu par le referentiel.
        if (produitUnDocumentDeFacturation(entity)) {
            output.setCodeNatureFraisDossier(codeNatureFraisDossier());
        }
        // Le visa du Directeur DRRRS : a sa Validation du traitement, le circuit refait le rapport
        // technique et la fiche de facturation ; a « Demander le Paiement », il produit l'ordre de
        // recette. Le front joint alors la signature du groupe DirectionDRRRS ; a toute autre
        // etape, elle est ignoree.
        if (aLaTache(entity, TACHE_VALIDATION_TRAITEMENT) || aLaTache(entity, TACHE_ORDRE_RECETTE)) {
            output.setSignatureDirecteurDrrrs(input.getSignatureDirecteurDrrrs());
        }
        BpmJob bpmJob = workflowService._nextTask(entity.getWfProcessID(),
                input.getDecision(), input.getWfComment(), output, aclClass);

        entity = appliquerRetourMoteur(bpmJob, aclClass);

        // Le dossier clos -- derniere signature, seule issue du circuit --, son MMSI entre
        // au registre de numerotation.
        if (Boolean.TRUE.equals(entity.getEndProcess())) {
            inscrireAuRegistre(entity);
        }

        saveWorkflowCommentaire(input.getCommentaire(), entity, aclClass);

        return demandeMmsiOutputMapper.toDto(entity);
    }

    /**
     * Enregistrement sans franchir d'etape : le circuit n'est pas sollicite.
     */
    public DemandeMmsiOutputDTO saveAsDraft(DemandeMmsiInputDTO input, AclClass aclClass) {
        input.setMmsiAttribue(mmsiDuServeur(input.getId(), input.getMmsiAttribue()));
        if (aclClass == null) {
            throw new BadRequestAlertException(MmsiErrors.ACL_CLASS_NOT_FOUND,
                    MmsiErrors.CLASS, MmsiErrors.ACL_CLASS_NOT_FOUND);
        }

        // Un dossier engage ne s'ecrit, meme sans franchir d'etape, que par qui a la main
        // sur la tache : le service a l'Etude, pour les donnees metier. Un brouillon, par son
        // auteur (09/11/2026) : le kernel ne donne WRITE qu'a lui.
        if (input.getId() != null) {
            demandeMmsiRepository.findById(input.getId())
                    .filter(d -> d.getWfProcessID() != null || d.getAclObjectIdentity() != null)
                    .ifPresent(d -> exigerLaMain(d, aclClass));
        }

        DemandeMmsi entity = toEntityOrLoad(input);
        entity = demandeMmsiRepository.save(entity);

        DemandeMmsiOutputDTO output = demandeMmsiOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());

        publierPiecesJointes(input, output, entity, aclClass);

        // Le brouillon n'est visible que de son auteur TANT QU'IL N'EST PAS SOUMIS.
        // Une fois le circuit demarre, les droits appartiennent au moteur : les
        // reecrire ici retirerait le groupe de la tache en cours (ex. ChefCentre)
        // et le dossier sortirait de ses listes « en cours ». Meme garde que
        // HomologationService.saveHomologationAsDraft (wfProcessID == null).
        boolean circuitDemarre = entity.getWfProcessID() != null;
        entity = persistAndApplySecurity(entity,
                circuitDemarre ? null : Arrays.asList(currentUser.getEmployeSid()),
                circuitDemarre ? null : new ArrayList<>(), aclClass);

        return demandeMmsiOutputMapper.toDto(entity);
    }

    // ------------------------------------------------------------- internes

    /** Cle de la tache de saisie dans processMmsi.bpmn20.xml (meme id que processUssd et processReseau). */
    private static final String TACHE_SAISIE = "Task_saisie";

    /** Vrai si la tache active du dossier est la saisie (ou s'il n'a pas de tache active connue). */
    private boolean enSaisie(DemandeMmsi entity) {
        if (entity.getWfProcessID() == null) {
            return true;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache == null || TACHE_SAISIE.equals(tache.getTaskDefinitionKey());
    }

    // ------------------------------------------------------------- MMSI attribue

    /** Cle de la tache « Étude Technique » dans processMmsi.bpmn20.xml, ou le MMSI s'attribue. */
    private static final String TACHE_ETUDE = "Task_etude";

    /** Vrai si la tache active du dossier est l'Etude technique. */
    private boolean aLEtudeTechnique(DemandeMmsi entity) {
        if (entity.getWfProcessID() == null) {
            return false;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache != null && TACHE_ETUDE.equals(tache.getTaskDefinitionKey());
    }

    /**
     * Le MMSI ATTRIBUE n'est ecrit qu'a l'Etude technique, comme le code attribue de l'USSD.
     * A toute autre etape -- depot compris --, il reprend la valeur enregistree : sans cela,
     * un deposant pouvait s'attribuer lui-meme un MMSI, que la decision aurait imprime. A
     * l'Etude, il est ecrit sans espaces ; vide, il part en chaine vide, pour que le
     * technicien puisse l'effacer (le partialUpdate ignore les null).
     */
    private String mmsiDuServeur(Long id, String recu) {
        DemandeMmsi enregistre = id == null ? null : demandeMmsiRepository.findById(id).orElse(null);
        if (enregistre == null || !aLEtudeTechnique(enregistre)) {
            return enregistre == null ? null : enregistre.getMmsiAttribue();
        }
        if (recu == null) {
            return null;
        }
        String net = FormesNumerotation.sansEspaces(recu);
        return net == null ? "" : net;
    }

    /** Le MMSI attribue a l'Etude : vide (pas encore attribue), ou neuf chiffres. */
    private void exigerMmsiAttribue(String mmsi) {
        if (mmsi != null && !mmsi.isEmpty() && !FormesNumerotation.estMmsi(mmsi)) {
            throw new BadRequestAlertException("Le MMSI attribue " + mmsi + " doit compter "
                    + FormesNumerotation.FORME_MMSI, MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les MMSI deja attribues hors du dossier `id` : le registre d'abord, puis le MMSI
     * attribue des autres dossiers. A l'Etude, le technicien voit qu'un MMSI est pris
     * avant de l'attribuer.
     *
     * Le registre ne se consulte qu'a l'Etude (decision du 09/11/2026) : seul qui y a la main
     * recoit cette liste (exigerLEtude).
     */
    public List<RessourceAttribueeDTO> mmsiAttribuesAilleurs(Long id, AclClass aclClass) {
        exigerLEtude(id, aclClass);
        return registreNumerotationService.attribueesAilleurs(List.of(TypeRessourceNumerotation.MMSI),
                TypeRessourceNumerotation.MMSI,
                dossierConsulte(id), ressourcesSurAutresDossiers(id));
    }

    /** Ce que portent les autres dossiers, pour le registre : voir RegistreNumerotationService. */
    private List<RegistreNumerotationService.RessourceSurDossier> ressourcesSurAutresDossiers(Long id) {
        List<RegistreNumerotationService.RessourceSurDossier> surDossiers =
                demandeMmsiRepository.findAttribuesHors(id == null ? -1L : id).stream()
                        .map(d -> new RegistreNumerotationService.RessourceSurDossier(TypeRessourceNumerotation.MMSI,
                                FormesNumerotation.sansEspaces(d.getMmsiAttribue()), d.getId(), d.getReference(),
                                d.getActivityName(), d.getEndProcess(),
                                RegistreNumerotationService.operateurDe(d.getClient()), d.getWfProcessID()))
                        .collect(Collectors.toList());
        return surDossiers;
    }

    /** La nature et le titulaire du dossier consulte disent s'il peut reconduire une ressource. */
    private RegistreNumerotationService.DossierConsulte dossierConsulte(Long id) {
        return (id == null ? java.util.Optional.<DemandeMmsi>empty() : demandeMmsiRepository.findById(id))
                .map(d -> new RegistreNumerotationService.DossierConsulte(id, d.getNatureDemande(), d.getClient()))
                .orElse(new RegistreNumerotationService.DossierConsulte(id, null, null));
    }

    /** Le MMSI d'un dossier clos entre au registre, avec le mobile qu'il identifie. */
    private void inscrireAuRegistre(DemandeMmsi entity) {
        String mobile = entity.getNomMobile() == null || entity.getNomMobile().isBlank() ? null
                : "Mobile : " + entity.getNomMobile().trim()
                  + (entity.getImmatriculationMobile() == null || entity.getImmatriculationMobile().isBlank()
                     ? "" : " (" + entity.getImmatriculationMobile().trim() + ")");
        registreNumerotationService.inscrire(TypeRessourceNumerotation.MMSI, entity.getId(), entity.getReference(),
                entity.getClient(), mobile, List.of(new RegistreNumerotationService.RessourceAInscrire(
                        FormesNumerotation.sansEspaces(entity.getMmsiAttribue()), null)));
    }

    /** Cle de la tache « Insertion de la Preuve de Paiement » dans le circuit. */
    private static final String TACHE_PREUVE_PAIEMENT = "Task_preuve_paiement";

    /** Vrai si la tache active du dossier est celle-ci. */
    /** Refuse qui n'a pas la main sur le dossier : le kernel en decide, et lui seul. */
    private void exigerLaMain(DemandeMmsi entity, AclClass aclClass) {
        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), entity.getId(), currentUser.getSid());
        if (!Permission.WRITE.name().equals(permission)
                && !Permission.INH_WRITE.name().equals(permission)) {
            throw new BadRequestAlertException(MmsiErrors.OBJECT_NOT_AUTHORIZED,
                    MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_AUTHORIZED);
        }
    }

    /**
     * Le registre ne se consulte qu'a l'Etude (decision du 09/11/2026) : le dossier doit y etre,
     * et l'utilisateur en avoir la main. Le demandeur, qui lit son dossier, ne voit donc pas les
     * ressources des autres operateurs ; aux validations, c'est le controle du serveur
     * (exigerRessourcesLibres) qui garde le registre, pas cette liste.
     */
    private void exigerLEtude(Long id, AclClass aclClass) {
        if (id == null) {
            throw new BadRequestAlertException(MmsiErrors.OBJECT_NOT_VALID, MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_VALID);
        }
        DemandeMmsi entity = demandeMmsiRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(MmsiErrors.OBJECT_NOT_FOUND,
                        MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_FOUND));
        if (!aLaTache(entity, TACHE_ETUDE_FACTURATION)) {
            throw new BadRequestAlertException("Le registre de numerotation ne se consulte qu'a l'Etude technique",
                    MmsiErrors.CLASS, MmsiErrors.OBJECT_NOT_AUTHORIZED);
        }
        exigerLaMain(entity, aclClass);
    }

    /**
     * Le SID du demandeur d'un dossier depose en ligne : qui a demarre le circuit, ou, a la premiere
     * soumission, l'utilisateur courant. Null pour un dossier depose au guichet.
     */
    private String demandeurEnLigne(DemandeMmsi entity) {
        if (!Boolean.TRUE.equals(entity.getWeb())) {
            return null;
        }
        return entity.getWfProcessID() != null
                ? workflowService.initiateurDe(entity.getWfProcessID())
                : currentUser.getEmployeSid();
    }

    private boolean aLaTache(DemandeMmsi entity, String cle) {
        if (entity.getWfProcessID() == null) {
            return false;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache != null && cle.equals(tache.getTaskDefinitionKey());
    }

    /**
     * La DRRRS ne transmet au visa du SE1 qu'un dossier paye : la reference et la date
     * du reglement, et la piece deposee au kernel (son uuid). Seule decision de la tache,
     * « Transmettre pour Visa » : le controle porte donc sur toute soumission.
     */
    private void exigerPreuvePaiement(DemandeMmsi entity) {
        List<String> manques = new ArrayList<>();
        if (estVide(entity.getReferencePaiement())) {
            manques.add("la reference du paiement");
        }
        if (entity.getDatePaiement() == null) {
            manques.add("la date du paiement");
        }
        if (estVide(entity.getPreuvePaiementUuid())) {
            manques.add("la piece justificative du paiement");
        }
        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Preuve de paiement incomplete : " + String.join(", ", manques),
                    MmsiErrors.CLASS, MmsiErrors.PREUVE_PAIEMENT_MANQUANTE);
        }
    }

    /** Cle de la tache « Établir l'Ordre de Recette » dans processMmsi.bpmn20.xml. */
    private static final String TACHE_ORDRE_RECETTE = "Task_ordre_recette";

    /**
     * Cle de la tache « Validation du Traitement » du Directeur DRRRS : a sa validation, le
     * circuit refait le rapport technique et la fiche de facturation, revetus de son visa.
     */
    private static final String TACHE_VALIDATION_TRAITEMENT = "Task_validation_traitement";

    /** Code comptable des frais de dossier DRRRS dans le referentiel : un seul code pour tous les types
     *  DRRRS, distinct du FRAIS_DOSSIER de l'ASI (meme cle que le front). */
    private static final String TYPE_CODE_COMPTABLE = "CODE_COMPTABLE";
    private static final String CLE_FRAIS_DOSSIER = "FRAIS_DOSSIER_DRRRS";

    /** Cle de la tache « Étude Technique », ou la fiche de facturation est produite. */
    private static final String TACHE_ETUDE_FACTURATION = "Task_etude";
    /** Le retour de l'Etude vers l'Analyse : il n'exige pas les donnees metier. */
    private static final String FLUX_RETOUR_ETUDE = "Flow_etude_retour";

    /**
     * Vrai a l'Etude technique (la fiche de facturation, comme l'ASI) et a l'Ordre de Recette
     * (l'ordre de recette, etabli par la Comptabilite) : les deux impriment le code comptable.
     * Vrai aussi a la Validation du traitement, ou le circuit refait la fiche avec le visa du
     * Directeur DRRRS.
     */
    private boolean produitUnDocumentDeFacturation(DemandeMmsi entity) {
        if (entity.getWfProcessID() == null) {
            return false;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache != null && (TACHE_ETUDE_FACTURATION.equals(tache.getTaskDefinitionKey())
                || TACHE_VALIDATION_TRAITEMENT.equals(tache.getTaskDefinitionKey())
                || TACHE_ORDRE_RECETTE.equals(tache.getTaskDefinitionKey()));
    }

    /**
     * Le code nature des frais de dossier, tel que le referentiel le tient ; null
     * s'il n'y est pas ou si le referentiel ne repond pas. La decision n'en depend
     * pas : la fiche imprime alors « — » dans la colonne Code nature.
     */
    private String codeNatureFraisDossier() {
        try {
            ParametresPage page = referentielInterface.getParametres(TYPE_CODE_COMPTABLE, CLE_FRAIS_DOSSIER);
            if (page == null || page.getContent() == null) {
                return null;
            }
            return page.getContent().stream()
                    .filter(p -> CLE_FRAIS_DOSSIER.equals(p.getCle()))
                    .map(ParametreDTO::getValeur)
                    .filter(v -> v != null && !v.isBlank())
                    .map(String::trim)
                    .findFirst()
                    .orElse(null);
        } catch (Exception e) {
            log.warn("Code comptable {} injoignable dans le referentiel : {}. "
                    + "La fiche de facturation l'imprimera « — ».", CLE_FRAIS_DOSSIER, e.getMessage());
            return null;
        }
    }

    private DemandeMmsi toEntityOrLoad(DemandeMmsiInputDTO input) {
        if (input.getId() != null) {
            Optional<DemandeMmsi> existant = demandeMmsiRepository.findById(input.getId());
            if (existant.isPresent()) {
                DemandeMmsi entity = existant.get();
                demandeMmsiInputMapper.partialUpdate(entity, input);
                return entity;
            }
        }
        return demandeMmsiInputMapper.toEntity(input);
    }

    /**
     * Reporte sur l'entite ce que le moteur a decide, puis rejoue la securite.
     */
    private DemandeMmsi appliquerRetourMoteur(BpmJob bpmJob, AclClass aclClass) throws Exception {
        DemandeMmsiOutputDTO output = (DemandeMmsiOutputDTO) bpmJob.getDataObject();

        // On repart de l'instance GEREE, jamais d'une entite reconstruite : le DTO
        // porterait une collection neuve, et le merge ferait lever Hibernate sur
        // orphanRemoval. Il ne porte pas non plus l'aclObjectIdentity.
        DemandeMmsi entity = output.getId() != null
                ? demandeMmsiRepository.findById(output.getId()).orElse(null)
                : null;
        if (entity == null) {
            entity = demandeMmsiOutputMapper.toEntity(output);
        } else {
            demandeMmsiOutputMapper.partialUpdate(entity, output);
        }
        entity.setWfProcessID(bpmJob.getProcessID());
        entity.setActivityName(bpmJob.getActivityName());
        entity.setEndProcess(bpmJob.getEndProcess());
        entity.setAssignee(bpmJob.getAssignee());

        return persistAndApplySecurity(entity, bpmJob.getAuthors(), lecteursAvecLeDemandeur(entity, bpmJob), aclClass);
    }

    /**
     * Les lecteurs que rend le moteur -- les candidats de la tache suivante --, plus le demandeur
     * d'un dossier depose en ligne : il suit son dossier jusqu'au classement et le garde ensuite en
     * lecture. Rapport d'etude ARCEP, processus DRRRS : le « Demandeur / secretariat » depose la
     * demande. Sans cela il ne le lisait qu'a la Saisie (candidateUsers ${initiator}).
     *
     * Il n'est pas ajoute quand il a la main (« Depot depuis le web », candidateGroups ${initiator}).
     */
    private List<String> lecteursAvecLeDemandeur(DemandeMmsi entity, BpmJob bpmJob) {
        List<String> lecteurs = new ArrayList<>();
        if (bpmJob.getReaders() != null) {
            lecteurs.addAll(bpmJob.getReaders());
        }
        if (Boolean.TRUE.equals(entity.getWeb())) {
            String demandeur = workflowService.initiateurDe(bpmJob.getProcessID());
            boolean aLaMain = bpmJob.getAuthors() != null && bpmJob.getAuthors().contains(demandeur);
            if (demandeur != null && !aLaMain && !lecteurs.contains(demandeur)) {
                lecteurs.add(demandeur);
            }
        }
        return lecteurs;
    }

    /**
     * Rattache les enfants, persiste, puis pousse les habilitations au kernel.
     */
    private DemandeMmsi persistAndApplySecurity(DemandeMmsi entity,
                                                        List<String> authors, List<String> readers,
                                                        AclClass aclClass) {
        if (entity.getId() != null) {
            demandeMmsiRepository.findById(entity.getId()).ifPresent(recent -> {
                if (entity.getAclObjectIdentity() == null) {
                    entity.setAclObjectIdentity(recent.getAclObjectIdentity());
                }
            });
        }

        rattacherEnfants(entity);

        DemandeMmsi persiste = demandeMmsiRepository.save(entity);

        try {
            if (authors != null && readers != null) {
                kernelInterface.applySecurity(aclClass.getClasse(), persiste.getId(), authors, readers,
                        new ArrayList<>(), null, null, persiste.getAclObjectIdentity() == null, false);
            }
            if (persiste.getAclObjectIdentity() == null) {
                persiste = setAclObjectIdentity(persiste, aclClass);
                persiste = demandeMmsiRepository.save(persiste);
            }
        } catch (Exception e) {
            log.error("applySecurity a echoue pour le dossier {} : {}", persiste.getId(), e.toString());
        }

        return persiste;
    }

    /**
     * Repose la cle etrangere sur chaque enfant.
     *
     * MapStruct construit les enfants sans connaitre leur parent : sans ce
     * passage, la cascade les insererait avec une cle nulle et la base les
     * refuserait -- ou pire, les accepterait detaches du dossier.
     *
     * Le rapport technique n'est plus ouvert par ce service, mais la relation
     * existe encore sur l'entite et dans les DTO : s'il en arrive un, il est
     * rattache plutot que persiste orphelin.
     */
    private void rattacherEnfants(DemandeMmsi entity) {
        if (entity.getClient() != null) {
            entity.getClient().setDemandeMmsi(entity);
        }
        if (entity.getApplicant() != null) {
            entity.getApplicant().setDemandeMmsi(entity);
        }
        if (entity.getBesoins() != null) {
            entity.getBesoins().forEach(b -> b.setDemandeMmsi(entity));
        }
        if (entity.getRapportTechnique() != null) {
            entity.getRapportTechnique().setDemandeMmsi(entity);
        }
        if (entity.getAttestations() != null) {
            entity.getAttestations().forEach(a -> a.setDemandeMmsi(entity));
        }
    }

    public DemandeMmsi setAclObjectIdentity(DemandeMmsi entity, AclClass aclClass) {
        Integer aclObjectIdentityID = kernelInterface.findACLObjectIdentity(aclClass.getId(), entity.getId());
        if (aclObjectIdentityID == null) {
            return entity;
        }
        AclObjectIdentity aclObjectIdentity = new AclObjectIdentity();
        aclObjectIdentity.setId(aclObjectIdentityID.longValue());
        entity.setAclObjectIdentity(aclObjectIdentity);
        return entity;
    }

    private void publierPiecesJointes(DemandeMmsiInputDTO input, DemandeMmsiOutputDTO output,
                                      DemandeMmsi entity, AclClass aclClass) {
        if (input.getAttachements() == null || input.getAttachements().isEmpty()) {
            return;
        }
        for (AttachementInputDTO attachement : input.getAttachements()) {
            if (attachement == null) {
                continue;
            }
            try {
                if (attachement.getUuid() == null) {
                    if (attachement.getFileBase64() == null) {
                        continue;
                    }
                    PublicAttachementDto piece = new PublicAttachementDto();
                    piece.setFileName(attachement.getFileName());
                    piece.setReqFileDefName(attachement.getReqFileDefName());
                    piece.setClassId(aclClass.getId());
                    piece.setObjectId(entity.getId());
                    piece.setDecodedBytes(Base64.getDecoder().decode(attachement.getFileBase64()));
                    piece.setObjectData(new JSONObject(output).toString());
                    kernelInterface.publicAttachement(piece);
                } else if ("DELETE".equalsIgnoreCase(attachement.getAction())) {
                    kernelInterface.deleteFileRessource(attachement.getUuid(), "");
                }
            } catch (Exception e) {
                log.error("piece jointe refusee pour le dossier {} : {}", entity.getId(), e.toString());
            }
        }
    }

    private void saveWorkflowCommentaire(String texte, DemandeMmsi entity, AclClass aclClass) {
        if (texte == null || texte.trim().isEmpty()) {
            return;
        }
        Commentaire commentaire = new Commentaire();
        commentaire.setAuteur(currentUser.nomPourCommentaire());
        commentaire.setDescription(texte);
        commentaire.setDateSaisie(ZonedDateTime.now());
        commentaire.setClassId(aclClass.getId());
        commentaire.setObjectID(entity.getId());
        commentaire.setExterne(false);
        commentaireRepository.save(commentaire);
    }
}
