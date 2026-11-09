package picosoft.biz.arcep.service;

import picosoft.biz.arcep.domain.declaratif.ServiceDeclare;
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
import picosoft.biz.arcep.controller.errors.DeclaratifErrors;
import picosoft.biz.arcep.domain.declaratif.DemandeDeclaratif;
import picosoft.biz.arcep.domain.shared.Commentaire;
import picosoft.biz.arcep.repository.CommentaireRepository;
import picosoft.biz.arcep.repository.DemandeDeclaratifRepository;
import picosoft.biz.arcep.service.criteria.DemandeDeclaratifCriteria;
import picosoft.biz.arcep.domain.declaratif.enumeration.*;
import picosoft.biz.arcep.service.dto.DemandeDeclaratifDTO;
import picosoft.biz.arcep.service.dto.ApplicantDTO;
import picosoft.biz.arcep.service.dto.ServiceDeclareDeclaratifDTO;
import picosoft.biz.arcep.service.dto.LigneFacturationDTO;
import picosoft.biz.arcep.service.dto.DemandeDeclaratifInputDTO;
import picosoft.biz.arcep.service.dto.DemandeDeclaratifOutputDTO;
import picosoft.biz.arcep.service.mapper.DemandeDeclaratifInputMapper;
import picosoft.biz.arcep.service.mapper.DemandeDeclaratifMapper;
import picosoft.biz.arcep.service.mapper.DemandeDeclaratifOutputMapper;

import javax.transaction.Transactional;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * Service metier de la declaration des activites relevant du regime declaratif.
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
public class DemandeDeclaratifService {

    private final Logger log = LoggerFactory.getLogger(DemandeDeclaratifService.class);

    private final DemandeDeclaratifRepository demandeDeclaratifRepository;
    private final DemandeDeclaratifQueryService demandeDeclaratifQueryService;
    private final DemandeDeclaratifMapper demandeDeclaratifMapper;
    private final DemandeDeclaratifInputMapper demandeDeclaratifInputMapper;
    private final DemandeDeclaratifOutputMapper demandeDeclaratifOutputMapper;
    private final CommentaireRepository commentaireRepository;
    private final KernelInterface kernelInterface;
    private final WorkflowService workflowService;
    private final CurrentUser currentUser;
    private final ReferentielInterface referentielInterface;

    public DemandeDeclaratifService(DemandeDeclaratifRepository demandeDeclaratifRepository,
                                      DemandeDeclaratifQueryService demandeDeclaratifQueryService,
                                      DemandeDeclaratifMapper demandeDeclaratifMapper,
                                      DemandeDeclaratifInputMapper demandeDeclaratifInputMapper,
                                      DemandeDeclaratifOutputMapper demandeDeclaratifOutputMapper,
                                      CommentaireRepository commentaireRepository,
                                      KernelInterface kernelInterface,
                                      WorkflowService workflowService,
                                      CurrentUser currentUser,
                                      ReferentielInterface referentielInterface) {
        this.demandeDeclaratifRepository = demandeDeclaratifRepository;
        this.demandeDeclaratifQueryService = demandeDeclaratifQueryService;
        this.demandeDeclaratifMapper = demandeDeclaratifMapper;
        this.demandeDeclaratifInputMapper = demandeDeclaratifInputMapper;
        this.demandeDeclaratifOutputMapper = demandeDeclaratifOutputMapper;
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
    public DemandeDeclaratifDTO save(DemandeDeclaratifDTO dto) {
        if (dto.getId() != null) {
            Optional<DemandeDeclaratif> existant = demandeDeclaratifRepository.findById(dto.getId());
            if (existant.isPresent()) {
                DemandeDeclaratif gere = existant.get();
                demandeDeclaratifMapper.partialUpdate(gere, dto);
                rattacherEnfants(gere);
                return demandeDeclaratifMapper.toDto(demandeDeclaratifRepository.save(gere));
            }
        }
        DemandeDeclaratif entity = demandeDeclaratifMapper.toEntity(dto);
        rattacherEnfants(entity);
        return demandeDeclaratifMapper.toDto(demandeDeclaratifRepository.save(entity));
    }

    public DemandeDeclaratifDTO update(Long id, DemandeDeclaratifDTO dto) {
        DemandeDeclaratif entity = demandeDeclaratifRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(DeclaratifErrors.OBJECT_NOT_FOUND,
                        DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_FOUND));
        demandeDeclaratifMapper.partialUpdate(entity, dto);
        rattacherEnfants(entity);
        return demandeDeclaratifMapper.toDto(demandeDeclaratifRepository.save(entity));
    }

    /**
     * Pose l'etape courante et note qui traite le dossier.
     *
     * Transpose d'AsiService.updateStep, comme au Reseau. Le circuit n'est PAS
     * sollicite : c'est un marquage, pas une transition. `sid` peut etre nul --
     * on retombe alors sur le SID de l'employe courant.
     */
    public DemandeDeclaratifDTO updateStep(Long id, Long step, String username, String sid) {
        DemandeDeclaratif entity = demandeDeclaratifRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(DeclaratifErrors.OBJECT_NOT_FOUND,
                        DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_FOUND));
        entity.setStep(step);
        entity.setAssignee(username);
        entity.setTraitedBy(username);
        entity.setSidTraitedBy(sid != null ? sid : currentUser.getEmployeSid());
        return demandeDeclaratifMapper.toDto(demandeDeclaratifRepository.save(entity));
    }

    public Page<DemandeDeclaratifDTO> findAll(DemandeDeclaratifCriteria criteria, Pageable pageable, Integer size) {
        return demandeDeclaratifQueryService.findByCriteria(criteria, pageable, size);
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
    public Optional<DemandeDeclaratifDTO> findOne(Long id) {
        AclClass aclClass = aclClassOuNull();
        return demandeDeclaratifRepository.findById(id).map(entity -> {
            DemandeDeclaratifDTO dto = demandeDeclaratifMapper.toDto(entity);
            String permission = permissionSur(aclClass, entity.getId());
            // La regle de byId (09/11/2026) : sans aucun droit au kernel sur un dossier qui a son
            // identite ACL, il ne se lit pas -- un compte connecte ne lit pas les dossiers des autres.
            if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
                throw new BadRequestAlertException(DeclaratifErrors.OBJECT_NOT_AUTHORIZED,
                        DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_AUTHORIZED);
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
     * La classe ACL du dossier, ou null si le kernel se tait.
     * Resolue UNE fois par lecture : `findOne` en a besoin deux fois.
     */
    private AclClass aclClassOuNull() {
        try {
            return kernelInterface.getaclClassByClassName(DemandeDeclaratif.class.getName());
        } catch (Exception e) {
            log.warn("classe ACL du dossier indisponible : {}", e.toString());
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
    public DemandeDeclaratifOutputDTO byId(Long id) {
        DemandeDeclaratif entity = demandeDeclaratifRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(DeclaratifErrors.OBJECT_NOT_FOUND,
                        DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_FOUND));

        AclClass aclClass = kernelInterface.getaclClassByClassName(DemandeDeclaratif.class.getName());
        if (aclClass == null) {
            throw new BadRequestAlertException(DeclaratifErrors.ACL_CLASS_NOT_FOUND,
                    DeclaratifErrors.CLASS, DeclaratifErrors.ACL_CLASS_NOT_FOUND);
        }

        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), id, currentUser.getSid());

        if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
            throw new BadRequestAlertException(DeclaratifErrors.OBJECT_NOT_AUTHORIZED,
                    DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_AUTHORIZED);
        }

        DemandeDeclaratifOutputDTO output = demandeDeclaratifOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());
        output.setUserPermission(permission);
        return output;
    }

    /**
     * Supprime le dossier et ses enfants structurels (titulaire, correspondant,
     * services, infrastructures) par cascade.
     *
     * Refuse si le dossier est engage : un circuit demarre laisse une instance
     * Flowable et des entrees ACL derriere lui, et une autorisation delivree est
     * un document qui ne doit pas disparaitre en silence.
     */
    public void delete(Long id, AclClass aclClass) {
        DemandeDeclaratif entity = demandeDeclaratifRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(DeclaratifErrors.OBJECT_NOT_FOUND,
                        DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_FOUND));
        // Un brouillon ne s'efface que par son auteur (09/11/2026) : le kernel en decide.
        if (entity.getAclObjectIdentity() != null) {
            exigerLaMain(entity, aclClass);
        }

        if (entity.getWfProcessID() != null) {
            throw new BadRequestAlertException(DeclaratifErrors.OBJECT_ENGAGED,
                    DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_ENGAGED);
        }
        // Une autorisation delivree est un document officiel : le dossier qui la
        // porte ne s'efface pas, meme si son circuit est termine.
        if (entity.getAttestations() != null && !entity.getAttestations().isEmpty()) {
            throw new BadRequestAlertException(DeclaratifErrors.OBJECT_ENGAGED,
                    DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_ENGAGED);
        }
        demandeDeclaratifRepository.delete(entity);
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
    public void exigerPourSoumission(DemandeDeclaratifInputDTO input) {
        List<String> manques = new ArrayList<>();

        if (input.getNatureDemande() == null) { manques.add("la nature de la demande"); }

        // PAS DE CONTROLE DE RENOUVELLEMENT ICI, contrairement aux huit autres
        // dossiers du module : ce formulaire ne renouvelle pas une
        // autorisation, il MODIFIE un certificat d'enregistrement. La
        // verification equivalente porte donc sur `numeroCertificat`, plus
        // bas, sous le type d'enregistrement -- qui est la vraie question de
        // la rubrique 4.

        // Le titulaire peut etre une societe ou un particulier. La raison sociale
        // va dans `company`, le nom d'une personne physique dans `clientName` :
        // n'exiger que le premier interdisait a un particulier de deposer, alors
        // que le formulaire lui ouvre explicitement ce droit.
        if (input.getClient() == null
                || (estVide(input.getClient().getCompany())
                    && estVide(input.getClient().getClientName()))) {
            manques.add("l'identite de l'exploitant (denomination sociale ou nom)");
        }

        // ----- le correspondant, rubriques 2 et 3
        //
        // Le formulaire marque les deux rubriques d'un asterisque, mais elles
        // designent la MEME personne : un seul correspondant est saisi, pour la
        // declaration comme pour le paiement.
        //
        // La personne vit sur `applicant`, la table partagee : UNE SEULE par
        // dossier, en paire avec le `client` qui porte la structure. Le nom et
        // les prenoms s'y fondent dans `applicantName`, comme chez ASI.
        ApplicantDTO r = input.getApplicant();
        if (r == null) {
            manques.add("le correspondant du dossier (rubriques 2 et 3)");
        } else {
            if (estVide(r.getApplicantName())) { manques.add("le correspondant : l'identite"); }
            if (estVide(r.getQualification())) { manques.add("le correspondant : la fonction"); }
            if (estVide(r.getEmail()))         { manques.add("le correspondant : l'adresse electronique"); }
            if (estVide(r.getAddress())) {
                manques.add("le correspondant : l'adresse permanente");
            }
        }

        // ----- l'enregistrement, rubrique 4
        if (input.getTypeEnregistrement() == null) {
            manques.add("s'il s'agit d'une nouvelle declaration ou d'une modification");
        } else if (input.getTypeEnregistrement() == TypeEnregistrement.MODIFICATION_CERTIFICAT
                && estVide(input.getNumeroCertificat())) {
            // Modifier un certificat suppose de dire lequel.
            manques.add("le numero du certificat a modifier");
        }

        // ----- la categorie de l'annexe : elle fixe les montants dus (decision du 22/10/2026)
        if (input.getCategorie() == null) {
            manques.add("la categorie de l'activite (annexe du formulaire)");
        }

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre soumis, il manque : " + String.join(", ", manques),
                    DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les donnees metier, sur le dossier tel qu'il va etre enregistre. Decision du 02/11/2026 :
     * le depot ne porte que la declaration ; le service les saisit a l'Etude technique, et
     * elles sont exigees quand il transmet (un retour reste libre).
     */
    private void exigerDonneesMetier(DemandeDeclaratif entity) {
        List<String> manques = new ArrayList<>();

        // ----- la clientele cible, rubrique 5 : au moins une case
        boolean uneClientele = Boolean.TRUE.equals(entity.getClienteleGrandPublic())
                || Boolean.TRUE.equals(entity.getClienteleProfessionnels())
                || Boolean.TRUE.equals(entity.getClienteleOperateurs());
        if (!uneClientele) {
            manques.add("au moins un type de clientele cible");
        }

        // ----- la couverture, rubrique 6
        if (entity.getTypeCouverture() == null) {
            manques.add("la couverture geographique");
        } else if (entity.getTypeCouverture() == TypeCouverture.PROVINCE
                && estVide(entity.getProvinces())) {
            // « Province de : ... » sans province ne couvre rien.
            manques.add("la ou les provinces couvertes");
        }

        // ----- les services declares, rubrique 7
        //
        // C'est l'objet meme de la declaration : un dossier qui n'en porte
        // aucun ne declare rien.
        if (entity.getServices() == null || entity.getServices().isEmpty()) {
            manques.add("au moins un service a valeur ajoutee (rubrique 7)");
        } else {
            for (int i = 0; i < entity.getServices().size(); i++) {
                ServiceDeclare sd = entity.getServices().get(i);
                if (sd == null || sd.getTypeService() == null) {
                    manques.add("le service n" + (i + 1) + " : la nature");
                } else if (sd.getTypeService() == TypeServiceDeclare.AUTRE
                        && estVide(sd.getPrecisionAutre())) {
                    manques.add("le service n" + (i + 1) + " : preciser la nature");
                }
            }
        }

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre transmis, il manque : " + String.join(", ", manques),
                    DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_VALID);
        }
    }

    /** Vrai pour une chaine nulle, vide ou faite d'espaces. */
    private static boolean estVide(String v) {
        return v == null || v.trim().isEmpty();
    }

    private void exigerPiecesObligatoires(DemandeDeclaratifInputDTO input, AclClass aclClass) {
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
                    DeclaratifErrors.CLASS, DeclaratifErrors.PIECES_MANQUANTES);
        }
    }

    // ------------------------------------------------------------------ frais

    /**
     * Les montants de l'annexe du formulaire (page 7) dans le referentiel : un type
     * par poste, et la cle de la categorie (CategorieDeclaratif.cleReferentiel,
     * « DECLARATIF_KIOSQUE » par exemple). Decisions du 22/10/2026 : la categorie se
     * choisit au formulaire, et l'on facture tous les montants FIXES de sa ligne --
     * frais d'instruction, contrepartie financiere, premiere annuite de la redevance
     * annuelle --, ensemble, sur la fiche et l'ordre de recette. Les contributions en
     * pourcentage du chiffre d'affaires restent hors dossier.
     */
    private static final String TYPE_FRAIS_DOSSIER = "FRAIS_DOSSIER_DRRRS";
    private static final String TYPE_CONTREPARTIE = "CONTREPARTIE_DRRRS";
    private static final String TYPE_REDEVANCE = "REDEVANCE_DRRRS";
    private static final String DEVISE_PAR_DEFAUT = "XAF";

    /**
     * Arrete les montants de la categorie, au DEPOT et une seule fois.
     *
     * Un montant n'est pose que s'il est absent : un dossier deja depose garde le
     * sien, faute de quoi une revision du referentiel reecrirait le prix de
     * dossiers deja instruits, voire deja payes. La contrepartie et la redevance ne
     * sont cherchees que pour les categories ou l'annexe en fixe une.
     *
     * Un parametre absent ou illisible, ou un referentiel muet, ne bloque PAS le
     * depot : le dossier part sans ce montant et c'est journalise (log.warn).
     */
    void arreterFrais(DemandeDeclaratifInputDTO input) {
        CategorieDeclaratif categorie = input.getCategorie();
        if (categorie != null) {
            if (input.getFraisDossier() == null) {
                input.setFraisDossier(montantDuReferentiel(TYPE_FRAIS_DOSSIER, categorie, "Frais d'instruction"));
            }
            if (input.getContrepartieFinanciere() == null && categorie.aUneContrepartie()) {
                input.setContrepartieFinanciere(
                        montantDuReferentiel(TYPE_CONTREPARTIE, categorie, "Contrepartie financiere"));
            }
            if (input.getRedevanceAnnuelle() == null && categorie.aUneRedevanceFixe()) {
                input.setRedevanceAnnuelle(montantDuReferentiel(TYPE_REDEVANCE, categorie, "Redevance annuelle"));
            }
        }
        if (estVide(input.getDeviseFrais())) {
            input.setDeviseFrais(DEVISE_PAR_DEFAUT);
        }
    }

    /**
     * Une categorie corrigee a la saisie (Reception, ou deposant web apres un retour)
     * change les montants dus : ceux du dossier sont repris d'apres la nouvelle. Les
     * frais d'instruction ne s'ajustent qu'a l'Etude technique, apres la saisie :
     * aucun ajustement n'est donc perdu.
     */
    private void reprendreFraisSiCategorieChange(DemandeDeclaratif entity, DemandeDeclaratifInputDTO input) {
        if (input.getCategorie() == null || input.getCategorie() == entity.getCategorie()) {
            return;
        }
        // Le partialUpdate ignore les valeurs nulles : un montant que la nouvelle
        // categorie n'a pas doit etre efface sur l'entite elle-meme.
        entity.setFraisDossier(null);
        entity.setContrepartieFinanciere(null);
        entity.setRedevanceAnnuelle(null);
        input.setFraisDossier(null);
        input.setContrepartieFinanciere(null);
        input.setRedevanceAnnuelle(null);
        arreterFrais(input);
    }

    /**
     * Le montant tenu par le referentiel (type donne, cle de la categorie), ou null
     * s'il n'y est pas, s'il est illisible ou si le referentiel ne repond pas --
     * chaque cas est journalise.
     */
    private BigDecimal montantDuReferentiel(String type, CategorieDeclaratif categorie, String poste) {
        String cle = categorie.cleReferentiel();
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

    public DemandeDeclaratifOutputDTO initAndSubmit(DemandeDeclaratifInputDTO input, AclClass aclClass) throws Exception {
        exigerPourSoumission(input);
        if (aclClass == null) {
            throw new BadRequestAlertException(DeclaratifErrors.ACL_CLASS_NOT_FOUND,
                    DeclaratifErrors.CLASS, DeclaratifErrors.ACL_CLASS_NOT_FOUND);
        }
        // Un dossier existant ne se soumet une premiere fois que s'il est encore un brouillon, et
        // par son auteur (09/11/2026) : ni le brouillon d'un autre, ni un circuit relance.
        if (input.getId() != null) {
            demandeDeclaratifRepository.findById(input.getId()).ifPresent(d -> {
                if (d.getWfProcessID() != null) {
                    throw new BadRequestAlertException(DeclaratifErrors.OBJECT_ENGAGED,
                            DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_ENGAGED);
                }
                if (d.getAclObjectIdentity() != null) {
                    exigerLaMain(d, aclClass);
                }
            });
        }
        exigerPiecesObligatoires(input, aclClass);

        input.setCreatedDate(ZonedDateTime.now());
        input.setSendedDate(ZonedDateTime.now());
        arreterFrais(input);

        DemandeDeclaratif entity = toEntityOrLoad(input);
        entity = demandeDeclaratifRepository.save(entity);

        DemandeDeclaratifOutputDTO output = demandeDeclaratifOutputMapper.toDto(entity);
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

        return demandeDeclaratifOutputMapper.toDto(entity);
    }

    /**
     * Transitions suivantes : le dossier existe et son instance de process tourne.
     */
    public DemandeDeclaratifOutputDTO submit(DemandeDeclaratifInputDTO input, AclClass aclClass) throws Exception {
        if (aclClass == null) {
            throw new BadRequestAlertException(DeclaratifErrors.ACL_CLASS_NOT_FOUND,
                    DeclaratifErrors.CLASS, DeclaratifErrors.ACL_CLASS_NOT_FOUND);
        }
        if (input.getId() == null) {
            throw new BadRequestAlertException(DeclaratifErrors.OBJECT_NOT_VALID,
                    DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_VALID);
        }

        DemandeDeclaratif entity = demandeDeclaratifRepository.findById(input.getId())
                .orElseThrow(() -> new BadRequestAlertException(DeclaratifErrors.OBJECT_NOT_FOUND,
                        DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_FOUND));

        // Le dossier complet n'est exige qu'a la saisie -- depot web, Reception, ou
        // retour de la Numerotation --, comme au Reseau. Aux etapes suivantes
        // (Numerotation, Chef Centre, Technique...) l'agent decide sur un dossier
        // deja complet et n'en renvoie pas forcement tout le graphe.
        if (enSaisie(entity)) {
            exigerPourSoumission(input);
            exigerPiecesObligatoires(input, aclClass);
            reprendreFraisSiCategorieChange(entity, input);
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

        demandeDeclaratifInputMapper.partialUpdate(entity, input);
        if (aLaTache(entity, TACHE_ETUDE_FACTURATION) && !FLUX_RETOUR_ETUDE.equals(input.getDecision())) {
            exigerDonneesMetier(entity);
        }
        if (aLaTache(entity, TACHE_PREUVE_PAIEMENT)) {
            exigerPreuvePaiement(entity);
        }
        rattacherEnfants(entity);
        entity = demandeDeclaratifRepository.save(entity);

        DemandeDeclaratifOutputDTO output = demandeDeclaratifOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());

        publierPiecesJointes(input, output, entity, aclClass);

        // La variable `data` que lisent les ecouteurs du circuit -- dont la decharge,
        // sur l'« Accepter » de la Numerotation -- porte ainsi le nom de l'agent qui decide.
        output.setAgentDecision(currentUser.nomPourCommentaire());
        // Le destinataire des notifications du demandeur en ligne (retour, paiement, cloture).
        output.setDemandeurEnLigne(demandeurEnLigne(entity));
        // La fiche de facturation (« Pour Validation » de l'Etude technique) et l'ordre de
        // recette (« Pour Validation » de l'Ordre de Recette) impriment les montants fixes de
        // la categorie -- frais d'instruction, contrepartie financiere, redevance annuelle --
        // avec leur code comptable tenu par le referentiel.
        if (produitUnDocumentDeFacturation(entity)) {
            String codeFrais = codeComptable(CLE_FRAIS_DOSSIER);
            output.setCodeNatureFraisDossier(codeFrais);
            output.setLignesFacturation(lignesFacturation(output, codeFrais,
                    codeComptable(CLE_CODE_CONTREPARTIE), codeComptable(CLE_CODE_REDEVANCE)));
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

        return demandeDeclaratifOutputMapper.toDto(entity);
    }

    /**
     * Enregistrement sans franchir d'etape : le circuit n'est pas sollicite.
     */
    public DemandeDeclaratifOutputDTO saveAsDraft(DemandeDeclaratifInputDTO input, AclClass aclClass) {
        if (aclClass == null) {
            throw new BadRequestAlertException(DeclaratifErrors.ACL_CLASS_NOT_FOUND,
                    DeclaratifErrors.CLASS, DeclaratifErrors.ACL_CLASS_NOT_FOUND);
        }

        // Un dossier engage ne s'ecrit, meme sans franchir d'etape, que par qui a la main
        // sur la tache : le service a l'Etude, pour les donnees metier. Un brouillon, par son
        // auteur (09/11/2026) : le kernel ne donne WRITE qu'a lui.
        if (input.getId() != null) {
            demandeDeclaratifRepository.findById(input.getId())
                    .filter(d -> d.getWfProcessID() != null || d.getAclObjectIdentity() != null)
                    .ifPresent(d -> exigerLaMain(d, aclClass));
        }

        DemandeDeclaratif entity = toEntityOrLoad(input);
        entity = demandeDeclaratifRepository.save(entity);

        DemandeDeclaratifOutputDTO output = demandeDeclaratifOutputMapper.toDto(entity);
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

        return demandeDeclaratifOutputMapper.toDto(entity);
    }

    // ------------------------------------------------------------- internes

    /** Cle de la tache de saisie dans processDeclaratif.bpmn20.xml (meme id que processReseau). */
    private static final String TACHE_SAISIE = "Task_saisie";

    /** Cle du depot web, ou le deposant complete et soumet lui-meme son dossier. */
    private static final String TACHE_DEPOT_WEB = "Task_depot_web";

    /**
     * Vrai si la tache active du dossier est une saisie -- Reception ou depot web --,
     * ou s'il n'a pas de tache active connue.
     */
    private boolean enSaisie(DemandeDeclaratif entity) {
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
    private void exigerLaMain(DemandeDeclaratif entity, AclClass aclClass) {
        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), entity.getId(), currentUser.getSid());
        if (!Permission.WRITE.name().equals(permission)
                && !Permission.INH_WRITE.name().equals(permission)) {
            throw new BadRequestAlertException(DeclaratifErrors.OBJECT_NOT_AUTHORIZED,
                    DeclaratifErrors.CLASS, DeclaratifErrors.OBJECT_NOT_AUTHORIZED);
        }
    }

    /**
     * Le SID du demandeur d'un dossier depose en ligne : qui a demarre le circuit, ou, a la premiere
     * soumission, l'utilisateur courant. Null pour un dossier depose au guichet.
     */
    private String demandeurEnLigne(DemandeDeclaratif entity) {
        if (!Boolean.TRUE.equals(entity.getWeb())) {
            return null;
        }
        return entity.getWfProcessID() != null
                ? workflowService.initiateurDe(entity.getWfProcessID())
                : currentUser.getEmployeSid();
    }

    private boolean aLaTache(DemandeDeclaratif entity, String cle) {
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
    private void exigerPreuvePaiement(DemandeDeclaratif entity) {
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
                    DeclaratifErrors.CLASS, DeclaratifErrors.PREUVE_PAIEMENT_MANQUANTE);
        }
    }

    /** Cle de la tache « Établir l'Ordre de Recette » dans processDeclaratif.bpmn20.xml. */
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
    /** Codes comptables de la contrepartie et de la redevance du declaratif (memes cles que le front). */
    private static final String CLE_CODE_CONTREPARTIE = "CONTREPARTIE_DECLARATIF";
    private static final String CLE_CODE_REDEVANCE = "REDEVANCE_DECLARATIF";

    /**
     * Les montants fixes de la categorie a facturer, dans l'ordre de l'annexe : les
     * frais d'instruction (eventuellement ajustes a l'Etude), la contrepartie
     * financiere et la redevance annuelle. Un poste sans montant est omis ; sans
     * aucun, null -- les modeles retombent alors sur leurs propres lignes.
     */
    private static List<LigneFacturationDTO> lignesFacturation(DemandeDeclaratifOutputDTO output, String codeFrais,
                                                               String codeContrepartie, String codeRedevance) {
        List<LigneFacturationDTO> lignes = new ArrayList<>();
        if (output.getFraisDossier() != null) {
            lignes.add(new LigneFacturationDTO("Frais d’instruction de dossier", codeFrais,
                    BigDecimal.ONE, output.getFraisDossier(), output.getFraisDossier()));
        }
        if (output.getContrepartieFinanciere() != null) {
            lignes.add(new LigneFacturationDTO("Contrepartie financière de la déclaration", codeContrepartie,
                    BigDecimal.ONE, output.getContrepartieFinanciere(), output.getContrepartieFinanciere()));
        }
        if (output.getRedevanceAnnuelle() != null) {
            lignes.add(new LigneFacturationDTO("Redevance annuelle d’exploitation", codeRedevance,
                    BigDecimal.ONE, output.getRedevanceAnnuelle(), output.getRedevanceAnnuelle()));
        }
        return lignes.isEmpty() ? null : lignes;
    }

    /**
     * Vrai a l'Etude technique (la fiche de facturation, comme l'ASI) et a l'Ordre de Recette
     * (l'ordre de recette, etabli par la Comptabilite) : les deux impriment le code comptable.
     * Vrai aussi a la Validation du traitement, ou le circuit refait la fiche avec le visa du
     * Directeur DRRRS.
     */
    private boolean produitUnDocumentDeFacturation(DemandeDeclaratif entity) {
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

    private DemandeDeclaratif toEntityOrLoad(DemandeDeclaratifInputDTO input) {
        if (input.getId() != null) {
            Optional<DemandeDeclaratif> existant = demandeDeclaratifRepository.findById(input.getId());
            if (existant.isPresent()) {
                DemandeDeclaratif entity = existant.get();
                demandeDeclaratifInputMapper.partialUpdate(entity, input);
                return entity;
            }
        }
        return demandeDeclaratifInputMapper.toEntity(input);
    }

    /**
     * Reporte sur l'entite ce que le moteur a decide, puis rejoue la securite.
     */
    private DemandeDeclaratif appliquerRetourMoteur(BpmJob bpmJob, AclClass aclClass) throws Exception {
        DemandeDeclaratifOutputDTO output = (DemandeDeclaratifOutputDTO) bpmJob.getDataObject();

        // On repart de l'instance GEREE, jamais d'une entite reconstruite : le DTO
        // porterait une collection neuve, et le merge ferait lever Hibernate sur
        // orphanRemoval. Il ne porte pas non plus l'aclObjectIdentity.
        DemandeDeclaratif entity = output.getId() != null
                ? demandeDeclaratifRepository.findById(output.getId()).orElse(null)
                : null;
        if (entity == null) {
            entity = demandeDeclaratifOutputMapper.toEntity(output);
        } else {
            demandeDeclaratifOutputMapper.partialUpdate(entity, output);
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
    private List<String> lecteursAvecLeDemandeur(DemandeDeclaratif entity, BpmJob bpmJob) {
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
    private DemandeDeclaratif persistAndApplySecurity(DemandeDeclaratif entity,
                                                        List<String> authors, List<String> readers,
                                                        AclClass aclClass) {
        if (entity.getId() != null) {
            demandeDeclaratifRepository.findById(entity.getId()).ifPresent(recent -> {
                if (entity.getAclObjectIdentity() == null) {
                    entity.setAclObjectIdentity(recent.getAclObjectIdentity());
                }
            });
        }

        rattacherEnfants(entity);

        DemandeDeclaratif persiste = demandeDeclaratifRepository.save(entity);

        try {
            if (authors != null && readers != null) {
                kernelInterface.applySecurity(aclClass.getClasse(), persiste.getId(), authors, readers,
                        new ArrayList<>(), null, null, persiste.getAclObjectIdentity() == null, false);
            }
            if (persiste.getAclObjectIdentity() == null) {
                persiste = setAclObjectIdentity(persiste, aclClass);
                persiste = demandeDeclaratifRepository.save(persiste);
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
    private void rattacherEnfants(DemandeDeclaratif entity) {
        if (entity.getClient() != null) {
            entity.getClient().setDemandeDeclaratif(entity);
        }
        if (entity.getApplicant() != null) {
            entity.getApplicant().setDemandeDeclaratif(entity);
        }
        if (entity.getInfrastructures() != null) {
            entity.getInfrastructures().forEach(i -> i.setDemandeDeclaratif(entity));
        }
        if (entity.getServices() != null) {
            entity.getServices().forEach(e -> e.setDemandeDeclaratif(entity));
        }
        if (entity.getRapportTechnique() != null) {
            entity.getRapportTechnique().setDemandeDeclaratif(entity);
        }
        if (entity.getAttestations() != null) {
            entity.getAttestations().forEach(a -> a.setDemandeDeclaratif(entity));
        }
    }

    public DemandeDeclaratif setAclObjectIdentity(DemandeDeclaratif entity, AclClass aclClass) {
        Integer aclObjectIdentityID = kernelInterface.findACLObjectIdentity(aclClass.getId(), entity.getId());
        if (aclObjectIdentityID == null) {
            return entity;
        }
        AclObjectIdentity aclObjectIdentity = new AclObjectIdentity();
        aclObjectIdentity.setId(aclObjectIdentityID.longValue());
        entity.setAclObjectIdentity(aclObjectIdentity);
        return entity;
    }

    private void publierPiecesJointes(DemandeDeclaratifInputDTO input, DemandeDeclaratifOutputDTO output,
                                      DemandeDeclaratif entity, AclClass aclClass) {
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

    private void saveWorkflowCommentaire(String texte, DemandeDeclaratif entity, AclClass aclClass) {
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
