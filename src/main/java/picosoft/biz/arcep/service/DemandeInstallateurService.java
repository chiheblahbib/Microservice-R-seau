package picosoft.biz.arcep.service;

import picosoft.biz.arcep.domain.installateur.TechnicienSpecialiste;
import picosoft.biz.arcep.client.kernel.model.objects.AttachementInputDTO;
import picosoft.biz.arcep.client.kernel.model.global.GetRequestFileDefinitionDTO;
import picosoft.biz.arcep.client.kernel.model.global.AclClassFilesDto;
import java.util.EnumSet;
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
import picosoft.biz.arcep.controller.errors.InstallateurErrors;
import picosoft.biz.arcep.domain.installateur.DemandeInstallateur;
import picosoft.biz.arcep.domain.shared.Commentaire;
import picosoft.biz.arcep.repository.CommentaireRepository;
import picosoft.biz.arcep.repository.DemandeInstallateurRepository;
import picosoft.biz.arcep.service.criteria.DemandeInstallateurCriteria;
import picosoft.biz.arcep.domain.installateur.enumeration.*;
import picosoft.biz.arcep.service.dto.DemandeInstallateurDTO;
import picosoft.biz.arcep.service.dto.ApplicantDTO;
import picosoft.biz.arcep.domain.installateur.enumeration.EtendueActivite;
import picosoft.biz.arcep.domain.installateur.enumeration.TypeAutorisation;
import picosoft.biz.arcep.service.dto.LigneFacturationDTO;
import picosoft.biz.arcep.service.dto.TechnicienSpecialisteDTO;
import picosoft.biz.arcep.service.dto.DemandeInstallateurInputDTO;
import picosoft.biz.arcep.service.dto.DemandeInstallateurOutputDTO;
import picosoft.biz.arcep.service.mapper.DemandeInstallateurInputMapper;
import picosoft.biz.arcep.service.mapper.DemandeInstallateurMapper;
import picosoft.biz.arcep.service.mapper.DemandeInstallateurOutputMapper;

import javax.transaction.Transactional;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * Service metier du dossier d'installateur, distributeur ou sous-distributeur.
 *
 * La transaction canonique reproduit celle de HomologationService :
 *   1. resoudre l'AclClass ;
 *   2. persister l'entite et obtenir sa reference du kernel ;
 *   3. appeler le moteur (_initAndNextTask au premier depot, _nextTask ensuite) ;
 *   4. repousser auteurs et lecteurs vers le kernel (applySecurity) et rattacher
 *      l'AclObjectIdentity.
 *
 * Refait le 22/10/2026 sur le modele du Reseau, comme l'implantation et les six
 * types de la Numerotation : frais au referentiel, documents produits par le
 * kernel, controle de depot a la seule saisie.
 */
@Service
@Transactional
public class DemandeInstallateurService {

    private final Logger log = LoggerFactory.getLogger(DemandeInstallateurService.class);

    private final DemandeInstallateurRepository demandeInstallateurRepository;
    private final DemandeInstallateurQueryService demandeInstallateurQueryService;
    private final DemandeInstallateurMapper demandeInstallateurMapper;
    private final DemandeInstallateurInputMapper demandeInstallateurInputMapper;
    private final DemandeInstallateurOutputMapper demandeInstallateurOutputMapper;
    private final CommentaireRepository commentaireRepository;
    private final KernelInterface kernelInterface;
    private final WorkflowService workflowService;
    private final CurrentUser currentUser;
    private final ReferentielInterface referentielInterface;

    public DemandeInstallateurService(DemandeInstallateurRepository demandeInstallateurRepository,
                                      DemandeInstallateurQueryService demandeInstallateurQueryService,
                                      DemandeInstallateurMapper demandeInstallateurMapper,
                                      DemandeInstallateurInputMapper demandeInstallateurInputMapper,
                                      DemandeInstallateurOutputMapper demandeInstallateurOutputMapper,
                                      CommentaireRepository commentaireRepository,
                                      KernelInterface kernelInterface,
                                      WorkflowService workflowService,
                                      CurrentUser currentUser,
                                      ReferentielInterface referentielInterface) {
        this.demandeInstallateurRepository = demandeInstallateurRepository;
        this.demandeInstallateurQueryService = demandeInstallateurQueryService;
        this.demandeInstallateurMapper = demandeInstallateurMapper;
        this.demandeInstallateurInputMapper = demandeInstallateurInputMapper;
        this.demandeInstallateurOutputMapper = demandeInstallateurOutputMapper;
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
    public DemandeInstallateurDTO save(DemandeInstallateurDTO dto) {
        if (dto.getId() != null) {
            Optional<DemandeInstallateur> existant = demandeInstallateurRepository.findById(dto.getId());
            if (existant.isPresent()) {
                DemandeInstallateur gere = existant.get();
                demandeInstallateurMapper.partialUpdate(gere, dto);
                rattacherEnfants(gere);
                return demandeInstallateurMapper.toDto(demandeInstallateurRepository.save(gere));
            }
        }
        DemandeInstallateur entity = demandeInstallateurMapper.toEntity(dto);
        rattacherEnfants(entity);
        return demandeInstallateurMapper.toDto(demandeInstallateurRepository.save(entity));
    }

    public DemandeInstallateurDTO update(Long id, DemandeInstallateurDTO dto) {
        DemandeInstallateur entity = demandeInstallateurRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(InstallateurErrors.OBJECT_NOT_FOUND,
                        InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_FOUND));
        demandeInstallateurMapper.partialUpdate(entity, dto);
        rattacherEnfants(entity);
        return demandeInstallateurMapper.toDto(demandeInstallateurRepository.save(entity));
    }

    /**
     * Pose l'etape courante et note qui traite le dossier.
     *
     * Transpose d'AsiService.updateStep, comme au Reseau. Le circuit n'est PAS
     * sollicite : c'est un marquage, pas une transition. `sid` peut etre nul --
     * on retombe alors sur le SID de l'employe courant.
     */
    public DemandeInstallateurDTO updateStep(Long id, Long step, String username, String sid) {
        DemandeInstallateur entity = demandeInstallateurRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(InstallateurErrors.OBJECT_NOT_FOUND,
                        InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_FOUND));
        entity.setStep(step);
        entity.setAssignee(username);
        entity.setTraitedBy(username);
        entity.setSidTraitedBy(sid != null ? sid : currentUser.getEmployeSid());
        return demandeInstallateurMapper.toDto(demandeInstallateurRepository.save(entity));
    }

    public Page<DemandeInstallateurDTO> findAll(DemandeInstallateurCriteria criteria, Pageable pageable, Integer size) {
        return demandeInstallateurQueryService.findByCriteria(criteria, pageable, size);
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
    public Optional<DemandeInstallateurDTO> findOne(Long id) {
        AclClass aclClass = aclClassOuNull();
        return demandeInstallateurRepository.findById(id).map(entity -> {
            DemandeInstallateurDTO dto = demandeInstallateurMapper.toDto(entity);
            String permission = permissionSur(aclClass, entity.getId());
            // La regle de byId (09/11/2026) : sans aucun droit au kernel sur un dossier qui a son
            // identite ACL, il ne se lit pas -- un compte connecte ne lit pas les dossiers des autres.
            if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
                throw new BadRequestAlertException(InstallateurErrors.OBJECT_NOT_AUTHORIZED,
                        InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_AUTHORIZED);
            }
            dto.setUserPermission(permission);

            // L'IDENTITE ACL, et pas seulement la permission, comme au Reseau :
            // c'est cette lecture que le detail et le formulaire appellent, et une
            // piece rattachee au kernel se demande par le couple (classId,
            // objectId). Sans classId, « Pieces du dossier » resterait vide.
            // Posee seulement si le kernel a repondu.
            if (aclClass != null) {
                dto.setClassId(aclClass.getId());
                dto.setClassName(aclClass.getClasse());
            }
            return dto;
        });
    }

    /**
     * La classe ACL du dossier d'installateur, ou null si le kernel se tait.
     * Resolue UNE fois par lecture : `findOne` en a besoin deux fois.
     */
    private AclClass aclClassOuNull() {
        try {
            return kernelInterface.getaclClassByClassName(DemandeInstallateur.class.getName());
        } catch (Exception e) {
            log.warn("classe ACL du dossier d'installateur indisponible : {}", e.toString());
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
    public DemandeInstallateurOutputDTO byId(Long id) {
        DemandeInstallateur entity = demandeInstallateurRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(InstallateurErrors.OBJECT_NOT_FOUND,
                        InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_FOUND));

        AclClass aclClass = kernelInterface.getaclClassByClassName(DemandeInstallateur.class.getName());
        if (aclClass == null) {
            throw new BadRequestAlertException(InstallateurErrors.ACL_CLASS_NOT_FOUND,
                    InstallateurErrors.CLASS, InstallateurErrors.ACL_CLASS_NOT_FOUND);
        }

        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), id, currentUser.getSid());

        if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
            throw new BadRequestAlertException(InstallateurErrors.OBJECT_NOT_AUTHORIZED,
                    InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_AUTHORIZED);
        }

        DemandeInstallateurOutputDTO output = demandeInstallateurOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());
        output.setUserPermission(permission);
        return output;
    }

    /**
     * Supprime le dossier et ses enfants structurels (titulaire, personne,
     * qualites, techniciens, outillage) par cascade.
     *
     * Refuse si le dossier est engage : un circuit demarre laisse une instance
     * Flowable et des entrees ACL derriere lui, et une autorisation delivree est
     * un document qui ne doit pas disparaitre en silence.
     */
    public void delete(Long id, AclClass aclClass) {
        DemandeInstallateur entity = demandeInstallateurRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(InstallateurErrors.OBJECT_NOT_FOUND,
                        InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_FOUND));
        // Un brouillon ne s'efface que par son auteur (09/11/2026) : le kernel en decide.
        if (entity.getAclObjectIdentity() != null) {
            exigerLaMain(entity, aclClass);
        }

        if (entity.getWfProcessID() != null) {
            throw new BadRequestAlertException(InstallateurErrors.OBJECT_ENGAGED,
                    InstallateurErrors.CLASS, InstallateurErrors.OBJECT_ENGAGED);
        }
        // Une autorisation delivree est un document officiel : le dossier qui la
        // porte ne s'efface pas, meme si son circuit est termine.
        if (entity.getAttestations() != null && !entity.getAttestations().isEmpty()) {
            throw new BadRequestAlertException(InstallateurErrors.OBJECT_ENGAGED,
                    InstallateurErrors.CLASS, InstallateurErrors.OBJECT_ENGAGED);
        }
        demandeInstallateurRepository.delete(entity);
    }

    // -------------------------------------------------------------- workflow

    /**
     * Champs exiges pour SOUMETTRE, et seulement pour soumettre.
     *
     * Ces contraintes ne peuvent pas vivre en @NotBlank sur le DTO : le meme DTO
     * sert au brouillon, qui est legitimement partiel -- on ne perd pas une heure
     * de saisie parce qu'une coordonnee manque. La distinction brouillon /
     * soumission n'existe qu'ici, au niveau du service.
     *
     * Le message nomme TOUT ce qui manque en une fois, plutot que de renvoyer
     * l'utilisateur au premier champ vide et de recommencer au suivant.
     */
    public void exigerPourSoumission(DemandeInstallateurInputDTO input) {
        List<String> manques = new ArrayList<>();

        if (input.getNatureDemande() == null) { manques.add("la nature de la demande"); }

        // Le formulaire exige une copie de l'ancienne autorisation en cas de
        // renouvellement : sans sa reference, l'instruction ne peut pas la retrouver.
        if (input.getNatureDemande() == NatureDemande.RENOUVELLEMENT
                && estVide(input.getReferenceAutorisationAnterieure())) {
            manques.add("la reference de l'autorisation a renouveler");
        }

        // Le titulaire peut etre une societe ou un particulier, comme au Reseau. La
        // denomination sociale va dans `company`, le nom d'une personne physique dans
        // `clientName` : n'exiger que la premiere interdisait a un particulier de
        // deposer.
        if (input.getClient() == null
                || (estVide(input.getClient().getCompany())
                    && estVide(input.getClient().getClientName()))) {
            manques.add("l'identite de l'entreprise (denomination sociale ou nom)");
        }

        // ----- la personne du dossier
        //
        // Le formulaire nomme un representant legal, un requerant et un
        // responsable de l'activite, mais c'est la MEME personne : il porte
        // lui-meme « remplir cette partie si l'identite du requerant differe de
        // celle du representant ». Un seul controle, donc, et un seul saisi.
        //
        // La personne vit sur `applicant`, la table partagee : UNE SEULE par
        // dossier, en paire avec le `client` qui porte la structure. Le nom et
        // les prenoms s'y fondent dans `applicantName`, comme chez ASI.
        ApplicantDTO r = input.getApplicant();
        if (r == null) {
            manques.add("le representant legal de l'entreprise");
        } else {
            if (estVide(r.getApplicantName())) { manques.add("le representant : l'identite"); }
            if (estVide(r.getQualification())) { manques.add("le representant : la fonction"); }
            if (estVide(r.getEmail()))         { manques.add("le representant : l'adresse electronique"); }
            if (estVide(r.getAddress())) {
                manques.add("le representant : l'adresse permanente");
            }
        }

        // ----- les qualites demandees, rubrique 1
        //
        // Au moins une : sans elle, on ne sait ni ce qui est demande ni quel
        // tarif appliquer -- arreterFrais ne pose alors rien.
        if (input.getQualites() == null || input.getQualites().isEmpty()) {
            manques.add("au moins une qualite demandee (installateur, distributeur"
                    + " ou sous-distributeur)");
        }

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre soumis, il manque : " + String.join(", ", manques),
                    InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les donnees metier, sur le dossier tel qu'il va etre enregistre. Decision du 02/11/2026 :
     * le depot ne porte que la declaration ; le service les saisit a l'Etude technique, et
     * elles sont exigees quand il transmet (un retour reste libre).
     */
    private void exigerDonneesMetier(DemandeInstallateur entity) {
        List<String> manques = new ArrayList<>();

        // ----- l'etendue de l'activite, rubrique 2
        if (entity.getEtendues() == null || entity.getEtendues().isEmpty()) {
            manques.add("au moins une etendue d'activite (rubrique 2)");
        } else if (entity.getEtendues().contains(EtendueActivite.AUTRE)
                && estVide(entity.getEtendueAutrePrecision())) {
            manques.add("preciser l'autre etendue d'activite");
        }

        // ----- les techniciens specialistes, rubrique 5
        //
        // Au moins un : c'est ce qui fonde la competence technique de
        // l'entreprise, et l'instruction juge dessus.
        if (entity.getTechniciens() == null || entity.getTechniciens().isEmpty()) {
            manques.add("au moins un technicien specialiste (rubrique 5)");
        } else {
            for (int i = 0; i < entity.getTechniciens().size(); i++) {
                TechnicienSpecialiste t = entity.getTechniciens().get(i);
                if (t == null || estVide(t.getNom())) {
                    manques.add("le technicien n" + (i + 1) + " : le nom");
                }
                if (t != null && estVide(t.getQualification())) {
                    manques.add("le technicien n" + (i + 1) + " : la qualification");
                }
            }
        }

        // La ZONE GEOGRAPHIQUE (rubrique 8) n'est pas exigee : un dossier peut
        // legitimement n'avoir pas encore arrete ses implantations, et le
        // formulaire n'y met pas d'asterisque.

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre transmis, il manque : " + String.join(", ", manques),
                    InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_VALID);
        }
    }

    /** Vrai pour une chaine nulle, vide ou faite d'espaces. */
    private static boolean estVide(String v) {
        return v == null || v.trim().isEmpty();
    }

    private void exigerPiecesObligatoires(DemandeInstallateurInputDTO input, AclClass aclClass) {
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
                    InstallateurErrors.CLASS, InstallateurErrors.PIECES_MANQUANTES);
        }
    }

    // ------------------------------------------------------------------ frais

    /**
     * L'annexe tarifaire, rubrique 11 du formulaire, telle que le referentiel la
     * tient (en XAF) :
     *
     *     FRAIS_DOSSIER_DRRRS / INSTALLATEUR_DISTRIBUTEUR    100 000  installateur et/ou distributeur
     *     FRAIS_DOSSIER_DRRRS / SOUS_DISTRIBUTEUR             50 000  sous-distributeur seul
     *     REDEVANCE_DRRRS     / INSTALLATEUR               2 000 000
     *     REDEVANCE_DRRRS     / DISTRIBUTEUR               1 000 000
     *     REDEVANCE_DRRRS     / SOUS_DISTRIBUTEUR            150 000
     *
     * Les frais sont « payables lors du depot », la redevance « communiquee par
     * l'ARCEP apres validation du dossier ». Decisions du 22/10/2026 : en cas de
     * cumul, les redevances s'ADDITIONNENT ; la premiere annuite est facturee
     * avec les frais sur la fiche et l'ordre de recette ; un renouvellement paie
     * les memes montants qu'une nouvelle demande.
     */
    private static final String TYPE_FRAIS_DOSSIER = "FRAIS_DOSSIER_DRRRS";
    private static final String TYPE_REDEVANCE = "REDEVANCE_DRRRS";
    private static final String CLE_FRAIS_INSTALLATEUR_DISTRIBUTEUR = "INSTALLATEUR_DISTRIBUTEUR";
    private static final String CLE_FRAIS_SOUS_DISTRIBUTEUR = "SOUS_DISTRIBUTEUR";
    private static final String DEVISE_PAR_DEFAUT = "XAF";

    /**
     * Arrete les montants de la rubrique 11 sur le dossier, d'apres ses qualites.
     *
     * Un montant arrete n'est JAMAIS recalcule tant que la qualite qui le fonde
     * reste demandee : une revision du referentiel ne doit pas reecrire le prix
     * d'un dossier deja instruit, voire deja paye. Seul un changement de qualites
     * -- une correction a la Reception, par exemple -- fait poser la redevance
     * d'une qualite ajoutee, retirer celle d'une qualite retiree, et reprendre
     * les frais si leur ligne change (installateur et/ou distributeur, ou
     * sous-distributeur seul). Des frais ajustes a l'Etude restent donc tels
     * quels.
     *
     * Opere sur l'ENTITE, apres application de la saisie : ce sont les montants
     * deja conserves qui decident, pas ce que le client renvoie.
     *
     * Un parametre absent ou illisible, ou un referentiel muet, ne bloque PAS le
     * depot : le montant reste vide et c'est journalise (log.warn). Il sera pose
     * a la soumission suivante.
     */
    void arreterFrais(DemandeInstallateur entity) {
        Set<TypeAutorisation> demandees = EnumSet.noneOf(TypeAutorisation.class);
        if (entity.getQualites() != null) {
            entity.getQualites().stream()
                    .filter(q -> q != null && q.getQualite() != null)
                    .forEach(q -> demandees.add(q.getQualite()));
        }
        if (demandees.isEmpty()) {
            return;
        }

        // La ligne de frais que portaient les redevances deja arretees, ou null
        // si aucune ne l'etait encore.
        String ligneAvant = ligneDeFrais(
                entity.getRedevanceInstallateur() != null,
                entity.getRedevanceDistributeur() != null,
                entity.getRedevanceSousDistributeur() != null);

        entity.setRedevanceInstallateur(redevance(demandees, TypeAutorisation.INSTALLATEUR,
                entity.getRedevanceInstallateur()));
        entity.setRedevanceDistributeur(redevance(demandees, TypeAutorisation.DISTRIBUTEUR,
                entity.getRedevanceDistributeur()));
        entity.setRedevanceSousDistributeur(redevance(demandees, TypeAutorisation.SOUS_DISTRIBUTEUR,
                entity.getRedevanceSousDistributeur()));
        entity.setRedevanceAnnuelle(somme(entity.getRedevanceInstallateur(),
                entity.getRedevanceDistributeur(), entity.getRedevanceSousDistributeur()));

        String ligne = ligneDeFrais(demandees.contains(TypeAutorisation.INSTALLATEUR),
                demandees.contains(TypeAutorisation.DISTRIBUTEUR),
                demandees.contains(TypeAutorisation.SOUS_DISTRIBUTEUR));
        if (entity.getFraisDossier() == null || (ligneAvant != null && !ligneAvant.equals(ligne))) {
            entity.setFraisDossier(montantDuReferentiel(TYPE_FRAIS_DOSSIER, ligne, "Frais de dossier"));
        }

        if (estVide(entity.getDeviseFrais())) {
            entity.setDeviseFrais(DEVISE_PAR_DEFAUT);
        }
    }

    /**
     * La ligne de frais de l'annexe : « Installateur et/ou Distributeur » des que
     * l'une de ces qualites est demandee, sinon « Sous-Distributeur » ; null si
     * aucune qualite.
     */
    private static String ligneDeFrais(boolean installateur, boolean distributeur, boolean sousDistributeur) {
        if (installateur || distributeur) {
            return CLE_FRAIS_INSTALLATEUR_DISTRIBUTEUR;
        }
        return sousDistributeur ? CLE_FRAIS_SOUS_DISTRIBUTEUR : null;
    }

    /**
     * La redevance d'une qualite : celle deja arretee si la qualite reste
     * demandee, celle du referentiel si elle vient de l'etre, rien sinon.
     */
    private BigDecimal redevance(Set<TypeAutorisation> demandees, TypeAutorisation qualite, BigDecimal arretee) {
        if (!demandees.contains(qualite)) {
            return null;
        }
        return arretee != null ? arretee
                : montantDuReferentiel(TYPE_REDEVANCE, qualite.name(), "Redevance annuelle (" + qualite.name() + ")");
    }

    /** La somme des montants poses, ou null si aucun ne l'est. */
    private static BigDecimal somme(BigDecimal... montants) {
        BigDecimal total = null;
        for (BigDecimal m : montants) {
            if (m != null) {
                total = total == null ? m : total.add(m);
            }
        }
        return total;
    }

    /**
     * Le montant tenu par le referentiel (type et cle donnes), ou null s'il n'y
     * est pas, s'il est illisible ou si le referentiel ne repond pas -- chaque cas
     * est journalise.
     */
    private BigDecimal montantDuReferentiel(String type, String cle, String poste) {
        List<ParametreDTO> lignes;
        try {
            ParametresPage page = referentielInterface.getParametres(type, cle);
            lignes = (page == null || page.getContent() == null) ? List.of() : page.getContent();
        } catch (Exception e) {
            log.warn("{} : referentiel injoignable (parametre {} / {}) : {}. "
                    + "Le dossier est depose sans ce montant.", poste, type, cle, e.getMessage());
            return null;
        }

        String valeur = lignes.stream()
                .filter(p -> cle.equals(p.getCle()))
                .map(ParametreDTO::getValeur)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .orElse(null);
        if (valeur == null) {
            log.warn("{} absent(e) du referentiel (parametre {} / {}). "
                    + "Le dossier est depose sans ce montant.", poste, type, cle);
            return null;
        }

        BigDecimal montant = montantOuNull(valeur);
        if (montant == null) {
            log.warn("{} illisible dans le referentiel (parametre {} / {}) : « {} ». "
                    + "Le dossier est depose sans ce montant.", poste, type, cle, valeur);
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

    public DemandeInstallateurOutputDTO initAndSubmit(DemandeInstallateurInputDTO input, AclClass aclClass) throws Exception {
        exigerPourSoumission(input);
        if (aclClass == null) {
            throw new BadRequestAlertException(InstallateurErrors.ACL_CLASS_NOT_FOUND,
                    InstallateurErrors.CLASS, InstallateurErrors.ACL_CLASS_NOT_FOUND);
        }
        // Un dossier existant ne se soumet une premiere fois que s'il est encore un brouillon, et
        // par son auteur (09/11/2026) : ni le brouillon d'un autre, ni un circuit relance.
        if (input.getId() != null) {
            demandeInstallateurRepository.findById(input.getId()).ifPresent(d -> {
                if (d.getWfProcessID() != null) {
                    throw new BadRequestAlertException(InstallateurErrors.OBJECT_ENGAGED,
                            InstallateurErrors.CLASS, InstallateurErrors.OBJECT_ENGAGED);
                }
                if (d.getAclObjectIdentity() != null) {
                    exigerLaMain(d, aclClass);
                }
            });
        }
        exigerPiecesObligatoires(input, aclClass);

        input.setCreatedDate(ZonedDateTime.now());
        input.setSendedDate(ZonedDateTime.now());

        DemandeInstallateur entity = toEntityOrLoad(input);
        arreterFrais(entity);
        entity = demandeInstallateurRepository.save(entity);

        DemandeInstallateurOutputDTO output = demandeInstallateurOutputMapper.toDto(entity);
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

        return demandeInstallateurOutputMapper.toDto(entity);
    }

    /**
     * Transitions suivantes : le dossier existe et son instance de process tourne.
     */
    public DemandeInstallateurOutputDTO submit(DemandeInstallateurInputDTO input, AclClass aclClass) throws Exception {
        if (aclClass == null) {
            throw new BadRequestAlertException(InstallateurErrors.ACL_CLASS_NOT_FOUND,
                    InstallateurErrors.CLASS, InstallateurErrors.ACL_CLASS_NOT_FOUND);
        }
        if (input.getId() == null) {
            throw new BadRequestAlertException(InstallateurErrors.OBJECT_NOT_VALID,
                    InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_VALID);
        }

        DemandeInstallateur entity = demandeInstallateurRepository.findById(input.getId())
                .orElseThrow(() -> new BadRequestAlertException(InstallateurErrors.OBJECT_NOT_FOUND,
                        InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_FOUND));

        // Le dossier complet n'est exige qu'a la saisie -- depot web, Reception, ou
        // retour de la Numerotation --, comme au Reseau. Aux etapes suivantes
        // (Numerotation, Chef Centre, Technique...) l'agent decide sur un dossier
        // deja complet et n'en renvoie pas forcement tout le graphe.
        if (enSaisie(entity)) {
            exigerPourSoumission(input);
            exigerPiecesObligatoires(input, aclClass);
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

        demandeInstallateurInputMapper.partialUpdate(entity, input);
        if (aLaTache(entity, TACHE_ETUDE_FACTURATION) && !FLUX_RETOUR_ETUDE.equals(input.getDecision())) {
            exigerDonneesMetier(entity);
        }
        if (aLaTache(entity, TACHE_PREUVE_PAIEMENT)) {
            exigerPreuvePaiement(entity);
        }
        rattacherEnfants(entity);
        arreterFrais(entity);
        entity = demandeInstallateurRepository.save(entity);

        DemandeInstallateurOutputDTO output = demandeInstallateurOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());

        publierPiecesJointes(input, output, entity, aclClass);

        // La variable `data` que lisent les ecouteurs du circuit -- dont la decharge,
        // sur l'« Accepter » de la Numerotation -- porte ainsi le nom de l'agent qui decide.
        output.setAgentDecision(currentUser.nomPourCommentaire());
        // Le destinataire des notifications du demandeur en ligne (retour, paiement, cloture).
        output.setDemandeurEnLigne(demandeurEnLigne(entity));
        // La fiche de facturation (« Pour Validation » de l'Etude technique) et l'ordre de
        // recette (« Pour Validation » de l'Ordre de Recette) impriment les postes de la
        // rubrique 11 -- frais de dossier, puis une redevance annuelle par qualite --, avec
        // leur code comptable tenu par le referentiel.
        if (produitUnDocumentDeFacturation(entity)) {
            String codeFrais = codeComptable(CLE_FRAIS_DOSSIER);
            output.setCodeNatureFraisDossier(codeFrais);
            output.setLignesFacturation(lignesFacturation(output, codeFrais, codeComptable(CLE_CODE_REDEVANCE)));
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

        saveWorkflowCommentaire(input.getCommentaire(), entity, aclClass);

        return demandeInstallateurOutputMapper.toDto(entity);
    }

    /**
     * Enregistrement sans franchir d'etape : le circuit n'est pas sollicite.
     */
    public DemandeInstallateurOutputDTO saveAsDraft(DemandeInstallateurInputDTO input, AclClass aclClass) {
        if (aclClass == null) {
            throw new BadRequestAlertException(InstallateurErrors.ACL_CLASS_NOT_FOUND,
                    InstallateurErrors.CLASS, InstallateurErrors.ACL_CLASS_NOT_FOUND);
        }

        // Un dossier engage ne s'ecrit, meme sans franchir d'etape, que par qui a la main
        // sur la tache : le service a l'Etude, pour les donnees metier. Un brouillon, par son
        // auteur (09/11/2026) : le kernel ne donne WRITE qu'a lui.
        if (input.getId() != null) {
            demandeInstallateurRepository.findById(input.getId())
                    .filter(d -> d.getWfProcessID() != null || d.getAclObjectIdentity() != null)
                    .ifPresent(d -> exigerLaMain(d, aclClass));
        }

        DemandeInstallateur entity = toEntityOrLoad(input);
        entity = demandeInstallateurRepository.save(entity);

        DemandeInstallateurOutputDTO output = demandeInstallateurOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());

        publierPiecesJointes(input, output, entity, aclClass);

        // Le brouillon n'est visible que de son auteur TANT QU'IL N'EST PAS SOUMIS.
        // Une fois le circuit demarre, les droits appartiennent au moteur : les
        // reecrire ici retirerait le groupe de la tache en cours (ex. ChefCentre)
        // et le dossier sortirait de ses listes « en cours ». Meme garde qu'au
        // Reseau et que HomologationService.saveHomologationAsDraft.
        boolean circuitDemarre = entity.getWfProcessID() != null;
        entity = persistAndApplySecurity(entity,
                circuitDemarre ? null : Arrays.asList(currentUser.getEmployeSid()),
                circuitDemarre ? null : new ArrayList<>(), aclClass);

        return demandeInstallateurOutputMapper.toDto(entity);
    }

    // ------------------------------------------------------------- internes

    /** Cle de la tache de saisie dans processInstallateur.bpmn20.xml (meme id que processReseau). */
    private static final String TACHE_SAISIE = "Task_saisie";

    /** Cle du depot web, ou le deposant complete et soumet lui-meme son dossier. */
    private static final String TACHE_DEPOT_WEB = "Task_depot_web";

    /**
     * Vrai si la tache active du dossier est une saisie -- Reception ou depot web --,
     * ou s'il n'a pas de tache active connue.
     */
    private boolean enSaisie(DemandeInstallateur entity) {
        if (entity.getWfProcessID() == null) {
            return true;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache == null || TACHE_SAISIE.equals(tache.getTaskDefinitionKey())
                || TACHE_DEPOT_WEB.equals(tache.getTaskDefinitionKey());
    }

    /** Cle de la tache « Insertion de la Preuve de Paiement » dans le circuit. */
    private static final String TACHE_PREUVE_PAIEMENT = "Task_preuve_paiement";

    /** Vrai si la tache active du dossier est celle-ci. */
    /** Refuse qui n'a pas la main sur le dossier : le kernel en decide, et lui seul. */
    private void exigerLaMain(DemandeInstallateur entity, AclClass aclClass) {
        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), entity.getId(), currentUser.getSid());
        if (!Permission.WRITE.name().equals(permission)
                && !Permission.INH_WRITE.name().equals(permission)) {
            throw new BadRequestAlertException(InstallateurErrors.OBJECT_NOT_AUTHORIZED,
                    InstallateurErrors.CLASS, InstallateurErrors.OBJECT_NOT_AUTHORIZED);
        }
    }

    /**
     * Le SID du demandeur d'un dossier depose en ligne : qui a demarre le circuit, ou, a la premiere
     * soumission, l'utilisateur courant. Null pour un dossier depose au guichet.
     */
    private String demandeurEnLigne(DemandeInstallateur entity) {
        if (!Boolean.TRUE.equals(entity.getWeb())) {
            return null;
        }
        return entity.getWfProcessID() != null
                ? workflowService.initiateurDe(entity.getWfProcessID())
                : currentUser.getEmployeSid();
    }

    private boolean aLaTache(DemandeInstallateur entity, String cle) {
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
    private void exigerPreuvePaiement(DemandeInstallateur entity) {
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
                    InstallateurErrors.CLASS, InstallateurErrors.PREUVE_PAIEMENT_MANQUANTE);
        }
    }

    /** Cle de la tache « Établir l'Ordre de Recette » dans processInstallateur.bpmn20.xml. */
    private static final String TACHE_ORDRE_RECETTE = "Task_ordre_recette";

    /**
     * Cle de la tache « Validation du Traitement » du Directeur DRRRS : a sa validation, le
     * circuit refait le rapport technique et la fiche de facturation, revetus de son visa.
     */
    private static final String TACHE_VALIDATION_TRAITEMENT = "Task_validation_traitement";

    /** Cle de la tache « Étude Technique », ou la fiche de facturation est produite. */
    private static final String TACHE_ETUDE_FACTURATION = "Task_etude";
    /** Le retour de l'Etude vers l'Analyse : il n'exige pas les donnees metier. */
    private static final String FLUX_RETOUR_ETUDE = "Flow_etude_retour";

    /** Code comptable des frais de dossier DRRRS dans le referentiel : un seul code pour tous les types
     *  DRRRS, distinct du FRAIS_DOSSIER de l'ASI (meme cle que le front). */
    private static final String TYPE_CODE_COMPTABLE = "CODE_COMPTABLE";
    private static final String CLE_FRAIS_DOSSIER = "FRAIS_DOSSIER_DRRRS";
    /** Code comptable de la redevance annuelle des installateurs (meme cle que le front). */
    private static final String CLE_CODE_REDEVANCE = "REDEVANCE_INSTALLATEUR";

    /**
     * Les postes de la rubrique 11 a facturer, dans l'ordre de l'annexe : les
     * frais de dossier (eventuellement ajustes a l'Etude), puis la redevance
     * annuelle de chaque qualite demandee. Un poste sans montant est omis ; sans
     * aucun, null -- les modeles retombent alors sur leur ligne de frais de dossier.
     */
    private static List<LigneFacturationDTO> lignesFacturation(DemandeInstallateurOutputDTO output,
                                                               String codeFrais, String codeRedevance) {
        List<LigneFacturationDTO> lignes = new ArrayList<>();
        ajouter(lignes, "Frais de dossier", codeFrais, output.getFraisDossier());
        ajouter(lignes, "Redevance annuelle — installateur", codeRedevance, output.getRedevanceInstallateur());
        ajouter(lignes, "Redevance annuelle — distributeur", codeRedevance, output.getRedevanceDistributeur());
        ajouter(lignes, "Redevance annuelle — sous-distributeur", codeRedevance, output.getRedevanceSousDistributeur());
        return lignes.isEmpty() ? null : lignes;
    }

    private static void ajouter(List<LigneFacturationDTO> lignes, String designation, String code, BigDecimal montant) {
        if (montant != null) {
            lignes.add(new LigneFacturationDTO(designation, code, BigDecimal.ONE, montant, montant));
        }
    }

    /**
     * Vrai a l'Etude technique (la fiche de facturation, comme l'ASI) et a l'Ordre de Recette
     * (l'ordre de recette, etabli par la Comptabilite) : les deux impriment le code comptable.
     * Vrai aussi a la Validation du traitement, ou le circuit refait la fiche avec le visa du
     * Directeur DRRRS.
     */
    private boolean produitUnDocumentDeFacturation(DemandeInstallateur entity) {
        if (entity.getWfProcessID() == null) {
            return false;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache != null && (TACHE_ETUDE_FACTURATION.equals(tache.getTaskDefinitionKey())
                || TACHE_VALIDATION_TRAITEMENT.equals(tache.getTaskDefinitionKey())
                || TACHE_ORDRE_RECETTE.equals(tache.getTaskDefinitionKey()));
    }

    /**
     * Le code nature d'un poste (cle CODE_COMPTABLE), tel que le referentiel le
     * tient ; null s'il n'y est pas ou si le referentiel ne repond pas. La decision
     * n'en depend pas : la fiche imprime alors « — » dans la colonne Code nature.
     */
    private String codeComptable(String cle) {
        try {
            ParametresPage page = referentielInterface.getParametres(TYPE_CODE_COMPTABLE, cle);
            if (page == null || page.getContent() == null) {
                return null;
            }
            return page.getContent().stream()
                    .filter(p -> cle.equals(p.getCle()))
                    .map(ParametreDTO::getValeur)
                    .filter(v -> v != null && !v.isBlank())
                    .map(String::trim)
                    .findFirst()
                    .orElse(null);
        } catch (Exception e) {
            log.warn("Code comptable {} injoignable dans le referentiel : {}. "
                    + "La fiche de facturation l'imprimera « — ».", cle, e.getMessage());
            return null;
        }
    }

    private DemandeInstallateur toEntityOrLoad(DemandeInstallateurInputDTO input) {
        if (input.getId() != null) {
            Optional<DemandeInstallateur> existant = demandeInstallateurRepository.findById(input.getId());
            if (existant.isPresent()) {
                DemandeInstallateur entity = existant.get();
                demandeInstallateurInputMapper.partialUpdate(entity, input);
                return entity;
            }
        }
        return demandeInstallateurInputMapper.toEntity(input);
    }

    /**
     * Reporte sur l'entite ce que le moteur a decide, puis rejoue la securite.
     */
    private DemandeInstallateur appliquerRetourMoteur(BpmJob bpmJob, AclClass aclClass) throws Exception {
        DemandeInstallateurOutputDTO output = (DemandeInstallateurOutputDTO) bpmJob.getDataObject();

        // On repart de l'instance GEREE, jamais d'une entite reconstruite : le DTO
        // porterait une collection neuve, et le merge ferait lever Hibernate sur
        // orphanRemoval. Il ne porte pas non plus l'aclObjectIdentity.
        DemandeInstallateur entity = output.getId() != null
                ? demandeInstallateurRepository.findById(output.getId()).orElse(null)
                : null;
        if (entity == null) {
            entity = demandeInstallateurOutputMapper.toEntity(output);
        } else {
            demandeInstallateurOutputMapper.partialUpdate(entity, output);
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
    private List<String> lecteursAvecLeDemandeur(DemandeInstallateur entity, BpmJob bpmJob) {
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
    private DemandeInstallateur persistAndApplySecurity(DemandeInstallateur entity,
                                                        List<String> authors, List<String> readers,
                                                        AclClass aclClass) {
        if (entity.getId() != null) {
            demandeInstallateurRepository.findById(entity.getId()).ifPresent(recent -> {
                if (entity.getAclObjectIdentity() == null) {
                    entity.setAclObjectIdentity(recent.getAclObjectIdentity());
                }
            });
        }

        rattacherEnfants(entity);

        DemandeInstallateur persiste = demandeInstallateurRepository.save(entity);

        try {
            if (authors != null && readers != null) {
                kernelInterface.applySecurity(aclClass.getClasse(), persiste.getId(), authors, readers,
                        new ArrayList<>(), null, null, persiste.getAclObjectIdentity() == null, false);
            }
            if (persiste.getAclObjectIdentity() == null) {
                persiste = setAclObjectIdentity(persiste, aclClass);
                persiste = demandeInstallateurRepository.save(persiste);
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
     */
    private void rattacherEnfants(DemandeInstallateur entity) {
        if (entity.getClient() != null) {
            entity.getClient().setDemandeInstallateur(entity);
        }
        if (entity.getApplicant() != null) {
            entity.getApplicant().setDemandeInstallateur(entity);
        }
        if (entity.getTechniciens() != null) {
            entity.getTechniciens().forEach(t -> t.setDemandeInstallateur(entity));
        }
        if (entity.getOutillages() != null) {
            entity.getOutillages().forEach(o -> o.setDemandeInstallateur(entity));
        }
        if (entity.getVehiculesAffectes() != null) {
            entity.getVehiculesAffectes().forEach(v -> v.setDemandeInstallateur(entity));
        }
        if (entity.getQualites() != null) {
            entity.getQualites().forEach(e -> e.setDemandeInstallateur(entity));
        }
        if (entity.getRapportTechnique() != null) {
            entity.getRapportTechnique().setDemandeInstallateur(entity);
        }
        if (entity.getAttestations() != null) {
            entity.getAttestations().forEach(a -> a.setDemandeInstallateur(entity));
        }
    }

    public DemandeInstallateur setAclObjectIdentity(DemandeInstallateur entity, AclClass aclClass) {
        Integer aclObjectIdentityID = kernelInterface.findACLObjectIdentity(aclClass.getId(), entity.getId());
        if (aclObjectIdentityID == null) {
            return entity;
        }
        AclObjectIdentity aclObjectIdentity = new AclObjectIdentity();
        aclObjectIdentity.setId(aclObjectIdentityID.longValue());
        entity.setAclObjectIdentity(aclObjectIdentity);
        return entity;
    }

    private void publierPiecesJointes(DemandeInstallateurInputDTO input, DemandeInstallateurOutputDTO output,
                                      DemandeInstallateur entity, AclClass aclClass) {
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

    private void saveWorkflowCommentaire(String texte, DemandeInstallateur entity, AclClass aclClass) {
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
