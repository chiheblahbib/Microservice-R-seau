package picosoft.biz.arcep.service;

import picosoft.biz.arcep.domain.ussd.CodeUssdDejaAttribue;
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
import picosoft.biz.arcep.controller.errors.UssdErrors;
import picosoft.biz.arcep.domain.ussd.CodeUssd;
import picosoft.biz.arcep.domain.ussd.CodeUssdAttribution;
import picosoft.biz.arcep.domain.ussd.DemandeUssd;
import picosoft.biz.arcep.domain.shared.enumeration.TypeRessourceNumerotation;
import picosoft.biz.arcep.domain.shared.Commentaire;
import picosoft.biz.arcep.repository.CommentaireRepository;
import picosoft.biz.arcep.repository.CodeUssdAttributionRepository;
import picosoft.biz.arcep.repository.CodeUssdRepository;
import picosoft.biz.arcep.repository.DemandeUssdRepository;
import picosoft.biz.arcep.service.criteria.DemandeUssdCriteria;
import picosoft.biz.arcep.domain.ussd.enumeration.*;
import picosoft.biz.arcep.service.dto.ApplicantDTO;
import picosoft.biz.arcep.service.dto.RessourceAttribueeDTO;
import picosoft.biz.arcep.service.dto.CodeUssdAttributionDTO;
import picosoft.biz.arcep.service.dto.CodeUssdDTO;
import picosoft.biz.arcep.service.dto.CodeUssdDejaAttribueDTO;
import picosoft.biz.arcep.service.dto.DemandeUssdDTO;
import picosoft.biz.arcep.service.dto.DemandeUssdInputDTO;
import picosoft.biz.arcep.service.dto.DemandeUssdOutputDTO;
import picosoft.biz.arcep.service.mapper.DemandeUssdInputMapper;
import picosoft.biz.arcep.service.mapper.DemandeUssdMapper;
import picosoft.biz.arcep.service.mapper.DemandeUssdOutputMapper;

import javax.transaction.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.List;
import java.util.Optional;

/**
 * Service metier de la demande d'attribution de codes USSD.
 *
 * TRANSPOSE DE DemandeReseauService, le modele abouti du DRRRS : meme
 * mecanique de circuit, ligne a ligne. Ne lui sont propres que les regles du
 * formulaire (exigerPourSoumission), la source du montant des frais de dossier
 * (le referentiel, faute d'annexe tarifaire) et les enfants a rattacher (les
 * codes sollicites). Une correction de la mecanique du reseau est a reporter
 * ici.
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
public class DemandeUssdService {

    private final Logger log = LoggerFactory.getLogger(DemandeUssdService.class);

    private final DemandeUssdRepository demandeUssdRepository;
    private final DemandeUssdQueryService demandeUssdQueryService;
    private final DemandeUssdMapper demandeUssdMapper;
    private final DemandeUssdInputMapper demandeUssdInputMapper;
    private final DemandeUssdOutputMapper demandeUssdOutputMapper;
    private final CommentaireRepository commentaireRepository;
    private final KernelInterface kernelInterface;
    private final WorkflowService workflowService;
    private final CurrentUser currentUser;
    private final ReferentielInterface referentielInterface;
    private final CodeUssdRepository codeUssdRepository;
    private final CodeUssdAttributionRepository codeUssdAttributionRepository;
    private final RegistreNumerotationService registreNumerotationService;

    public DemandeUssdService(DemandeUssdRepository demandeUssdRepository,
                                      DemandeUssdQueryService demandeUssdQueryService,
                                      DemandeUssdMapper demandeUssdMapper,
                                      DemandeUssdInputMapper demandeUssdInputMapper,
                                      DemandeUssdOutputMapper demandeUssdOutputMapper,
                                      CommentaireRepository commentaireRepository,
                                      KernelInterface kernelInterface,
                                      WorkflowService workflowService,
                                      CurrentUser currentUser,
                                      ReferentielInterface referentielInterface,
                                      CodeUssdRepository codeUssdRepository,
                                      CodeUssdAttributionRepository codeUssdAttributionRepository,
                                      RegistreNumerotationService registreNumerotationService) {
        this.demandeUssdRepository = demandeUssdRepository;
        this.demandeUssdQueryService = demandeUssdQueryService;
        this.demandeUssdMapper = demandeUssdMapper;
        this.demandeUssdInputMapper = demandeUssdInputMapper;
        this.demandeUssdOutputMapper = demandeUssdOutputMapper;
        this.commentaireRepository = commentaireRepository;
        this.kernelInterface = kernelInterface;
        this.workflowService = workflowService;
        this.currentUser = currentUser;
        this.referentielInterface = referentielInterface;
        this.codeUssdRepository = codeUssdRepository;
        this.codeUssdAttributionRepository = codeUssdAttributionRepository;
        this.registreNumerotationService = registreNumerotationService;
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
    public DemandeUssdDTO save(DemandeUssdDTO dto) {
        codesDuServeur(dto.getId(), dto);
        if (dto.getId() != null) {
            Optional<DemandeUssd> existant = demandeUssdRepository.findById(dto.getId());
            if (existant.isPresent()) {
                DemandeUssd gere = existant.get();
                demandeUssdMapper.partialUpdate(gere, dto);
                rattacherEnfants(gere);
                return demandeUssdMapper.toDto(demandeUssdRepository.save(gere));
            }
        }
        DemandeUssd entity = demandeUssdMapper.toEntity(dto);
        rattacherEnfants(entity);
        return demandeUssdMapper.toDto(demandeUssdRepository.save(entity));
    }

    public DemandeUssdDTO update(Long id, DemandeUssdDTO dto) {
        codesDuServeur(id, dto);
        DemandeUssd entity = demandeUssdRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(UssdErrors.OBJECT_NOT_FOUND,
                        UssdErrors.CLASS, UssdErrors.OBJECT_NOT_FOUND));
        demandeUssdMapper.partialUpdate(entity, dto);
        rattacherEnfants(entity);
        return demandeUssdMapper.toDto(demandeUssdRepository.save(entity));
    }

    /**
     * Pose l'etape courante et note qui traite le dossier.
     *
     * Transpose d'AsiService.updateStep, comme DemandeReseauService.updateStep.
     * Le circuit n'est PAS sollicite : c'est un marquage, pas une transition.
     * `sid` peut etre nul -- on retombe alors sur le SID de l'employe courant.
     */
    public DemandeUssdDTO updateStep(Long id, Long step, String username, String sid) {
        DemandeUssd entity = demandeUssdRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(UssdErrors.OBJECT_NOT_FOUND,
                        UssdErrors.CLASS, UssdErrors.OBJECT_NOT_FOUND));
        entity.setStep(step);
        entity.setAssignee(username);
        entity.setTraitedBy(username);
        entity.setSidTraitedBy(sid != null ? sid : currentUser.getEmployeSid());
        return demandeUssdMapper.toDto(demandeUssdRepository.save(entity));
    }

    public Page<DemandeUssdDTO> findAll(DemandeUssdCriteria criteria, Pageable pageable, Integer size) {
        return demandeUssdQueryService.findByCriteria(criteria, pageable, size);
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
    public Optional<DemandeUssdDTO> findOne(Long id) {
        AclClass aclClass = aclClassOuNull();
        return demandeUssdRepository.findById(id).map(entity -> {
            DemandeUssdDTO dto = demandeUssdMapper.toDto(entity);
            String permission = permissionSur(aclClass, entity.getId());
            // La regle de byId (09/11/2026) : sans aucun droit au kernel sur un dossier qui a son
            // identite ACL, il ne se lit pas -- un compte connecte ne lit pas les dossiers des autres.
            if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
                throw new BadRequestAlertException(UssdErrors.OBJECT_NOT_AUTHORIZED,
                        UssdErrors.CLASS, UssdErrors.OBJECT_NOT_AUTHORIZED);
            }
            dto.setUserPermission(permission);

            // L'IDENTITE ACL, et pas seulement la permission -- correctif du
            // reseau du 24/09/2026. C'est cette lecture que le formulaire
            // appelle (GET /demande-ussds/{id}) : sans classId, le front ne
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
     * La classe ACL du dossier USSD, ou null si le kernel se tait.
     *
     * Resolue UNE fois par lecture : `findOne` en a besoin deux fois -- pour
     * interroger checkSecurity et pour poser l'identite sur le DTO -- et deux
     * appels rendraient la meme reponse au prix d'un aller-retour de plus.
     */
    private AclClass aclClassOuNull() {
        try {
            return kernelInterface.getaclClassByClassName(DemandeUssd.class.getName());
        } catch (Exception e) {
            log.warn("classe ACL du dossier USSD indisponible : {}", e.toString());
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
    public DemandeUssdOutputDTO byId(Long id) {
        DemandeUssd entity = demandeUssdRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(UssdErrors.OBJECT_NOT_FOUND,
                        UssdErrors.CLASS, UssdErrors.OBJECT_NOT_FOUND));

        AclClass aclClass = kernelInterface.getaclClassByClassName(DemandeUssd.class.getName());
        if (aclClass == null) {
            throw new BadRequestAlertException(UssdErrors.ACL_CLASS_NOT_FOUND,
                    UssdErrors.CLASS, UssdErrors.ACL_CLASS_NOT_FOUND);
        }

        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), id, currentUser.getSid());

        if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
            throw new BadRequestAlertException(UssdErrors.OBJECT_NOT_AUTHORIZED,
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_AUTHORIZED);
        }

        DemandeUssdOutputDTO output = demandeUssdOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());
        output.setUserPermission(permission);
        return output;
    }

    /**
     * Supprime le dossier et ses enfants structurels (operateur, representant,
     * codes sollicites) par cascade.
     *
     * Refuse si le dossier est engage : un circuit demarre laisse une instance
     * Flowable et des entrees ACL derriere lui, et une attribution delivree est
     * un document qui ne doit pas disparaitre en silence.
     */
    public void delete(Long id, AclClass aclClass) {
        DemandeUssd entity = demandeUssdRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(UssdErrors.OBJECT_NOT_FOUND,
                        UssdErrors.CLASS, UssdErrors.OBJECT_NOT_FOUND));
        // Un brouillon ne s'efface que par son auteur (09/11/2026) : le kernel en decide.
        if (entity.getAclObjectIdentity() != null) {
            exigerLaMain(entity, aclClass);
        }

        if (entity.getWfProcessID() != null) {
            throw new BadRequestAlertException(UssdErrors.OBJECT_ENGAGED,
                    UssdErrors.CLASS, UssdErrors.OBJECT_ENGAGED);
        }
        // Une attribution delivree est un document officiel : le dossier qui la
        // porte ne s'efface pas, meme si son circuit est termine.
        if (entity.getAttestations() != null && !entity.getAttestations().isEmpty()) {
            throw new BadRequestAlertException(UssdErrors.OBJECT_ENGAGED,
                    UssdErrors.CLASS, UssdErrors.OBJECT_ENGAGED);
        }
        // Pas de garde par code : les codes sollicites ne portent pas de circuit
        // propre. Ils sont attribues d'un bloc, et c'est le circuit du dossier --
        // teste juste au-dessus -- qui protege la suppression.
        demandeUssdRepository.delete(entity);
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
     * Seule methode de validation propre au formulaire USSD.
     */
    public void exigerPourSoumission(DemandeUssdInputDTO input) {
        List<String> manques = new ArrayList<>();

        // ----- l'operateur, rubrique 1
        //
        // Le titulaire peut etre une societe ou un particulier. La raison sociale
        // va dans `company`, le nom d'une personne physique dans `clientName` :
        // n'exiger que le premier interdisait a un particulier de deposer.
        if (input.getClient() == null
                || (estVide(input.getClient().getCompany())
                    && estVide(input.getClient().getClientName()))) {
            manques.add("l'identite de l'operateur");
        }

        // ----- le representant, rubrique 2
        //
        // Il vit sur `applicant`, la table partagee : UNE SEULE personne par
        // dossier, en paire avec le `client` qui porte la structure. Le nom et
        // les prenoms s'y fondent dans `applicantName`, comme chez ASI.
        ApplicantDTO r = input.getApplicant();
        if (r == null) {
            manques.add("le representant de l'operateur");
        } else {
            if (estVide(r.getApplicantName())) { manques.add("le representant : l'identite"); }
            if (estVide(r.getQualification())) { manques.add("le representant : la fonction"); }
            if (estVide(r.getEmail()))         { manques.add("le representant : l'adresse electronique"); }
            if (estVide(r.getAddress()))       { manques.add("le representant : l'adresse permanente"); }
        }

        // ----- la nature de la demande, rubrique 3
        if (input.getNatureDemande() == null) {
            manques.add("la nature de la demande");
        } else if ((input.getNatureDemande() == NatureDemande.RENOUVELLEMENT
                    || input.getNatureDemande() == NatureDemande.MODIFICATION)
                && estVide(input.getReferenceAutorisationAnterieure())) {
            // Une modification ou un renouvellement porte sur une autorisation
            // existante : sans sa reference, l'instruction ne peut pas la retrouver.
            // Meme regle que l'ecran de saisie.
            manques.add("la reference de l'autorisation anterieure");
        }

        // ----- la nature de l'activite, rubrique 3
        if (input.getNatureActivite() == null) {
            manques.add("la nature de l'activite");
        } else if (input.getNatureActivite() == NatureActivite.AUTRE
                && estVide(input.getNatureActivitePrecision())) {
            manques.add("preciser l'autre reseau ou service");
        }

        // ----- les codes sollicites, rubrique 5
        //
        // Au moins un : une demande d'attribution qui ne nomme aucun code ne
        // porte sur rien. Le NOMBRE sollicite, lui, n'est pas exige : il se
        // deduit de la liste, et le reclamer en plus ferait saisir deux fois
        // la meme information -- avec le risque qu'elles divergent.
        if (input.getCodes() == null || input.getCodes().isEmpty()) {
            manques.add("au moins un code USSD sollicite (rubrique 5)");
        } else {
            Set<String> vus = new HashSet<>();
            for (int i = 0; i < input.getCodes().size(); i++) {
                CodeUssdDTO c = input.getCodes().get(i);
                if (c == null || estVide(c.getCode())) {
                    manques.add("le code n" + (i + 1) + " : la valeur");
                } else if (!estCodeUssd(c.getCode())) {
                    manques.add("le code n" + (i + 1) + " : " + c.getCode()
                            + " n'est pas un code USSD (forme attendue : *123# ou *123*4#)");
                } else if (!vus.add(c.getCode())) {
                    manques.add("le code " + c.getCode() + " est sollicite deux fois");
                }
            }
        }

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre soumis, il manque : " + String.join(", ", manques),
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les donnees metier, sur le dossier tel qu'il va etre enregistre. Decision du 02/11/2026 :
     * le depot ne porte que la declaration ; le service les saisit a l'Etude technique, et
     * elles sont exigees quand il transmet (un retour reste libre).
     */
    private void exigerDonneesMetier(DemandeUssd entity) {
        List<String> manques = new ArrayList<>();

        // ----- le bilan de l'existant, rubrique 4
        //
        // Facultatif (un premier demandeur n'a rien a declarer), mais coherent
        // s'il est rempli : on ne peut pas utiliser plus de codes qu'on n'en a
        // recus, ni declarer un taux hors de 0 a 100.
        Integer attribues = entity.getCodesAttribues();
        Integer enUtilisation = entity.getCodesEnUtilisation();
        if (attribues != null && attribues < 0) {
            manques.add("le nombre de codes deja attribues ne peut pas etre negatif");
        }
        if (enUtilisation != null && enUtilisation < 0) {
            manques.add("le nombre de codes en cours d'utilisation ne peut pas etre negatif");
        }
        if (attribues != null && enUtilisation != null && enUtilisation > attribues) {
            manques.add("les codes en cours d'utilisation (" + enUtilisation
                    + ") ne peuvent pas depasser les codes deja attribues (" + attribues + ")");
        }
        if (entity.getTauxUtilisation() != null
                && (entity.getTauxUtilisation().signum() < 0
                    || entity.getTauxUtilisation().compareTo(BigDecimal.valueOf(100)) > 0)) {
            manques.add("le taux d'utilisation doit etre compris entre 0 et 100 %");
        }
        // Les codes detenus, un par un : les compteurs ci-dessus s'en deduisent
        // (codesDetenusDuServeur). Chacun a la forme d'un code USSD et n'est declare
        // qu'une fois. Le controleur appelle cette methode AVANT que le service ne
        // nettoie la liste : une ligne vide est donc ignoree ici, comme elle le sera.
        if (entity.getCodesDejaAttribues() != null) {
            Set<String> detenus = new HashSet<>();
            int rang = 0;
            for (CodeUssdDejaAttribue d : entity.getCodesDejaAttribues()) {
                String code = d == null ? null : normaliserCode(d.getCode());
                if (code == null) {
                    continue;
                }
                rang++;
                if (!estCodeUssd(code)) {
                    manques.add("le code deja attribue n" + rang + " : " + code
                            + " n'est pas un code USSD (forme attendue : *123# ou *123*4#)");
                } else if (!detenus.add(code)) {
                    manques.add("le code deja attribue " + code + " est declare deux fois");
                }
            }
        }

        // ----- la description des services, rubrique 6
        //
        // Exigee : c'est sur elle que l'instruction juge l'usage annonce des
        // codes, et un dossier qui ne la porte pas ne dit pas a quoi ils
        // serviront.
        if (estVide(entity.getDescriptionServices())) {
            manques.add("la description des services offerts sur les codes");
        }

        // Le TARIF AUX USAGERS (rubrique 7) n'est PAS exige : un service
        // gratuit est parfaitement legitime, et une zone laissee vide se lit
        // alors correctement.

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre transmis, il manque : " + String.join(", ", manques),
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_VALID);
        }
    }

    /** Vrai pour une chaine nulle, vide ou faite d'espaces. */
    private static boolean estVide(String v) {
        return v == null || v.trim().isEmpty();
    }

    private void exigerPiecesObligatoires(DemandeUssdInputDTO input, AclClass aclClass) {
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
                    UssdErrors.CLASS, UssdErrors.PIECES_MANQUANTES);
        }
    }

    /** Montant des frais de dossier USSD dans le referentiel : type et cle du parametre. */
    private static final String TYPE_FRAIS_DOSSIER = "FRAIS_DOSSIER_DRRRS";
    private static final String CLE_FRAIS_USSD = "USSD";
    private static final String DEVISE_PAR_DEFAUT = "XAF";

    /**
     * Arrete le montant des frais de dossier, au DEPOT et une seule fois.
     *
     * Le formulaire USSD n'a pas d'annexe tarifaire : le montant est celui que
     * tient le referentiel (parametre de type FRAIS_DOSSIER_DRRRS, cle USSD, en
     * XAF). Il est arrete ICI, et nulle part ailleurs : le laisser au navigateur
     * reviendrait a laisser le demandeur fixer le prix de sa propre demande.
     *
     * Le montant n'est pose que s'il est absent : un dossier deja depose garde
     * le sien, faute de quoi une revision du referentiel reecrirait le prix de
     * dossiers deja instruits, voire deja payes.
     *
     * Un parametre absent ou illisible, ou un referentiel muet, ne bloque PAS le
     * depot : le dossier part sans montant et c'est journalise (log.warn).
     *
     * Le TARIF AUX USAGERS (rubrique 7) n'entre pas dans ce calcul : c'est ce
     * que l'operateur facture a ses clients, pas une redevance due a l'ARCEP.
     */
    void arreterFraisDossier(DemandeUssdInputDTO input) {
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
            ParametresPage page = referentielInterface.getParametres(TYPE_FRAIS_DOSSIER, CLE_FRAIS_USSD);
            lignes = (page == null || page.getContent() == null) ? List.of() : page.getContent();
        } catch (Exception e) {
            log.warn("Frais de dossier USSD : referentiel injoignable (parametre {} / {}) : {}. "
                    + "Le dossier est depose sans montant.", TYPE_FRAIS_DOSSIER, CLE_FRAIS_USSD, e.getMessage());
            return null;
        }

        String valeur = lignes.stream()
                .filter(p -> CLE_FRAIS_USSD.equals(p.getCle()))
                .map(ParametreDTO::getValeur)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .orElse(null);
        if (valeur == null) {
            log.warn("Frais de dossier USSD absents du referentiel (parametre {} / {}). "
                    + "Le dossier est depose sans montant.", TYPE_FRAIS_DOSSIER, CLE_FRAIS_USSD);
            return null;
        }

        BigDecimal montant = montantOuNull(valeur);
        if (montant == null) {
            log.warn("Frais de dossier USSD illisibles dans le referentiel (parametre {} / {}) : « {} ». "
                    + "Le dossier est depose sans montant.", TYPE_FRAIS_DOSSIER, CLE_FRAIS_USSD, valeur);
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

    // ------------------------------------------------------------ codes USSD

    /**
     * La forme d'un code USSD : une etoile (ou un diese), des groupes de chiffres
     * separes par des etoiles, un diese final -- *123#, *123*4#, #123#.
     */
    private static final Pattern SYNTAXE_USSD = Pattern.compile("^[*#][0-9]+(\\*[0-9]+)*#$");

    static boolean estCodeUssd(String code) {
        return code != null && SYNTAXE_USSD.matcher(code).matches();
    }

    /** Le code sans ses espaces (« * 123 # » devient « *123# ») ; null s'il ne reste rien. */
    static String normaliserCode(String code) {
        if (code == null) {
            return null;
        }
        String net = code.replaceAll("\\s+", "");
        return net.isEmpty() ? null : net;
    }

    /**
     * Ce que le serveur arrete lui-meme sur les codes, avant toute ecriture.
     *
     *   - les codes sont normalises (espaces retires), pour que « *123 # » et
     *     « *123# » ne passent pas pour deux codes ;
     *   - le NOMBRE de codes sollicites est celui de la liste : le formulaire le
     *     reclame, mais le saisir a part le laissait diverger de la liste ;
     *   - le CODE ATTRIBUE n'est ecrit qu'a l'Etude technique. A toute autre etape
     *     -- depot compris -- il est remis a la valeur enregistree : sans cela, un
     *     deposant pouvait s'attribuer lui-meme un code, que la decision aurait
     *     imprime tel quel.
     */
    private void codesDuServeur(DemandeUssdInputDTO input) {
        Integer nombre = codesDuServeur(input.getId(), input.getCodes());
        if (nombre != null) {
            input.setNombreCodesSollicites(nombre);
        }
        String formats = formatsDesCodes(input.getCodes());
        if (formats != null) {
            input.setFormatCodes(formats);
        }
        Bilan bilan = codesDetenusDuServeur(input.getId(), input.getCodesDejaAttribues());
        if (bilan != null) {
            input.setCodesAttribues(bilan.attribues());
            input.setCodesEnUtilisation(bilan.enUtilisation());
            input.setTauxUtilisation(bilan.taux());
        }
        input.setAttributions(attributionsDuServeur(input.getId(), input.getAttributions()));
    }

    /** Meme regle pour les ecritures CRUD (save, update). */
    private void codesDuServeur(Long id, DemandeUssdDTO dto) {
        Integer nombre = codesDuServeur(id, dto.getCodes());
        if (nombre != null) {
            dto.setNombreCodesSollicites(nombre);
        }
        String formats = formatsDesCodes(dto.getCodes());
        if (formats != null) {
            dto.setFormatCodes(formats);
        }
        Bilan bilan = codesDetenusDuServeur(id, dto.getCodesDejaAttribues());
        if (bilan != null) {
            dto.setCodesAttribues(bilan.attribues());
            dto.setCodesEnUtilisation(bilan.enUtilisation());
            dto.setTauxUtilisation(bilan.taux());
        }
        dto.setAttributions(attributionsDuServeur(id, dto.getAttributions()));
    }

    /** Les compteurs de la rubrique 4, deduits de la liste des codes deja detenus. */
    record Bilan(Integer attribues, Integer enUtilisation, BigDecimal taux) { }

    /**
     * Rubrique 4 : les codes que l'operateur detient deja, nettoyes (lignes vides retirees,
     * codes sans espaces, usage oui/non), et les compteurs qui s'en deduisent : nombre de
     * codes deja attribues, en cours d'utilisation, taux d'utilisation. Ils ne sont plus
     * saisis a part.
     *
     * Null -- les compteurs enregistres restent -- si la requete ne porte pas la liste, ou
     * si elle est vide sur un dossier anterieur dont les compteurs ont ete saisis sans
     * liste : le formulaire les rappelle, les remettre a zero les effacerait.
     */
    private Bilan codesDetenusDuServeur(Long id, List<CodeUssdDejaAttribueDTO> detenus) {
        if (detenus == null) {
            return null;
        }
        detenus.removeIf(d -> d == null || normaliserCode(d.getCode()) == null);
        if (detenus.isEmpty()) {
            DemandeUssd enregistre = id == null ? null : demandeUssdRepository.findById(id).orElse(null);
            if (enregistre != null && enregistre.getCodesAttribues() != null
                    && (enregistre.getCodesDejaAttribues() == null || enregistre.getCodesDejaAttribues().isEmpty())) {
                return null;
            }
        }
        return bilanDe(detenus);
    }

    /** Les compteurs d'une liste de codes detenus sans ligne vide. Sans code, le taux est nul. */
    static Bilan bilanDe(List<CodeUssdDejaAttribueDTO> detenus) {
        int enUtilisation = 0;
        for (CodeUssdDejaAttribueDTO d : detenus) {
            d.setCode(normaliserCode(d.getCode()));
            d.setEnUtilisation(Boolean.TRUE.equals(d.getEnUtilisation()));
            if (d.getEnUtilisation()) {
                enUtilisation++;
            }
        }
        int attribues = detenus.size();
        // Zero et non null : un null serait ignore a la mise a jour, et le taux d'une liste
        // videe resterait celui d'avant.
        BigDecimal taux = attribues == 0 ? BigDecimal.ZERO
                : BigDecimal.valueOf(enUtilisation * 100L).divide(BigDecimal.valueOf(attribues), 2, RoundingMode.HALF_UP);
        return new Bilan(attribues, enUtilisation, taux);
    }

    /**
     * Les codes a attribuer ne s'ecrivent qu'a l'Etude technique (decision du 21/10/2026 :
     * le technicien les arrete, le circuit les valide, personne d'autre ne les modifie).
     * Ailleurs -- depot compris --, la liste recue est ignoree : null, le partialUpdate
     * garde la liste enregistree. A l'Etude, les lignes vides tombent, les codes sont
     * ecrits sans espaces et numerotes dans l'ordre du tableau.
     */
    private List<CodeUssdAttributionDTO> attributionsDuServeur(Long id, List<CodeUssdAttributionDTO> attributions) {
        if (attributions == null) {
            return null;
        }
        DemandeUssd enregistre = id == null ? null : demandeUssdRepository.findById(id).orElse(null);
        if (enregistre == null || !aLEtudeTechnique(enregistre)) {
            return null;
        }
        List<CodeUssdAttributionDTO> nettes = new ArrayList<>();
        for (CodeUssdAttributionDTO a : attributions) {
            if (a == null || normaliserCode(a.getCode()) == null) {
                continue;
            }
            a.setCode(normaliserCode(a.getCode()));
            a.setFormat(a.getFormat() == null || a.getFormat().isBlank() ? null : a.getFormat().trim());
            a.setRang(nettes.size() + 1);
            nettes.add(a);
        }
        return nettes;
    }

    /**
     * Les codes a attribuer saisis a l'Etude : chacun a la forme d'un code USSD, et aucun
     * n'apparait deux fois. Un code deja attribue ailleurs n'est pas refuse ici -- voir
     * codesAttribuesAilleurs, qui le signale a l'ecran.
     */
    private void exigerAttributions(List<CodeUssdAttributionDTO> attributions) {
        if (attributions == null) {
            return;
        }
        List<String> erreurs = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        for (int i = 0; i < attributions.size(); i++) {
            String code = attributions.get(i).getCode();
            if (!estCodeUssd(code)) {
                erreurs.add("le code a attribuer n" + (i + 1) + " : " + code
                        + " n'est pas un code USSD (forme attendue : *123# ou *123*4#)");
            } else if (!vus.add(code)) {
                erreurs.add("le code " + code + " est attribue deux fois");
            }
        }
        if (!erreurs.isEmpty()) {
            throw new BadRequestAlertException(
                    "Les codes a attribuer ne peuvent pas etre enregistres : " + String.join(", ", erreurs),
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les formats donnes code par code, reunis dans `formatCodes` : la decharge et le
     * rapport technique impriment ce champ du dossier. Null s'il n'y en a aucun -- un
     * dossier ancien garde alors le format saisi d'un bloc.
     */
    static String formatsDesCodes(List<CodeUssdDTO> codes) {
        if (codes == null) {
            return null;
        }
        String formats = codes.stream()
                .filter(java.util.Objects::nonNull)
                .map(CodeUssdDTO::getFormat)
                .filter(f -> f != null && !f.isBlank())
                .distinct()
                .collect(Collectors.joining(", "));
        return formats.isEmpty() ? null : formats;
    }

    /** Rend le nombre de codes sollicites, ou null si la requete ne porte pas la liste. */
    private Integer codesDuServeur(Long id, List<CodeUssdDTO> codes) {
        if (codes == null) {
            return null;
        }
        DemandeUssd enregistre = id == null ? null : demandeUssdRepository.findById(id).orElse(null);
        boolean etude = enregistre != null && aLEtudeTechnique(enregistre);

        Map<Long, String> attribuesEnregistres = new HashMap<>();
        if (enregistre != null && enregistre.getCodes() != null) {
            enregistre.getCodes().forEach(c -> {
                if (c.getId() != null) {
                    attribuesEnregistres.put(c.getId(), c.getCodeAttribue());
                }
            });
        }

        int nombre = 0;
        for (CodeUssdDTO c : codes) {
            if (c == null) {
                continue;
            }
            c.setCode(normaliserCode(c.getCode()));
            c.setFormat(c.getFormat() == null || c.getFormat().trim().isEmpty() ? null : c.getFormat().trim());
            if (c.getCode() != null) {
                nombre++;
            }
            c.setCodeAttribue(etude
                    ? normaliserCode(c.getCodeAttribue())
                    : (c.getId() == null ? null : attribuesEnregistres.get(c.getId())));
        }
        return nombre;
    }

    /**
     * Les codes attribues a l'Etude technique : chacun a la forme d'un code USSD,
     * et aucun n'est attribue deux fois sur le meme dossier.
     *
     * Un code laisse vide n'est pas une erreur : c'est un code sollicite que
     * l'ARCEP n'attribue pas. Un code deja attribue sur un AUTRE dossier n'est pas
     * refuse ici -- ce dossier a pu etre rejete apres son etude -- mais signale a
     * l'ecran par codesAttribuesAilleurs.
     */
    private void exigerCodesAttribues(List<CodeUssdDTO> codes) {
        if (codes == null) {
            return;
        }
        List<String> erreurs = new ArrayList<>();
        Set<String> vus = new HashSet<>();
        for (int i = 0; i < codes.size(); i++) {
            CodeUssdDTO c = codes.get(i);
            String attribue = c == null ? null : c.getCodeAttribue();
            if (attribue == null) {
                continue;
            }
            if (!estCodeUssd(attribue)) {
                erreurs.add("le code attribue n" + (i + 1) + " : " + attribue
                        + " n'est pas un code USSD (forme attendue : *123# ou *123*4#)");
            } else if (!vus.add(attribue)) {
                erreurs.add("le code " + attribue + " est attribue deux fois");
            }
        }
        if (!erreurs.isEmpty()) {
            throw new BadRequestAlertException(
                    "Les codes attribues ne peuvent pas etre enregistres : " + String.join(", ", erreurs),
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les codes deja attribues hors du dossier `id` : a l'Etude, le technicien voit
     * qu'un code sollicite ou a attribuer est deja pris.
     *
     * Le registre d'abord (RegistreNumerotationService.attribueesAilleurs), puis ce que
     * portent les autres dossiers USSD : leurs codes a attribuer, et l'ancien code
     * attribue ligne a ligne des dossiers anterieurs.
     *
     * Le registre ne se consulte qu'a l'Etude (decision du 09/11/2026) : seul qui y a la main
     * recoit cette liste (exigerLEtude).
     */
    public List<RessourceAttribueeDTO> codesAttribuesAilleurs(Long id, AclClass aclClass) {
        exigerLEtude(id, aclClass);
        return registreNumerotationService.attribueesAilleurs(List.of(TypeRessourceNumerotation.CODE_USSD),
                TypeRessourceNumerotation.CODE_USSD,
                dossierConsulte(id), ressourcesSurAutresDossiers(id));
    }

    /** Ce que portent les autres dossiers, pour le registre : voir RegistreNumerotationService. */
    private List<RegistreNumerotationService.RessourceSurDossier> ressourcesSurAutresDossiers(Long id) {
        Long exclu = id == null ? -1L : id;
        List<RegistreNumerotationService.RessourceSurDossier> surDossiers = new ArrayList<>();
        for (CodeUssdAttribution a : codeUssdAttributionRepository.findHors(exclu)) {
            surDossiers.add(codeSurDossier(a.getCode(), a.getDemandeUssd()));
        }
        for (CodeUssd c : codeUssdRepository.findAttribuesHors(exclu)) {
            surDossiers.add(codeSurDossier(c.getCodeAttribue(), c.getDemandeUssd()));
        }
        return surDossiers;
    }

    /** La nature et le titulaire du dossier consulte disent s'il peut reconduire une ressource. */
    private RegistreNumerotationService.DossierConsulte dossierConsulte(Long id) {
        return (id == null ? java.util.Optional.<DemandeUssd>empty() : demandeUssdRepository.findById(id))
                .map(d -> new RegistreNumerotationService.DossierConsulte(id, d.getNatureDemande(), d.getClient()))
                .orElse(new RegistreNumerotationService.DossierConsulte(id, null, null));
    }

    private static RegistreNumerotationService.RessourceSurDossier codeSurDossier(String code, DemandeUssd dossier) {
        return new RegistreNumerotationService.RessourceSurDossier(TypeRessourceNumerotation.CODE_USSD,
                normaliserCode(code), dossier.getId(), dossier.getReference(), dossier.getActivityName(),
                dossier.getEndProcess(), RegistreNumerotationService.operateurDe(dossier.getClient()), dossier.getWfProcessID());
    }

    /**
     * Les codes qu'un dossier clos attribue, pour le registre : le tableau des codes a
     * attribuer. Un dossier anterieur, qui n'a que le code attribue ligne a ligne sur ses
     * codes sollicites, donne ceux-la -- au format de la ligne, ou au format commun
     * (formatCodes) d'un dossier ancien dont aucune ligne n'a de format.
     */
    private static List<RegistreNumerotationService.RessourceAInscrire> codesAInscrire(DemandeUssd demande) {
        List<RegistreNumerotationService.RessourceAInscrire> liste = new ArrayList<>();
        if (demande.getAttributions() != null && !demande.getAttributions().isEmpty()) {
            for (CodeUssdAttribution a : demande.getAttributions()) {
                liste.add(new RegistreNumerotationService.RessourceAInscrire(normaliserCode(a.getCode()), a.getFormat()));
            }
        } else if (demande.getCodes() != null) {
            boolean formatParLigne = demande.getCodes().stream().anyMatch(c -> !estVide(c.getFormat()));
            for (CodeUssd c : demande.getCodes()) {
                liste.add(new RegistreNumerotationService.RessourceAInscrire(normaliserCode(c.getCodeAttribue()),
                        formatParLigne ? c.getFormat() : demande.getFormatCodes()));
            }
        }
        return liste;
    }

    /**
     * Premier depot : cree le dossier et demarre le circuit processUssd.
     */
    public DemandeUssdOutputDTO initAndSubmit(DemandeUssdInputDTO input, AclClass aclClass) throws Exception {
        codesDuServeur(input);
        exigerPourSoumission(input);
        if (aclClass == null) {
            throw new BadRequestAlertException(UssdErrors.ACL_CLASS_NOT_FOUND,
                    UssdErrors.CLASS, UssdErrors.ACL_CLASS_NOT_FOUND);
        }
        // Un dossier existant ne se soumet une premiere fois que s'il est encore un brouillon, et
        // par son auteur (09/11/2026) : ni le brouillon d'un autre, ni un circuit relance.
        if (input.getId() != null) {
            demandeUssdRepository.findById(input.getId()).ifPresent(d -> {
                if (d.getWfProcessID() != null) {
                    throw new BadRequestAlertException(UssdErrors.OBJECT_ENGAGED,
                            UssdErrors.CLASS, UssdErrors.OBJECT_ENGAGED);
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

        DemandeUssd entity = toEntityOrLoad(input);
        entity = demandeUssdRepository.save(entity);

        DemandeUssdOutputDTO output = demandeUssdOutputMapper.toDto(entity);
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

        return demandeUssdOutputMapper.toDto(entity);
    }

    /**
     * Transitions suivantes : le dossier existe et son instance de process tourne.
     */
    public DemandeUssdOutputDTO submit(DemandeUssdInputDTO input, AclClass aclClass) throws Exception {
        codesDuServeur(input);
        if (aclClass == null) {
            throw new BadRequestAlertException(UssdErrors.ACL_CLASS_NOT_FOUND,
                    UssdErrors.CLASS, UssdErrors.ACL_CLASS_NOT_FOUND);
        }
        if (input.getId() == null) {
            throw new BadRequestAlertException(UssdErrors.OBJECT_NOT_VALID,
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_VALID);
        }

        DemandeUssd entity = demandeUssdRepository.findById(input.getId())
                .orElseThrow(() -> new BadRequestAlertException(UssdErrors.OBJECT_NOT_FOUND,
                        UssdErrors.CLASS, UssdErrors.OBJECT_NOT_FOUND));

        // Le dossier complet n'est exige qu'a la saisie -- premiere tache, ou
        // retour de la Numerotation. Aux etapes suivantes (Numerotation, Chef
        // Centre, Technique...) l'agent decide sur un dossier deja complet et
        // n'en renvoie pas forcement tout le graphe : comme isValidHomologation,
        // on ne rejoue pas la validation de depot.
        if (enSaisie(entity)) {
            exigerPourSoumission(input);
            exigerPiecesObligatoires(input, aclClass);
        }
        // A l'Etude technique, les codes attribues partent avec la decision : on
        // les controle ici, puisqu'ils seront imprimes sur la decision.
        if (aLEtudeTechnique(entity)) {
            exigerCodesAttribues(input.getCodes());
            exigerAttributions(input.getAttributions());
        }
        // Tant que le dossier peut revenir a l'Etude, il n'avance qu'avec une ressource encore
        // libre : au registre, et sur les dossiers qui ne peuvent plus y revenir.
        if (RegistreNumerotationService.engageLesRessources(input.getDecision())) {
            List<String> attribues = new ArrayList<>();
            if (input.getAttributions() != null) {
                input.getAttributions().forEach(a -> attribues.add(a.getCode()));
            } else if (entity.getAttributions() != null) {
                entity.getAttributions().forEach(a -> attribues.add(a.getCode()));
            }
            if (input.getCodes() != null) {
                input.getCodes().forEach(c -> attribues.add(c == null ? null : c.getCodeAttribue()));
            } else if (entity.getCodes() != null) {
                entity.getCodes().forEach(c -> attribues.add(c.getCodeAttribue()));
            }
            registreNumerotationService.exigerRessourcesLibres(TypeRessourceNumerotation.CODE_USSD,
                    new RegistreNumerotationService.DossierConsulte(entity.getId(), entity.getNatureDemande(), entity.getClient()),
                    attribues, ressourcesSurAutresDossiers(entity.getId()));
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

        demandeUssdInputMapper.partialUpdate(entity, input);
        if (aLaTache(entity, TACHE_ETUDE_FACTURATION) && !FLUX_RETOUR_ETUDE.equals(input.getDecision())) {
            exigerDonneesMetier(entity);
        }
        if (aLaTache(entity, TACHE_PREUVE_PAIEMENT)) {
            exigerPreuvePaiement(entity);
        }
        entity = demandeUssdRepository.save(entity);

        DemandeUssdOutputDTO output = demandeUssdOutputMapper.toDto(entity);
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

        // Le dossier clos -- derniere signature, seule issue du circuit --, ses codes
        // entrent au registre des codes attribues.
        if (Boolean.TRUE.equals(entity.getEndProcess())) {
            registreNumerotationService.inscrire(TypeRessourceNumerotation.CODE_USSD, entity.getId(),
                    entity.getReference(), entity.getClient(), entity.getDescriptionServices(), codesAInscrire(entity));
        }

        saveWorkflowCommentaire(input.getCommentaire(), entity, aclClass);

        return demandeUssdOutputMapper.toDto(entity);
    }

    /**
     * Enregistrement sans franchir d'etape : le circuit n'est pas sollicite.
     */
    public DemandeUssdOutputDTO saveAsDraft(DemandeUssdInputDTO input, AclClass aclClass) {
        codesDuServeur(input);
        if (aclClass == null) {
            throw new BadRequestAlertException(UssdErrors.ACL_CLASS_NOT_FOUND,
                    UssdErrors.CLASS, UssdErrors.ACL_CLASS_NOT_FOUND);
        }

        // Un dossier engage ne s'ecrit, meme sans franchir d'etape, que par qui a la main
        // sur la tache : le service a l'Etude, pour les donnees metier. Un brouillon, par son
        // auteur (09/11/2026) : le kernel ne donne WRITE qu'a lui.
        if (input.getId() != null) {
            demandeUssdRepository.findById(input.getId())
                    .filter(d -> d.getWfProcessID() != null || d.getAclObjectIdentity() != null)
                    .ifPresent(d -> exigerLaMain(d, aclClass));
        }

        DemandeUssd entity = toEntityOrLoad(input);
        entity = demandeUssdRepository.save(entity);

        DemandeUssdOutputDTO output = demandeUssdOutputMapper.toDto(entity);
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

        return demandeUssdOutputMapper.toDto(entity);
    }

    // ------------------------------------------------------------- internes

    /** Cle de la tache de saisie dans processUssd.bpmn20.xml (meme id que processReseau). */
    private static final String TACHE_SAISIE = "Task_saisie";

    /** Vrai si la tache active du dossier est la saisie (ou s'il n'a pas de tache active connue). */
    private boolean enSaisie(DemandeUssd entity) {
        if (entity.getWfProcessID() == null) {
            return true;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache == null || TACHE_SAISIE.equals(tache.getTaskDefinitionKey());
    }

    /** Cle de la tache « Étude Technique » dans processUssd.bpmn20.xml. */
    private static final String TACHE_ETUDE = "Task_etude";

    /** Vrai si la tache active du dossier est l'Etude technique, ou les codes s'attribuent. */
    private boolean aLEtudeTechnique(DemandeUssd entity) {
        if (entity.getWfProcessID() == null) {
            return false;
        }
        org.flowable.task.api.Task tache = workflowService.getActifTaskOfProcessInstance(entity.getWfProcessID());
        return tache != null && TACHE_ETUDE.equals(tache.getTaskDefinitionKey());
    }

    /** Cle de la tache « Insertion de la Preuve de Paiement » dans le circuit. */
    private static final String TACHE_PREUVE_PAIEMENT = "Task_preuve_paiement";

    /** Vrai si la tache active du dossier est celle-ci. */
    /** Refuse qui n'a pas la main sur le dossier : le kernel en decide, et lui seul. */
    private void exigerLaMain(DemandeUssd entity, AclClass aclClass) {
        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), entity.getId(), currentUser.getSid());
        if (!Permission.WRITE.name().equals(permission)
                && !Permission.INH_WRITE.name().equals(permission)) {
            throw new BadRequestAlertException(UssdErrors.OBJECT_NOT_AUTHORIZED,
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_AUTHORIZED);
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
            throw new BadRequestAlertException(UssdErrors.OBJECT_NOT_VALID, UssdErrors.CLASS, UssdErrors.OBJECT_NOT_VALID);
        }
        DemandeUssd entity = demandeUssdRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(UssdErrors.OBJECT_NOT_FOUND,
                        UssdErrors.CLASS, UssdErrors.OBJECT_NOT_FOUND));
        if (!aLaTache(entity, TACHE_ETUDE_FACTURATION)) {
            throw new BadRequestAlertException("Le registre de numerotation ne se consulte qu'a l'Etude technique",
                    UssdErrors.CLASS, UssdErrors.OBJECT_NOT_AUTHORIZED);
        }
        exigerLaMain(entity, aclClass);
    }

    /**
     * Le SID du demandeur d'un dossier depose en ligne : qui a demarre le circuit, ou, a la premiere
     * soumission, l'utilisateur courant. Null pour un dossier depose au guichet.
     */
    private String demandeurEnLigne(DemandeUssd entity) {
        if (!Boolean.TRUE.equals(entity.getWeb())) {
            return null;
        }
        return entity.getWfProcessID() != null
                ? workflowService.initiateurDe(entity.getWfProcessID())
                : currentUser.getEmployeSid();
    }

    private boolean aLaTache(DemandeUssd entity, String cle) {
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
    private void exigerPreuvePaiement(DemandeUssd entity) {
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
                    UssdErrors.CLASS, UssdErrors.PREUVE_PAIEMENT_MANQUANTE);
        }
    }

    /** Cle de la tache « Établir l'Ordre de Recette » dans processUssd.bpmn20.xml. */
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
    private boolean produitUnDocumentDeFacturation(DemandeUssd entity) {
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

    private DemandeUssd toEntityOrLoad(DemandeUssdInputDTO input) {
        if (input.getId() != null) {
            Optional<DemandeUssd> existant = demandeUssdRepository.findById(input.getId());
            if (existant.isPresent()) {
                DemandeUssd entity = existant.get();
                demandeUssdInputMapper.partialUpdate(entity, input);
                return entity;
            }
        }
        return demandeUssdInputMapper.toEntity(input);
    }

    /**
     * Reporte sur l'entite ce que le moteur a decide, puis rejoue la securite.
     */
    private DemandeUssd appliquerRetourMoteur(BpmJob bpmJob, AclClass aclClass) throws Exception {
        DemandeUssdOutputDTO output = (DemandeUssdOutputDTO) bpmJob.getDataObject();

        // On repart de l'instance GEREE, jamais d'une entite reconstruite : le DTO
        // porterait une collection neuve, et le merge ferait lever Hibernate sur
        // orphanRemoval. Il ne porte pas non plus l'aclObjectIdentity.
        DemandeUssd entity = output.getId() != null
                ? demandeUssdRepository.findById(output.getId()).orElse(null)
                : null;
        if (entity == null) {
            entity = demandeUssdOutputMapper.toEntity(output);
        } else {
            demandeUssdOutputMapper.partialUpdate(entity, output);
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
    private List<String> lecteursAvecLeDemandeur(DemandeUssd entity, BpmJob bpmJob) {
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
    private DemandeUssd persistAndApplySecurity(DemandeUssd entity,
                                                        List<String> authors, List<String> readers,
                                                        AclClass aclClass) {
        if (entity.getId() != null) {
            demandeUssdRepository.findById(entity.getId()).ifPresent(recent -> {
                if (entity.getAclObjectIdentity() == null) {
                    entity.setAclObjectIdentity(recent.getAclObjectIdentity());
                }
            });
        }

        rattacherEnfants(entity);

        DemandeUssd persiste = demandeUssdRepository.save(entity);

        try {
            if (authors != null && readers != null) {
                kernelInterface.applySecurity(aclClass.getClasse(), persiste.getId(), authors, readers,
                        new ArrayList<>(), null, null, persiste.getAclObjectIdentity() == null, false);
            }
            if (persiste.getAclObjectIdentity() == null) {
                persiste = setAclObjectIdentity(persiste, aclClass);
                persiste = demandeUssdRepository.save(persiste);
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
    private void rattacherEnfants(DemandeUssd entity) {
        if (entity.getClient() != null) {
            entity.getClient().setDemandeUssd(entity);
        }
        if (entity.getApplicant() != null) {
            entity.getApplicant().setDemandeUssd(entity);
        }
        if (entity.getCodes() != null) {
            entity.getCodes().forEach(c -> c.setDemandeUssd(entity));
        }
        if (entity.getCodesDejaAttribues() != null) {
            entity.getCodesDejaAttribues().forEach(c -> c.setDemandeUssd(entity));
        }
        if (entity.getAttributions() != null) {
            entity.getAttributions().forEach(a -> a.setDemandeUssd(entity));
        }
        if (entity.getRapportTechnique() != null) {
            entity.getRapportTechnique().setDemandeUssd(entity);
        }
        if (entity.getAttestations() != null) {
            entity.getAttestations().forEach(a -> a.setDemandeUssd(entity));
        }
    }

    public DemandeUssd setAclObjectIdentity(DemandeUssd entity, AclClass aclClass) {
        Integer aclObjectIdentityID = kernelInterface.findACLObjectIdentity(aclClass.getId(), entity.getId());
        if (aclObjectIdentityID == null) {
            return entity;
        }
        AclObjectIdentity aclObjectIdentity = new AclObjectIdentity();
        aclObjectIdentity.setId(aclObjectIdentityID.longValue());
        entity.setAclObjectIdentity(aclObjectIdentity);
        return entity;
    }

    private void publierPiecesJointes(DemandeUssdInputDTO input, DemandeUssdOutputDTO output,
                                      DemandeUssd entity, AclClass aclClass) {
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

    private void saveWorkflowCommentaire(String texte, DemandeUssd entity, AclClass aclClass) {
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
