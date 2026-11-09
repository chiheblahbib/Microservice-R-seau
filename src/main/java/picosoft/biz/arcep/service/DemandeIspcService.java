package picosoft.biz.arcep.service;

import picosoft.biz.arcep.domain.ispc.FonctionPointSemaphore;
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
import picosoft.biz.arcep.controller.errors.IspcErrors;
import picosoft.biz.arcep.domain.ispc.DemandeIspc;
import picosoft.biz.arcep.domain.shared.Commentaire;
import picosoft.biz.arcep.domain.shared.enumeration.TypeRessourceNumerotation;
import picosoft.biz.arcep.service.dto.RessourceAttribueeDTO;
import picosoft.biz.arcep.repository.CommentaireRepository;
import picosoft.biz.arcep.repository.DemandeIspcRepository;
import picosoft.biz.arcep.service.criteria.DemandeIspcCriteria;
import picosoft.biz.arcep.domain.ispc.enumeration.*;
import picosoft.biz.arcep.service.dto.ApplicantDTO;
import picosoft.biz.arcep.service.dto.FonctionPointSemaphoreDTO;
import picosoft.biz.arcep.service.dto.DemandeIspcDTO;
import picosoft.biz.arcep.service.dto.DemandeIspcInputDTO;
import picosoft.biz.arcep.service.dto.DemandeIspcOutputDTO;
import picosoft.biz.arcep.service.mapper.DemandeIspcInputMapper;
import picosoft.biz.arcep.service.mapper.DemandeIspcMapper;
import picosoft.biz.arcep.service.mapper.DemandeIspcOutputMapper;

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
 * Service metier de la demande d'attribution d'un code ISPC (code de point
 * semaphore international).
 *
 * TRANSPOSE DE DemandeUssdService, lui-meme transpose de DemandeReseauService,
 * le modele abouti du DRRRS : meme mecanique de circuit, ligne a ligne. Ne lui
 * sont propres que les regles du formulaire (exigerPourSoumission) et les
 * enfants a rattacher (les fonctions du point semaphore). Le montant des frais
 * de dossier vient du referentiel, comme pour l'USSD. Une correction de la
 * mecanique du reseau ou de l'USSD est a reporter ici.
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
public class DemandeIspcService {

    private final Logger log = LoggerFactory.getLogger(DemandeIspcService.class);

    private final DemandeIspcRepository demandeIspcRepository;
    private final DemandeIspcQueryService demandeIspcQueryService;
    private final DemandeIspcMapper demandeIspcMapper;
    private final DemandeIspcInputMapper demandeIspcInputMapper;
    private final DemandeIspcOutputMapper demandeIspcOutputMapper;
    private final CommentaireRepository commentaireRepository;
    private final KernelInterface kernelInterface;
    private final WorkflowService workflowService;
    private final CurrentUser currentUser;
    private final ReferentielInterface referentielInterface;
    private final RegistreNumerotationService registreNumerotationService;

    public DemandeIspcService(DemandeIspcRepository demandeIspcRepository,
                                      DemandeIspcQueryService demandeIspcQueryService,
                                      DemandeIspcMapper demandeIspcMapper,
                                      DemandeIspcInputMapper demandeIspcInputMapper,
                                      DemandeIspcOutputMapper demandeIspcOutputMapper,
                                      CommentaireRepository commentaireRepository,
                                      KernelInterface kernelInterface,
                                      WorkflowService workflowService,
                                      CurrentUser currentUser,
                                      ReferentielInterface referentielInterface,
                                      RegistreNumerotationService registreNumerotationService) {
        this.registreNumerotationService = registreNumerotationService;
        this.demandeIspcRepository = demandeIspcRepository;
        this.demandeIspcQueryService = demandeIspcQueryService;
        this.demandeIspcMapper = demandeIspcMapper;
        this.demandeIspcInputMapper = demandeIspcInputMapper;
        this.demandeIspcOutputMapper = demandeIspcOutputMapper;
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
    public DemandeIspcDTO save(DemandeIspcDTO dto) {
        dto.setCodeIspcAttribue(codeIspcDuServeur(dto.getId(), dto.getCodeIspcAttribue()));
        if (dto.getId() != null) {
            Optional<DemandeIspc> existant = demandeIspcRepository.findById(dto.getId());
            if (existant.isPresent()) {
                DemandeIspc gere = existant.get();
                demandeIspcMapper.partialUpdate(gere, dto);
                rattacherEnfants(gere);
                return demandeIspcMapper.toDto(demandeIspcRepository.save(gere));
            }
        }
        DemandeIspc entity = demandeIspcMapper.toEntity(dto);
        rattacherEnfants(entity);
        return demandeIspcMapper.toDto(demandeIspcRepository.save(entity));
    }

    public DemandeIspcDTO update(Long id, DemandeIspcDTO dto) {
        dto.setCodeIspcAttribue(codeIspcDuServeur(id, dto.getCodeIspcAttribue()));
        DemandeIspc entity = demandeIspcRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(IspcErrors.OBJECT_NOT_FOUND,
                        IspcErrors.CLASS, IspcErrors.OBJECT_NOT_FOUND));
        demandeIspcMapper.partialUpdate(entity, dto);
        rattacherEnfants(entity);
        return demandeIspcMapper.toDto(demandeIspcRepository.save(entity));
    }

    /**
     * Pose l'etape courante et note qui traite le dossier.
     *
     * Transpose d'AsiService.updateStep, comme DemandeReseauService.updateStep.
     * Le circuit n'est PAS sollicite : c'est un marquage, pas une transition.
     * `sid` peut etre nul -- on retombe alors sur le SID de l'employe courant.
     */
    public DemandeIspcDTO updateStep(Long id, Long step, String username, String sid) {
        DemandeIspc entity = demandeIspcRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(IspcErrors.OBJECT_NOT_FOUND,
                        IspcErrors.CLASS, IspcErrors.OBJECT_NOT_FOUND));
        entity.setStep(step);
        entity.setAssignee(username);
        entity.setTraitedBy(username);
        entity.setSidTraitedBy(sid != null ? sid : currentUser.getEmployeSid());
        return demandeIspcMapper.toDto(demandeIspcRepository.save(entity));
    }

    public Page<DemandeIspcDTO> findAll(DemandeIspcCriteria criteria, Pageable pageable, Integer size) {
        return demandeIspcQueryService.findByCriteria(criteria, pageable, size);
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
    public Optional<DemandeIspcDTO> findOne(Long id) {
        AclClass aclClass = aclClassOuNull();
        return demandeIspcRepository.findById(id).map(entity -> {
            DemandeIspcDTO dto = demandeIspcMapper.toDto(entity);
            String permission = permissionSur(aclClass, entity.getId());
            // La regle de byId (09/11/2026) : sans aucun droit au kernel sur un dossier qui a son
            // identite ACL, il ne se lit pas -- un compte connecte ne lit pas les dossiers des autres.
            if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
                throw new BadRequestAlertException(IspcErrors.OBJECT_NOT_AUTHORIZED,
                        IspcErrors.CLASS, IspcErrors.OBJECT_NOT_AUTHORIZED);
            }
            dto.setUserPermission(permission);

            // L'IDENTITE ACL, et pas seulement la permission -- correctif du
            // reseau du 24/09/2026. C'est cette lecture que le formulaire
            // appelle (GET /demande-ispcs/{id}) : sans classId, le front ne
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
     * La classe ACL du dossier ISPC, ou null si le kernel se tait.
     *
     * Resolue UNE fois par lecture : `findOne` en a besoin deux fois -- pour
     * interroger checkSecurity et pour poser l'identite sur le DTO -- et deux
     * appels rendraient la meme reponse au prix d'un aller-retour de plus.
     */
    private AclClass aclClassOuNull() {
        try {
            return kernelInterface.getaclClassByClassName(DemandeIspc.class.getName());
        } catch (Exception e) {
            log.warn("classe ACL du dossier ISPC indisponible : {}", e.toString());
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
    public DemandeIspcOutputDTO byId(Long id) {
        DemandeIspc entity = demandeIspcRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(IspcErrors.OBJECT_NOT_FOUND,
                        IspcErrors.CLASS, IspcErrors.OBJECT_NOT_FOUND));

        AclClass aclClass = kernelInterface.getaclClassByClassName(DemandeIspc.class.getName());
        if (aclClass == null) {
            throw new BadRequestAlertException(IspcErrors.ACL_CLASS_NOT_FOUND,
                    IspcErrors.CLASS, IspcErrors.ACL_CLASS_NOT_FOUND);
        }

        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), id, currentUser.getSid());

        if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
            throw new BadRequestAlertException(IspcErrors.OBJECT_NOT_AUTHORIZED,
                    IspcErrors.CLASS, IspcErrors.OBJECT_NOT_AUTHORIZED);
        }

        DemandeIspcOutputDTO output = demandeIspcOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());
        output.setUserPermission(permission);
        return output;
    }

    /**
     * Supprime le dossier et ses enfants structurels (titulaire, personne a
     * contacter, fonctions du point semaphore) par cascade.
     *
     * Refuse si le dossier est engage : un circuit demarre laisse une instance
     * Flowable et des entrees ACL derriere lui, et une attribution delivree est
     * un document qui ne doit pas disparaitre en silence.
     */
    public void delete(Long id, AclClass aclClass) {
        DemandeIspc entity = demandeIspcRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(IspcErrors.OBJECT_NOT_FOUND,
                        IspcErrors.CLASS, IspcErrors.OBJECT_NOT_FOUND));
        // Un brouillon ne s'efface que par son auteur (09/11/2026) : le kernel en decide.
        if (entity.getAclObjectIdentity() != null) {
            exigerLaMain(entity, aclClass);
        }

        if (entity.getWfProcessID() != null) {
            throw new BadRequestAlertException(IspcErrors.OBJECT_ENGAGED,
                    IspcErrors.CLASS, IspcErrors.OBJECT_ENGAGED);
        }
        // Une attribution delivree est un document officiel : le dossier qui la
        // porte ne s'efface pas, meme si son circuit est termine.
        if (entity.getAttestations() != null && !entity.getAttestations().isEmpty()) {
            throw new BadRequestAlertException(IspcErrors.OBJECT_ENGAGED,
                    IspcErrors.CLASS, IspcErrors.OBJECT_ENGAGED);
        }
        // Pas de garde par fonction : les fonctions declarees ne portent pas de
        // circuit propre. Le code ISPC est attribue d'un bloc, et c'est le
        // circuit du dossier -- teste juste au-dessus -- qui protege la suppression.
        demandeIspcRepository.delete(entity);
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
     * d'oublis. Chaque manque n'est nomme qu'une fois.
     *
     * Seule methode de validation propre au formulaire ISPC.
     */
    public void exigerPourSoumission(DemandeIspcInputDTO input) {
        List<String> manques = new ArrayList<>();

        // ----- le titulaire, rubriques 1 a 4
        //
        // Le titulaire peut etre une societe ou un particulier. La raison sociale
        // va dans `company`, le nom d'une personne physique dans `clientName` :
        // n'exiger que le premier interdisait a un particulier de deposer.
        if (input.getClient() == null
                || (estVide(input.getClient().getCompany())
                    && estVide(input.getClient().getClientName()))) {
            manques.add("l'identite du titulaire du reseau");
        }

        // ----- la personne a contacter, rubrique 5
        //
        // L'imprime ne demande d'elle QUE son identite et de quoi la joindre :
        // ni fonction, ni adresse. On n'exige donc pas `qualification` ni
        // `address`, que l'ecran ne propose pas -- les reclamer rendait toute
        // soumission impossible.
        //
        // Il vit sur `applicant`, la table partagee : UNE SEULE personne par
        // dossier, en paire avec le `client` qui porte la structure. Le nom et
        // les prenoms s'y fondent dans `applicantName`, comme chez ASI.
        ApplicantDTO r = input.getApplicant();
        if (r == null) {
            manques.add("la personne a contacter");
        } else {
            if (estVide(r.getApplicantName())) { manques.add("le contact : l'identite"); }
            if (estVide(r.getEmail()))         { manques.add("le contact : l'adresse electronique"); }
        }

        // ----- la nature de la demande
        //
        // Absente de l'imprime mais lue par toute la plomberie du module -- voir
        // DemandeIspc.natureDemande.
        if (input.getNatureDemande() == null) {
            manques.add("la nature de la demande");
        } else if (input.getNatureDemande() == NatureDemande.RENOUVELLEMENT
                && estVide(input.getReferenceAutorisationAnterieure())) {
            // Sans la reference du titre a renouveler, l'instruction ne peut pas
            // le retrouver.
            manques.add("la reference de l'autorisation a renouveler");
        }

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre soumis, il manque : " + String.join(", ", manques),
                    IspcErrors.CLASS, IspcErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les donnees metier, sur le dossier tel qu'il va etre enregistre. Decision du 02/11/2026 :
     * le depot ne porte que la declaration ; le service les saisit a l'Etude technique, et
     * elles sont exigees quand il transmet (un retour reste libre).
     */
    private void exigerDonneesMetier(DemandeIspc entity) {
        List<String> manques = new ArrayList<>();

        // ----- les fonctions dans le reseau, rubrique 6
        //
        // Au moins une cochee : le formulaire dit « plus d'une fonction peut
        // s'appliquer », ce qui suppose qu'au moins une s'applique. Un point
        // semaphore sans fonction declaree ne decrit rien.
        if (entity.getFonctions() == null || entity.getFonctions().isEmpty()) {
            manques.add("au moins une fonction dans le reseau (rubrique 6)");
        } else {
            for (int i = 0; i < entity.getFonctions().size(); i++) {
                FonctionPointSemaphore fn = entity.getFonctions().get(i);
                if (fn == null || fn.getFonction() == null) {
                    manques.add("la fonction n" + (i + 1) + " : la nature");
                } else if (fn.getFonction() == FonctionSemaphore.AUTRE
                        && estVide(fn.getPrecisionAutre())) {
                    // « Autre » cochee sans texte ne dit rien a l'instructeur.
                    manques.add("la fonction n" + (i + 1) + " : preciser la nature");
                }
            }
        }

        // ----- le point semaphore local, rubriques 7 a 9
        //
        // La rubrique 10 (lieu semaphore MPT en projet) n'est PAS exigee : elle
        // decrit un projet, que tout demandeur n'a pas.
        if (estVide(entity.getFabricantTypeSemaphore())) {
            manques.add("le fabricant et le type du point semaphore");
        }
        if (estVide(entity.getAdressePhysiqueSemaphore())) {
            manques.add("l'adresse physique du point semaphore");
        }
        if (entity.getDateMiseEnService() == null) {
            manques.add("la date de mise en service du point semaphore");
        }

        // ----- le point semaphore distant, rubriques 11 et 12
        //
        // Le CODE ISPC du distant (rubrique 13) n'est PAS exige : le
        // formulaire porte « s'il est connu ». Le reclamer refuserait un
        // dossier que le formulaire accepte.
        if (estVide(entity.getSemaphoreDistantNomAdresse())) {
            manques.add("le nom et l'adresse du point semaphore distant");
        }
        if (estVide(entity.getSemaphoreDistantEmplacement())) {
            manques.add("l'emplacement du point semaphore distant");
        }
        // S'il est donne, le code du distant a la forme d'un code ISPC (decision du
        // 21/10/2026 : les controles de forme sont bloquants).
        String codeDistant = FormesNumerotation.sansEspaces(entity.getSemaphoreDistantCodeIspc());
        if (codeDistant != null && !FormesNumerotation.estCodeIspc(codeDistant)) {
            manques.add("le code ISPC du point semaphore distant " + codeDistant + " n'a pas la forme "
                    + FormesNumerotation.FORME_ISPC);
        }

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre transmis, il manque : " + String.join(", ", manques),
                    IspcErrors.CLASS, IspcErrors.OBJECT_NOT_VALID);
        }
    }

    /** Vrai pour une chaine nulle, vide ou faite d'espaces. */
    private static boolean estVide(String v) {
        return v == null || v.trim().isEmpty();
    }

    private void exigerPiecesObligatoires(DemandeIspcInputDTO input, AclClass aclClass) {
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
                    IspcErrors.CLASS, IspcErrors.PIECES_MANQUANTES);
        }
    }

    /** Montant des frais de dossier ISPC dans le referentiel : type et cle du parametre. */
    private static final String TYPE_FRAIS_DOSSIER = "FRAIS_DOSSIER_DRRRS";
    private static final String CLE_FRAIS_ISPC = "ISPC";
    private static final String DEVISE_PAR_DEFAUT = "XAF";

    /**
     * Arrete le montant des frais de dossier, au DEPOT et une seule fois.
     *
     * Le formulaire ISPC n'a pas d'annexe tarifaire : le montant est celui que
     * tient le referentiel (parametre de type FRAIS_DOSSIER_DRRRS, cle ISPC, en
     * XAF). Il est arrete ICI, et nulle part ailleurs : le laisser au navigateur
     * reviendrait a laisser le demandeur fixer le prix de sa propre demande.
     *
     * Le montant n'est pose que s'il est absent : un dossier deja depose garde
     * le sien, faute de quoi une revision du referentiel reecrirait le prix de
     * dossiers deja instruits, voire deja payes.
     *
     * Un parametre absent ou illisible, ou un referentiel muet, ne bloque PAS le
     * depot : le dossier part sans montant et c'est journalise (log.warn).
     */
    void arreterFraisDossier(DemandeIspcInputDTO input) {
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
            ParametresPage page = referentielInterface.getParametres(TYPE_FRAIS_DOSSIER, CLE_FRAIS_ISPC);
            lignes = (page == null || page.getContent() == null) ? List.of() : page.getContent();
        } catch (Exception e) {
            log.warn("Frais de dossier ISPC : referentiel injoignable (parametre {} / {}) : {}. "
                    + "Le dossier est depose sans montant.", TYPE_FRAIS_DOSSIER, CLE_FRAIS_ISPC, e.getMessage());
            return null;
        }

        String valeur = lignes.stream()
                .filter(p -> CLE_FRAIS_ISPC.equals(p.getCle()))
                .map(ParametreDTO::getValeur)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .orElse(null);
        if (valeur == null) {
            log.warn("Frais de dossier ISPC absents du referentiel (parametre {} / {}). "
                    + "Le dossier est depose sans montant.", TYPE_FRAIS_DOSSIER, CLE_FRAIS_ISPC);
            return null;
        }

        BigDecimal montant = montantOuNull(valeur);
        if (montant == null) {
            log.warn("Frais de dossier ISPC illisibles dans le referentiel (parametre {} / {}) : « {} ». "
                    + "Le dossier est depose sans montant.", TYPE_FRAIS_DOSSIER, CLE_FRAIS_ISPC, valeur);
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
     * Premier depot : cree le dossier et demarre le circuit processIspc.
     */
    public DemandeIspcOutputDTO initAndSubmit(DemandeIspcInputDTO input, AclClass aclClass) throws Exception {
        input.setCodeIspcAttribue(codeIspcDuServeur(input.getId(), input.getCodeIspcAttribue()));
        exigerPourSoumission(input);
        if (aclClass == null) {
            throw new BadRequestAlertException(IspcErrors.ACL_CLASS_NOT_FOUND,
                    IspcErrors.CLASS, IspcErrors.ACL_CLASS_NOT_FOUND);
        }
        // Un dossier existant ne se soumet une premiere fois que s'il est encore un brouillon, et
        // par son auteur (09/11/2026) : ni le brouillon d'un autre, ni un circuit relance.
        if (input.getId() != null) {
            demandeIspcRepository.findById(input.getId()).ifPresent(d -> {
                if (d.getWfProcessID() != null) {
                    throw new BadRequestAlertException(IspcErrors.OBJECT_ENGAGED,
                            IspcErrors.CLASS, IspcErrors.OBJECT_ENGAGED);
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

        DemandeIspc entity = toEntityOrLoad(input);
        entity = demandeIspcRepository.save(entity);

        DemandeIspcOutputDTO output = demandeIspcOutputMapper.toDto(entity);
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

        return demandeIspcOutputMapper.toDto(entity);
    }

    /**
     * Transitions suivantes : le dossier existe et son instance de process tourne.
     */
    public DemandeIspcOutputDTO submit(DemandeIspcInputDTO input, AclClass aclClass) throws Exception {
        input.setCodeIspcAttribue(codeIspcDuServeur(input.getId(), input.getCodeIspcAttribue()));
        if (aclClass == null) {
            throw new BadRequestAlertException(IspcErrors.ACL_CLASS_NOT_FOUND,
                    IspcErrors.CLASS, IspcErrors.ACL_CLASS_NOT_FOUND);
        }
        if (input.getId() == null) {
            throw new BadRequestAlertException(IspcErrors.OBJECT_NOT_VALID,
                    IspcErrors.CLASS, IspcErrors.OBJECT_NOT_VALID);
        }

        DemandeIspc entity = demandeIspcRepository.findById(input.getId())
                .orElseThrow(() -> new BadRequestAlertException(IspcErrors.OBJECT_NOT_FOUND,
                        IspcErrors.CLASS, IspcErrors.OBJECT_NOT_FOUND));

        // Le dossier complet n'est exige qu'a la saisie -- premiere tache, ou
        // retour de la Numerotation. Aux etapes suivantes (Numerotation, Chef
        // Centre, Technique...) l'agent decide sur un dossier deja complet et
        // n'en renvoie pas forcement tout le graphe : comme isValidHomologation,
        // on ne rejoue pas la validation de depot.
        if (enSaisie(entity)) {
            exigerPourSoumission(input);
            exigerPiecesObligatoires(input, aclClass);
        }
        // A l'Etude technique, le code ISPC attribue part avec la decision, qui l'imprime.
        if (aLEtudeTechnique(entity)) {
            exigerCodeIspcAttribue(input.getCodeIspcAttribue());
        }
        // Tant que le dossier peut revenir a l'Etude, il n'avance qu'avec une ressource encore
        // libre : au registre, et sur les dossiers qui ne peuvent plus y revenir.
        if (RegistreNumerotationService.engageLesRessources(input.getDecision())) {
            registreNumerotationService.exigerRessourcesLibres(TypeRessourceNumerotation.CODE_ISPC,
                    new RegistreNumerotationService.DossierConsulte(entity.getId(), entity.getNatureDemande(), entity.getClient()),
                    java.util.Collections.singletonList(input.getCodeIspcAttribue() != null ? input.getCodeIspcAttribue() : entity.getCodeIspcAttribue()), ressourcesSurAutresDossiers(entity.getId()));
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

        // Le code ISPC attribue (champ simple) et la conclusion, saisis a l'Etude
        // technique, arrivent ici avec le reste du graphe, comme les
        // codes[].codeAttribue de l'USSD. Les fonctions eventuellement
        // remplacees sont rattachees au dossier avant d'etre ecrites.
        demandeIspcInputMapper.partialUpdate(entity, input);
        if (aLaTache(entity, TACHE_ETUDE_FACTURATION) && !FLUX_RETOUR_ETUDE.equals(input.getDecision())) {
            exigerDonneesMetier(entity);
        }
        if (aLaTache(entity, TACHE_PREUVE_PAIEMENT)) {
            exigerPreuvePaiement(entity);
        }
        rattacherEnfants(entity);
        entity = demandeIspcRepository.save(entity);

        DemandeIspcOutputDTO output = demandeIspcOutputMapper.toDto(entity);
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

        // Le dossier clos -- derniere signature, seule issue du circuit --, son code ISPC
        // entre au registre de numerotation.
        if (Boolean.TRUE.equals(entity.getEndProcess())) {
            inscrireAuRegistre(entity);
        }

        saveWorkflowCommentaire(input.getCommentaire(), entity, aclClass);

        return demandeIspcOutputMapper.toDto(entity);
    }

    /**
     * Enregistrement sans franchir d'etape : le circuit n'est pas sollicite.
     */
    public DemandeIspcOutputDTO saveAsDraft(DemandeIspcInputDTO input, AclClass aclClass) {
        input.setCodeIspcAttribue(codeIspcDuServeur(input.getId(), input.getCodeIspcAttribue()));
        if (aclClass == null) {
            throw new BadRequestAlertException(IspcErrors.ACL_CLASS_NOT_FOUND,
                    IspcErrors.CLASS, IspcErrors.ACL_CLASS_NOT_FOUND);
        }

        // Un dossier engage ne s'ecrit, meme sans franchir d'etape, que par qui a la main
        // sur la tache : le service a l'Etude, pour les donnees metier. Un brouillon, par son
        // auteur (09/11/2026) : le kernel ne donne WRITE qu'a lui.
        if (input.getId() != null) {
            demandeIspcRepository.findById(input.getId())
                    .filter(d -> d.getWfProcessID() != null || d.getAclObjectIdentity() != null)
                    .ifPresent(d -> exigerLaMain(d, aclClass));
        }

        DemandeIspc entity = toEntityOrLoad(input);
        entity = demandeIspcRepository.save(entity);

        DemandeIspcOutputDTO output = demandeIspcOutputMapper.toDto(entity);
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

        return demandeIspcOutputMapper.toDto(entity);
    }

    // ------------------------------------------------------------- internes

    /** Cle de la tache de saisie dans processIspc.bpmn20.xml (meme id que processReseau). */
    private static final String TACHE_SAISIE = "Task_saisie";

    /** Vrai si la tache active du dossier est la saisie (ou s'il n'a pas de tache active connue). */
    private boolean enSaisie(DemandeIspc entity) {
        if (entity.getWfProcessID() == null) {
            return true;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache == null || TACHE_SAISIE.equals(tache.getTaskDefinitionKey());
    }

    // -------------------------------------------------------- code ISPC attribue

    /** Cle de la tache « Étude Technique » dans processIspc.bpmn20.xml, ou le code s'attribue. */
    private static final String TACHE_ETUDE = "Task_etude";

    /** Vrai si la tache active du dossier est l'Etude technique. */
    private boolean aLEtudeTechnique(DemandeIspc entity) {
        if (entity.getWfProcessID() == null) {
            return false;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache != null && TACHE_ETUDE.equals(tache.getTaskDefinitionKey());
    }

    /**
     * Le CODE ISPC ATTRIBUE n'est ecrit qu'a l'Etude technique, comme le code attribue de
     * l'USSD. A toute autre etape -- depot compris --, il reprend la valeur enregistree :
     * sans cela, un deposant pouvait s'attribuer lui-meme un code, que la decision aurait
     * imprime. A l'Etude, il est ecrit sans espaces ; vide, il part en chaine vide, pour
     * que le technicien puisse l'effacer (le partialUpdate ignore les null).
     */
    private String codeIspcDuServeur(Long id, String recu) {
        DemandeIspc enregistre = id == null ? null : demandeIspcRepository.findById(id).orElse(null);
        if (enregistre == null || !aLEtudeTechnique(enregistre)) {
            return enregistre == null ? null : enregistre.getCodeIspcAttribue();
        }
        if (recu == null) {
            return null;
        }
        String net = FormesNumerotation.sansEspaces(recu);
        return net == null ? "" : net;
    }

    /** Le code ISPC attribue a l'Etude : vide (pas encore attribue), ou de la forme z-uuu-v. */
    private void exigerCodeIspcAttribue(String code) {
        if (code != null && !code.isEmpty() && !FormesNumerotation.estCodeIspc(code)) {
            throw new BadRequestAlertException("Le code ISPC attribue " + code + " n'a pas la forme "
                    + FormesNumerotation.FORME_ISPC, IspcErrors.CLASS, IspcErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les codes ISPC deja attribues hors du dossier `id` : le registre d'abord, puis le
     * code attribue des autres dossiers. A l'Etude, le technicien voit qu'un code est pris
     * avant de l'attribuer.
     *
     * Le registre ne se consulte qu'a l'Etude (decision du 09/11/2026) : seul qui y a la main
     * recoit cette liste (exigerLEtude).
     */
    public List<RessourceAttribueeDTO> codesIspcAttribuesAilleurs(Long id, AclClass aclClass) {
        exigerLEtude(id, aclClass);
        return registreNumerotationService.attribueesAilleurs(List.of(TypeRessourceNumerotation.CODE_ISPC),
                TypeRessourceNumerotation.CODE_ISPC,
                dossierConsulte(id), ressourcesSurAutresDossiers(id));
    }

    /** Ce que portent les autres dossiers, pour le registre : voir RegistreNumerotationService. */
    private List<RegistreNumerotationService.RessourceSurDossier> ressourcesSurAutresDossiers(Long id) {
        List<RegistreNumerotationService.RessourceSurDossier> surDossiers =
                demandeIspcRepository.findAttribuesHors(id == null ? -1L : id).stream()
                        .map(d -> new RegistreNumerotationService.RessourceSurDossier(TypeRessourceNumerotation.CODE_ISPC,
                                FormesNumerotation.sansEspaces(d.getCodeIspcAttribue()), d.getId(), d.getReference(),
                                d.getActivityName(), d.getEndProcess(),
                                RegistreNumerotationService.operateurDe(d.getClient()), d.getWfProcessID()))
                        .collect(Collectors.toList());
        return surDossiers;
    }

    /** La nature et le titulaire du dossier consulte disent s'il peut reconduire une ressource. */
    private RegistreNumerotationService.DossierConsulte dossierConsulte(Long id) {
        return (id == null ? java.util.Optional.<DemandeIspc>empty() : demandeIspcRepository.findById(id))
                .map(d -> new RegistreNumerotationService.DossierConsulte(id, d.getNatureDemande(), d.getClient()))
                .orElse(new RegistreNumerotationService.DossierConsulte(id, null, null));
    }

    /** Le code ISPC d'un dossier clos entre au registre, avec le point semaphore qu'il identifie. */
    private void inscrireAuRegistre(DemandeIspc entity) {
        String semaphore = estVide(entity.getFabricantTypeSemaphore()) ? null
                : "Semaphore : " + entity.getFabricantTypeSemaphore().trim()
                  + (estVide(entity.getAdressePhysiqueSemaphore()) ? "" : ", " + entity.getAdressePhysiqueSemaphore().trim());
        registreNumerotationService.inscrire(TypeRessourceNumerotation.CODE_ISPC, entity.getId(), entity.getReference(),
                entity.getClient(), semaphore, List.of(new RegistreNumerotationService.RessourceAInscrire(
                        FormesNumerotation.sansEspaces(entity.getCodeIspcAttribue()), null)));
    }

    /** Cle de la tache « Insertion de la Preuve de Paiement » dans le circuit. */
    private static final String TACHE_PREUVE_PAIEMENT = "Task_preuve_paiement";

    /** Vrai si la tache active du dossier est celle-ci. */
    /** Refuse qui n'a pas la main sur le dossier : le kernel en decide, et lui seul. */
    private void exigerLaMain(DemandeIspc entity, AclClass aclClass) {
        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), entity.getId(), currentUser.getSid());
        if (!Permission.WRITE.name().equals(permission)
                && !Permission.INH_WRITE.name().equals(permission)) {
            throw new BadRequestAlertException(IspcErrors.OBJECT_NOT_AUTHORIZED,
                    IspcErrors.CLASS, IspcErrors.OBJECT_NOT_AUTHORIZED);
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
            throw new BadRequestAlertException(IspcErrors.OBJECT_NOT_VALID, IspcErrors.CLASS, IspcErrors.OBJECT_NOT_VALID);
        }
        DemandeIspc entity = demandeIspcRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(IspcErrors.OBJECT_NOT_FOUND,
                        IspcErrors.CLASS, IspcErrors.OBJECT_NOT_FOUND));
        if (!aLaTache(entity, TACHE_ETUDE_FACTURATION)) {
            throw new BadRequestAlertException("Le registre de numerotation ne se consulte qu'a l'Etude technique",
                    IspcErrors.CLASS, IspcErrors.OBJECT_NOT_AUTHORIZED);
        }
        exigerLaMain(entity, aclClass);
    }

    /**
     * Le SID du demandeur d'un dossier depose en ligne : qui a demarre le circuit, ou, a la premiere
     * soumission, l'utilisateur courant. Null pour un dossier depose au guichet.
     */
    private String demandeurEnLigne(DemandeIspc entity) {
        if (!Boolean.TRUE.equals(entity.getWeb())) {
            return null;
        }
        return entity.getWfProcessID() != null
                ? workflowService.initiateurDe(entity.getWfProcessID())
                : currentUser.getEmployeSid();
    }

    private boolean aLaTache(DemandeIspc entity, String cle) {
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
    private void exigerPreuvePaiement(DemandeIspc entity) {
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
                    IspcErrors.CLASS, IspcErrors.PREUVE_PAIEMENT_MANQUANTE);
        }
    }

    /** Cle de la tache « Établir l'Ordre de Recette » dans processIspc.bpmn20.xml. */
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
    private boolean produitUnDocumentDeFacturation(DemandeIspc entity) {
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

    private DemandeIspc toEntityOrLoad(DemandeIspcInputDTO input) {
        if (input.getId() != null) {
            Optional<DemandeIspc> existant = demandeIspcRepository.findById(input.getId());
            if (existant.isPresent()) {
                DemandeIspc entity = existant.get();
                // Brouillon ou depot d'un dossier existant : le code ISPC attribue
                // saisi a l'Etude technique est ecrit ici par le partialUpdate.
                demandeIspcInputMapper.partialUpdate(entity, input);
                rattacherEnfants(entity);
                return entity;
            }
        }
        DemandeIspc neuve = demandeIspcInputMapper.toEntity(input);
        rattacherEnfants(neuve);
        return neuve;
    }

    /**
     * Reporte sur l'entite ce que le moteur a decide, puis rejoue la securite.
     */
    private DemandeIspc appliquerRetourMoteur(BpmJob bpmJob, AclClass aclClass) throws Exception {
        DemandeIspcOutputDTO output = (DemandeIspcOutputDTO) bpmJob.getDataObject();

        // On repart de l'instance GEREE, jamais d'une entite reconstruite : le DTO
        // porterait une collection neuve, et le merge ferait lever Hibernate sur
        // orphanRemoval. Il ne porte pas non plus l'aclObjectIdentity.
        DemandeIspc entity = output.getId() != null
                ? demandeIspcRepository.findById(output.getId()).orElse(null)
                : null;
        if (entity == null) {
            entity = demandeIspcOutputMapper.toEntity(output);
        } else {
            demandeIspcOutputMapper.partialUpdate(entity, output);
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
    private List<String> lecteursAvecLeDemandeur(DemandeIspc entity, BpmJob bpmJob) {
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
    private DemandeIspc persistAndApplySecurity(DemandeIspc entity,
                                                        List<String> authors, List<String> readers,
                                                        AclClass aclClass) {
        if (entity.getId() != null) {
            demandeIspcRepository.findById(entity.getId()).ifPresent(recent -> {
                if (entity.getAclObjectIdentity() == null) {
                    entity.setAclObjectIdentity(recent.getAclObjectIdentity());
                }
            });
        }

        rattacherEnfants(entity);

        DemandeIspc persiste = demandeIspcRepository.save(entity);

        try {
            if (authors != null && readers != null) {
                kernelInterface.applySecurity(aclClass.getClasse(), persiste.getId(), authors, readers,
                        new ArrayList<>(), null, null, persiste.getAclObjectIdentity() == null, false);
            }
            if (persiste.getAclObjectIdentity() == null) {
                persiste = setAclObjectIdentity(persiste, aclClass);
                persiste = demandeIspcRepository.save(persiste);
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
    private void rattacherEnfants(DemandeIspc entity) {
        if (entity.getClient() != null) {
            entity.getClient().setDemandeIspc(entity);
        }
        if (entity.getApplicant() != null) {
            entity.getApplicant().setDemandeIspc(entity);
        }
        if (entity.getFonctions() != null) {
            entity.getFonctions().forEach(fn -> fn.setDemandeIspc(entity));
        }
        if (entity.getRapportTechnique() != null) {
            entity.getRapportTechnique().setDemandeIspc(entity);
        }
        if (entity.getAttestations() != null) {
            entity.getAttestations().forEach(a -> a.setDemandeIspc(entity));
        }
    }

    public DemandeIspc setAclObjectIdentity(DemandeIspc entity, AclClass aclClass) {
        Integer aclObjectIdentityID = kernelInterface.findACLObjectIdentity(aclClass.getId(), entity.getId());
        if (aclObjectIdentityID == null) {
            return entity;
        }
        AclObjectIdentity aclObjectIdentity = new AclObjectIdentity();
        aclObjectIdentity.setId(aclObjectIdentityID.longValue());
        entity.setAclObjectIdentity(aclObjectIdentity);
        return entity;
    }

    private void publierPiecesJointes(DemandeIspcInputDTO input, DemandeIspcOutputDTO output,
                                      DemandeIspc entity, AclClass aclClass) {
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

    private void saveWorkflowCommentaire(String texte, DemandeIspc entity, AclClass aclClass) {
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
