package picosoft.biz.arcep.service;

import picosoft.biz.arcep.client.kernel.model.objects.AttachementInputDTO;
import picosoft.biz.arcep.client.kernel.model.global.GetRequestFileDefinitionDTO;
import picosoft.biz.arcep.client.kernel.model.global.AclClassFilesDto;
import java.util.Set;
import java.util.HashSet;
import picosoft.biz.arcep.service.dto.StationDTO;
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
import picosoft.biz.arcep.client.kernel.model.objects.AttachementInputDTO;
import picosoft.biz.arcep.client.kernel.model.objects.PublicAttachementDto;
import picosoft.biz.arcep.client.referentiel.ReferentielInterface;
import picosoft.biz.arcep.client.referentiel.model.ParametreDTO;
import picosoft.biz.arcep.client.referentiel.model.ParametresPage;
import picosoft.biz.arcep.controller.errors.BadRequestAlertException;
import picosoft.biz.arcep.controller.errors.ImplantationErrors;
import picosoft.biz.arcep.domain.implantation.DemandeImplantation;
import picosoft.biz.arcep.domain.implantation.Station;
import picosoft.biz.arcep.domain.shared.Commentaire;
import picosoft.biz.arcep.repository.CommentaireRepository;
import picosoft.biz.arcep.repository.DemandeImplantationRepository;
import picosoft.biz.arcep.service.criteria.DemandeImplantationCriteria;
import picosoft.biz.arcep.service.dto.DemandeImplantationDTO;
import picosoft.biz.arcep.service.dto.DemandeImplantationInputDTO;
import picosoft.biz.arcep.service.dto.DemandeImplantationOutputDTO;
import picosoft.biz.arcep.service.dto.LigneFacturationDTO;
import picosoft.biz.arcep.service.mapper.DemandeImplantationInputMapper;
import picosoft.biz.arcep.service.mapper.DemandeImplantationMapper;
import picosoft.biz.arcep.service.mapper.DemandeImplantationOutputMapper;

import javax.transaction.Transactional;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Service metier du dossier parent d'implantation.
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
public class DemandeImplantationService {

    private final Logger log = LoggerFactory.getLogger(DemandeImplantationService.class);

    private final DemandeImplantationRepository demandeImplantationRepository;
    private final DemandeImplantationQueryService demandeImplantationQueryService;
    private final DemandeImplantationMapper demandeImplantationMapper;
    private final DemandeImplantationInputMapper demandeImplantationInputMapper;
    private final DemandeImplantationOutputMapper demandeImplantationOutputMapper;
    private final CommentaireRepository commentaireRepository;
    private final KernelInterface kernelInterface;
    private final WorkflowService workflowService;
    private final CurrentUser currentUser;
    private final ReferentielInterface referentielInterface;

    public DemandeImplantationService(DemandeImplantationRepository demandeImplantationRepository,
                                      DemandeImplantationQueryService demandeImplantationQueryService,
                                      DemandeImplantationMapper demandeImplantationMapper,
                                      DemandeImplantationInputMapper demandeImplantationInputMapper,
                                      DemandeImplantationOutputMapper demandeImplantationOutputMapper,
                                      CommentaireRepository commentaireRepository,
                                      KernelInterface kernelInterface,
                                      WorkflowService workflowService,
                                      CurrentUser currentUser,
                                      ReferentielInterface referentielInterface) {
        this.demandeImplantationRepository = demandeImplantationRepository;
        this.demandeImplantationQueryService = demandeImplantationQueryService;
        this.demandeImplantationMapper = demandeImplantationMapper;
        this.demandeImplantationInputMapper = demandeImplantationInputMapper;
        this.demandeImplantationOutputMapper = demandeImplantationOutputMapper;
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
    public DemandeImplantationDTO save(DemandeImplantationDTO dto) {
        if (dto.getId() != null) {
            Optional<DemandeImplantation> existant = demandeImplantationRepository.findById(dto.getId());
            if (existant.isPresent()) {
                DemandeImplantation gere = existant.get();
                demandeImplantationMapper.partialUpdate(gere, dto);
                rattacherEnfants(gere);
                return demandeImplantationMapper.toDto(demandeImplantationRepository.save(gere));
            }
        }
        DemandeImplantation entity = demandeImplantationMapper.toEntity(dto);
        rattacherEnfants(entity);
        return demandeImplantationMapper.toDto(demandeImplantationRepository.save(entity));
    }

    public DemandeImplantationDTO update(Long id, DemandeImplantationDTO dto) {
        DemandeImplantation entity = demandeImplantationRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(ImplantationErrors.OBJECT_NOT_FOUND,
                        ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_FOUND));
        demandeImplantationMapper.partialUpdate(entity, dto);
        rattacherEnfants(entity);
        return demandeImplantationMapper.toDto(demandeImplantationRepository.save(entity));
    }

    /**
     * Pose l'etape courante et note qui traite le dossier.
     *
     * Transpose d'AsiService.updateStep, comme au Reseau. Le circuit n'est PAS
     * sollicite : c'est un marquage, pas une transition. `sid` peut etre nul --
     * on retombe alors sur le SID de l'employe courant.
     */
    public DemandeImplantationDTO updateStep(Long id, Long step, String username, String sid) {
        DemandeImplantation entity = demandeImplantationRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(ImplantationErrors.OBJECT_NOT_FOUND,
                        ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_FOUND));
        entity.setStep(step);
        entity.setAssignee(username);
        entity.setTraitedBy(username);
        entity.setSidTraitedBy(sid != null ? sid : currentUser.getEmployeSid());
        return demandeImplantationMapper.toDto(demandeImplantationRepository.save(entity));
    }

    public Page<DemandeImplantationDTO> findAll(DemandeImplantationCriteria criteria, Pageable pageable, Integer size) {
        return demandeImplantationQueryService.findByCriteria(criteria, pageable, size);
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
    public Optional<DemandeImplantationDTO> findOne(Long id) {
        AclClass aclClass = aclClassOuNull();
        return demandeImplantationRepository.findById(id).map(entity -> {
            DemandeImplantationDTO dto = demandeImplantationMapper.toDto(entity);
            String permission = permissionSur(aclClass, entity.getId());
            // La regle de byId (09/11/2026) : sans aucun droit au kernel sur un dossier qui a son
            // identite ACL, il ne se lit pas -- un compte connecte ne lit pas les dossiers des autres.
            if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
                throw new BadRequestAlertException(ImplantationErrors.OBJECT_NOT_AUTHORIZED,
                        ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_AUTHORIZED);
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
     * La classe ACL du dossier d'implantation, ou null si le kernel se tait.
     * Resolue UNE fois par lecture : `findOne` en a besoin deux fois.
     */
    private AclClass aclClassOuNull() {
        try {
            return kernelInterface.getaclClassByClassName(DemandeImplantation.class.getName());
        } catch (Exception e) {
            log.warn("classe ACL du dossier d'implantation indisponible : {}", e.toString());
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
    public DemandeImplantationOutputDTO byId(Long id) {
        DemandeImplantation entity = demandeImplantationRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(ImplantationErrors.OBJECT_NOT_FOUND,
                        ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_FOUND));

        AclClass aclClass = kernelInterface.getaclClassByClassName(DemandeImplantation.class.getName());
        if (aclClass == null) {
            throw new BadRequestAlertException(ImplantationErrors.ACL_CLASS_NOT_FOUND,
                    ImplantationErrors.CLASS, ImplantationErrors.ACL_CLASS_NOT_FOUND);
        }

        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), id, currentUser.getSid());

        if (Permission.NONE.name().equals(permission) && entity.getAclObjectIdentity() != null) {
            throw new BadRequestAlertException(ImplantationErrors.OBJECT_NOT_AUTHORIZED,
                    ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_AUTHORIZED);
        }

        DemandeImplantationOutputDTO output = demandeImplantationOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());
        output.setUserPermission(permission);
        return output;
    }

    /**
     * Supprime le dossier et ses enfants structurels (client, demandeur, station,
     * site, frequences) par cascade.
     *
     * Refuse si le dossier est engage : un circuit demarre laisse une instance
     * Flowable et des entrees ACL derriere lui, et une autorisation delivree est
     * un document qui ne doit pas disparaitre en silence.
     */
    public void delete(Long id, AclClass aclClass) {
        DemandeImplantation entity = demandeImplantationRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(ImplantationErrors.OBJECT_NOT_FOUND,
                        ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_FOUND));
        // Un brouillon ne s'efface que par son auteur (09/11/2026) : le kernel en decide.
        if (entity.getAclObjectIdentity() != null) {
            exigerLaMain(entity, aclClass);
        }

        if (entity.getWfProcessID() != null) {
            throw new BadRequestAlertException(ImplantationErrors.OBJECT_ENGAGED,
                    ImplantationErrors.CLASS, ImplantationErrors.OBJECT_ENGAGED);
        }
        Station station = entity.getStation();
        if (station != null
                && (station.getWfProcessID() != null
                    || (station.getAttestations() != null && !station.getAttestations().isEmpty()))) {
            throw new BadRequestAlertException(ImplantationErrors.OBJECT_ENGAGED,
                    ImplantationErrors.CLASS, ImplantationErrors.OBJECT_ENGAGED);
        }
        demandeImplantationRepository.delete(entity);
    }

    // -------------------------------------------------------------- workflow

    /**
     * Premier depot : cree le dossier et demarre le circuit parent.
     */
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
    public void exigerPourSoumission(DemandeImplantationInputDTO input) {
        List<String> manques = new ArrayList<>();

        if (estVide(input.getTypeDossier())) { manques.add("le type de dossier"); }
        // Le demandeur peut etre une societe ou un particulier, comme au Reseau :
        // la raison sociale va dans `company`, le nom d'une personne physique dans
        // `clientName`. N'exiger que le premier interdisait a un particulier de
        // deposer, alors que le formulaire lui ouvre ce choix.
        if (input.getClient() == null
                || (estVide(input.getClient().getCompany()) && estVide(input.getClient().getClientName()))) {
            manques.add("l'identite de l'operateur (raison sociale ou nom)");
        }
        if (input.getApplicant() == null || estVide(input.getApplicant().getApplicantName())) {
            manques.add("le nom du demandeur");
        }

        // UNE AUTORISATION VISE UNE SEULE STATION : la relation est un-a-un, il
        // n'y a plus rien a compter ni a rejeter. Le controle de cardinalite qui
        // se trouvait ici est devenu impossible a enfreindre par construction.
        StationDTO st = input.getStation();
        if (st == null) {
            manques.add("la station");
        } else {
            // La reference de la station n'est PAS exigee : le kernel l'attribue
            // au demarrage du circuit de la station, bien apres la soumission.
            // L'exiger ici rendait toute soumission impossible.
            // Decision du 02/11/2026 : le depot ne porte que la nature de l'implantation ; le type
            // de station et le site se saisissent a l'Etude (exigerDonneesMetier).
            if (st.getNatureImplantation() == null)  { manques.add("la station : la nature de l'implantation"); }
        }

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre soumis, il manque : " + String.join(", ", manques),
                    ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_VALID);
        }
    }

    /**
     * Les donnees metier, sur le dossier tel qu'il va etre enregistre. Decision du 02/11/2026 :
     * le depot ne porte que la declaration ; le service les saisit a l'Etude technique, et
     * elles sont exigees quand il transmet (un retour reste libre).
     */
    private void exigerDonneesMetier(DemandeImplantation entity) {
        List<String> manques = new ArrayList<>();

        Station st = entity.getStation();
        if (st == null) {
            manques.add("la station");
        } else {
            if (st.getTypeStation() == null) { manques.add("la station : le type de station"); }
            if (st.getSiteImplantation() == null
                    || estVide(st.getSiteImplantation().getNomSite())) {
                manques.add("la station : le nom du site");
            }
        }

        if (!manques.isEmpty()) {
            throw new BadRequestAlertException(
                    "Le dossier ne peut pas etre transmis, il manque : " + String.join(", ", manques),
                    ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_VALID);
        }
    }

    private static boolean estVide(String v) {
        return v == null || v.trim().isEmpty();
    }

    /**
     * Verifie que toute piece declaree OBLIGATOIRE par le referentiel est fournie.
     *
     * La liste n'est pas ecrite ici : elle vient du kernel, qui la tient par classe
     * ACL. La modifier se fait donc dans le referentiel, sans toucher au code ni
     * redeployer -- c'est tout l'interet de l'y avoir mise.
     *
     *
     * DEUX SOURCES DE COUVERTURE, ET ELLES N'ONT PAS LE MEME POIDS
     *
     * Les pieces de la requete sont verifiees par le serveur lui-meme. Celles deja
     * publiees lors d'un enregistrement precedent ne s'y trouvent pas, et le seul
     * moyen de les connaitre ici est labelsPostAttachments, que le CLIENT renseigne.
     * Un client qui mentirait sur ce champ franchirait donc la garde.
     *
     * Fermer cette faille demande de lire les pieces publiees directement aupres du
     * kernel : GetAllAttachement le permet, mais exige un fileAccessToken dont ce
     * service ne dispose d'aucune source. A traiter quand ce jeton sera disponible.
     *
     *
     * Un referentiel injoignable ne BLOQUE PAS la soumission : refuser un dossier
     * complet parce que le kernel ne repond pas punirait l'usager d'une panne
     * d'infrastructure. L'incident est journalise, la soumission passe.
     */
    private void exigerPiecesObligatoires(DemandeImplantationInputDTO input, AclClass aclClass) {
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
                    ImplantationErrors.CLASS, ImplantationErrors.PIECES_MANQUANTES);
        }
    }

    /**
     * Les montants de l'annexe 1 du formulaire dans le referentiel : type et cle
     * de chaque parametre. Frais d'etude de dossier : 100 000 FCFA par site, payables
     * au depot. Redevance d'implantation : 500 000 FCFA, payable une seule fois a
     * la delivrance de l'autorisation.
     */
    private static final String TYPE_FRAIS_DOSSIER = "FRAIS_DOSSIER_DRRRS";
    private static final String TYPE_REDEVANCE = "REDEVANCE_DRRRS";
    private static final String CLE_IMPLANTATION = "IMPLANTATION";
    private static final String DEVISE_PAR_DEFAUT = "XAF";

    /**
     * Arrete les montants de l'annexe 1, au DEPOT et une seule fois : les frais
     * d'etude de dossier et la redevance d'implantation, tels que les tient le
     * referentiel (en XAF), comme pour chaque type de la Numerotation.
     *
     * Un montant n'est pose que s'il est absent : un dossier deja depose garde le
     * sien, faute de quoi une revision du referentiel reecrirait le prix de
     * dossiers deja instruits, voire deja payes.
     *
     * Un parametre absent ou illisible, ou un referentiel muet, ne bloque PAS le
     * depot : le dossier part sans ce montant et c'est journalise (log.warn).
     */
    void arreterFraisDossier(DemandeImplantationInputDTO input) {
        if (input.getFraisDossier() == null) {
            input.setFraisDossier(montantDuReferentiel(TYPE_FRAIS_DOSSIER, "Frais d'etude de dossier"));
        }
        if (input.getRedevanceImplantation() == null) {
            input.setRedevanceImplantation(montantDuReferentiel(TYPE_REDEVANCE, "Redevance d'implantation"));
        }
        if (estVide(input.getDeviseFrais())) {
            input.setDeviseFrais(DEVISE_PAR_DEFAUT);
        }
    }

    /**
     * Le montant tenu par le referentiel (type donne, cle IMPLANTATION), ou null
     * s'il n'y est pas, s'il est illisible ou si le referentiel ne repond pas --
     * chaque cas est journalise.
     */
    private BigDecimal montantDuReferentiel(String type, String poste) {
        List<ParametreDTO> lignes;
        try {
            ParametresPage page = referentielInterface.getParametres(type, CLE_IMPLANTATION);
            lignes = (page == null || page.getContent() == null) ? List.of() : page.getContent();
        } catch (Exception e) {
            log.warn("{} : referentiel injoignable (parametre {} / {}) : {}. "
                    + "Le dossier est depose sans ce montant.", poste, type, CLE_IMPLANTATION, e.getMessage());
            return null;
        }

        String valeur = lignes.stream()
                .filter(p -> CLE_IMPLANTATION.equals(p.getCle()))
                .map(ParametreDTO::getValeur)
                .filter(v -> v != null && !v.isBlank())
                .findFirst()
                .orElse(null);
        if (valeur == null) {
            log.warn("{} absent(e) du referentiel (parametre {} / {}). "
                    + "Le dossier est depose sans ce montant.", poste, type, CLE_IMPLANTATION);
            return null;
        }

        BigDecimal montant = montantOuNull(valeur);
        if (montant == null) {
            log.warn("{} illisible dans le referentiel (parametre {} / {}) : « {} ». "
                    + "Le dossier est depose sans ce montant.", poste, type, CLE_IMPLANTATION, valeur);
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

    public DemandeImplantationOutputDTO initAndSubmit(DemandeImplantationInputDTO input, AclClass aclClass) throws Exception {
        exigerPourSoumission(input);
        if (aclClass == null) {
            throw new BadRequestAlertException(ImplantationErrors.ACL_CLASS_NOT_FOUND,
                    ImplantationErrors.CLASS, ImplantationErrors.ACL_CLASS_NOT_FOUND);
        }
        // Un dossier existant ne se soumet une premiere fois que s'il est encore un brouillon, et
        // par son auteur (09/11/2026) : ni le brouillon d'un autre, ni un circuit relance.
        if (input.getId() != null) {
            demandeImplantationRepository.findById(input.getId()).ifPresent(d -> {
                if (d.getWfProcessID() != null) {
                    throw new BadRequestAlertException(ImplantationErrors.OBJECT_ENGAGED,
                            ImplantationErrors.CLASS, ImplantationErrors.OBJECT_ENGAGED);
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

        DemandeImplantation entity = toEntityOrLoad(input);
        entity = demandeImplantationRepository.save(entity);

        DemandeImplantationOutputDTO output = demandeImplantationOutputMapper.toDto(entity);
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

        return demandeImplantationOutputMapper.toDto(entity);
    }

    /**
     * Transitions suivantes : le dossier existe et son instance de process tourne.
     */
    public DemandeImplantationOutputDTO submit(DemandeImplantationInputDTO input, AclClass aclClass) throws Exception {
        if (aclClass == null) {
            throw new BadRequestAlertException(ImplantationErrors.ACL_CLASS_NOT_FOUND,
                    ImplantationErrors.CLASS, ImplantationErrors.ACL_CLASS_NOT_FOUND);
        }
        if (input.getId() == null) {
            throw new BadRequestAlertException(ImplantationErrors.OBJECT_NOT_VALID,
                    ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_VALID);
        }

        DemandeImplantation entity = demandeImplantationRepository.findById(input.getId())
                .orElseThrow(() -> new BadRequestAlertException(ImplantationErrors.OBJECT_NOT_FOUND,
                        ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_FOUND));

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

        demandeImplantationInputMapper.partialUpdate(entity, input);
        if (aLaTache(entity, TACHE_ETUDE_FACTURATION) && !FLUX_RETOUR_ETUDE.equals(input.getDecision())) {
            exigerDonneesMetier(entity);
        }
        if (aLaTache(entity, TACHE_PREUVE_PAIEMENT)) {
            exigerPreuvePaiement(entity);
        }
        entity = demandeImplantationRepository.save(entity);

        DemandeImplantationOutputDTO output = demandeImplantationOutputMapper.toDto(entity);
        output.setClassId(aclClass.getId());
        output.setClassName(aclClass.getClasse());

        publierPiecesJointes(input, output, entity, aclClass);

        // La variable `data` que lisent les ecouteurs du circuit -- dont la decharge,
        // sur l'« Accepter » de la Numerotation -- porte ainsi le nom de l'agent qui decide.
        output.setAgentDecision(currentUser.nomPourCommentaire());
        // Le destinataire des notifications du demandeur en ligne (retour, paiement, cloture).
        output.setDemandeurEnLigne(demandeurEnLigne(entity));
        // La fiche de facturation (« Pour Validation » de l'Etude technique) et l'ordre de
        // recette (« Pour Validation » de l'Ordre de Recette) impriment les deux postes de
        // l'annexe 1 -- frais d'etude de dossier et redevance d'implantation -- avec leur
        // code comptable tenu par le referentiel.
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

        return demandeImplantationOutputMapper.toDto(entity);
    }

    /**
     * Enregistrement sans franchir d'etape : le circuit n'est pas sollicite.
     */
    public DemandeImplantationOutputDTO saveAsDraft(DemandeImplantationInputDTO input, AclClass aclClass) {
        if (aclClass == null) {
            throw new BadRequestAlertException(ImplantationErrors.ACL_CLASS_NOT_FOUND,
                    ImplantationErrors.CLASS, ImplantationErrors.ACL_CLASS_NOT_FOUND);
        }

        // Un dossier engage ne s'ecrit, meme sans franchir d'etape, que par qui a la main
        // sur la tache : le service a l'Etude, pour les donnees metier. Un brouillon, par son
        // auteur (09/11/2026) : le kernel ne donne WRITE qu'a lui.
        if (input.getId() != null) {
            demandeImplantationRepository.findById(input.getId())
                    .filter(d -> d.getWfProcessID() != null || d.getAclObjectIdentity() != null)
                    .ifPresent(d -> exigerLaMain(d, aclClass));
        }

        DemandeImplantation entity = toEntityOrLoad(input);
        entity = demandeImplantationRepository.save(entity);

        DemandeImplantationOutputDTO output = demandeImplantationOutputMapper.toDto(entity);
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

        return demandeImplantationOutputMapper.toDto(entity);
    }

    // ------------------------------------------------------------- internes

    /** Cle de la tache de saisie dans processImplantation.bpmn20.xml (meme id que processReseau). */
    private static final String TACHE_SAISIE = "Task_saisie";

    /** Cle du depot web, ou le deposant complete et soumet lui-meme son dossier. */
    private static final String TACHE_DEPOT_WEB = "Task_depot_web";

    /**
     * Vrai si la tache active du dossier est une saisie -- Reception ou depot web --,
     * ou s'il n'a pas de tache active connue.
     */
    private boolean enSaisie(DemandeImplantation entity) {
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
    private void exigerLaMain(DemandeImplantation entity, AclClass aclClass) {
        String permission = kernelInterface.checkSecurity(
                aclClass.getSimpleName(), entity.getId(), currentUser.getSid());
        if (!Permission.WRITE.name().equals(permission)
                && !Permission.INH_WRITE.name().equals(permission)) {
            throw new BadRequestAlertException(ImplantationErrors.OBJECT_NOT_AUTHORIZED,
                    ImplantationErrors.CLASS, ImplantationErrors.OBJECT_NOT_AUTHORIZED);
        }
    }

    /**
     * Le SID du demandeur d'un dossier depose en ligne : qui a demarre le circuit, ou, a la premiere
     * soumission, l'utilisateur courant. Null pour un dossier depose au guichet.
     */
    private String demandeurEnLigne(DemandeImplantation entity) {
        if (!Boolean.TRUE.equals(entity.getWeb())) {
            return null;
        }
        return entity.getWfProcessID() != null
                ? workflowService.initiateurDe(entity.getWfProcessID())
                : currentUser.getEmployeSid();
    }

    private boolean aLaTache(DemandeImplantation entity, String cle) {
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
    private void exigerPreuvePaiement(DemandeImplantation entity) {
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
                    ImplantationErrors.CLASS, ImplantationErrors.PREUVE_PAIEMENT_MANQUANTE);
        }
    }

    /** Cle de la tache « Établir l'Ordre de Recette » dans processImplantation.bpmn20.xml. */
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
    /** Code comptable de la redevance d'implantation (meme cle que le front). */
    private static final String CLE_CODE_REDEVANCE = "REDEVANCE_IMPLANTATION";

    /**
     * Les postes de l'annexe 1 a facturer, dans l'ordre de l'annexe : les frais
     * d'etude de dossier (eventuellement ajustes a l'Etude) et la redevance
     * d'implantation. Un poste sans montant est omis ; sans aucun, null -- les
     * modeles retombent alors sur leur ligne de frais de dossier.
     */
    private static List<LigneFacturationDTO> lignesFacturation(DemandeImplantationOutputDTO output,
                                                               String codeFrais, String codeRedevance) {
        List<LigneFacturationDTO> lignes = new ArrayList<>();
        if (output.getFraisDossier() != null) {
            lignes.add(new LigneFacturationDTO("Frais d’étude de dossier", codeFrais,
                    BigDecimal.ONE, output.getFraisDossier(), output.getFraisDossier()));
        }
        if (output.getRedevanceImplantation() != null) {
            lignes.add(new LigneFacturationDTO("Redevance d’implantation", codeRedevance,
                    BigDecimal.ONE, output.getRedevanceImplantation(), output.getRedevanceImplantation()));
        }
        return lignes.isEmpty() ? null : lignes;
    }

    /**
     * Vrai a l'Etude technique (la fiche de facturation, comme l'ASI) et a l'Ordre de Recette
     * (l'ordre de recette, etabli par la Comptabilite) : les deux impriment le code comptable.
     * Vrai aussi a la Validation du traitement, ou le circuit refait la fiche avec le visa du
     * Directeur DRRRS.
     */
    private boolean produitUnDocumentDeFacturation(DemandeImplantation entity) {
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

    private DemandeImplantation toEntityOrLoad(DemandeImplantationInputDTO input) {
        if (input.getId() != null) {
            Optional<DemandeImplantation> existant = demandeImplantationRepository.findById(input.getId());
            if (existant.isPresent()) {
                DemandeImplantation entity = existant.get();
                demandeImplantationInputMapper.partialUpdate(entity, input);
                return entity;
            }
        }
        return demandeImplantationInputMapper.toEntity(input);
    }

    /**
     * Reporte sur l'entite ce que le moteur a decide, puis rejoue la securite.
     */
    private DemandeImplantation appliquerRetourMoteur(BpmJob bpmJob, AclClass aclClass) throws Exception {
        DemandeImplantationOutputDTO output = (DemandeImplantationOutputDTO) bpmJob.getDataObject();

        // On repart de l'instance GEREE, jamais d'une entite reconstruite : le DTO
        // porterait une collection neuve, et le merge ferait lever Hibernate sur
        // orphanRemoval. Il ne porte pas non plus l'aclObjectIdentity.
        DemandeImplantation entity = output.getId() != null
                ? demandeImplantationRepository.findById(output.getId()).orElse(null)
                : null;
        if (entity == null) {
            entity = demandeImplantationOutputMapper.toEntity(output);
        } else {
            demandeImplantationOutputMapper.partialUpdate(entity, output);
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
    private List<String> lecteursAvecLeDemandeur(DemandeImplantation entity, BpmJob bpmJob) {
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
    private DemandeImplantation persistAndApplySecurity(DemandeImplantation entity,
                                                        List<String> authors, List<String> readers,
                                                        AclClass aclClass) {
        if (entity.getId() != null) {
            demandeImplantationRepository.findById(entity.getId()).ifPresent(recent -> {
                if (entity.getAclObjectIdentity() == null) {
                    entity.setAclObjectIdentity(recent.getAclObjectIdentity());
                }
            });
        }

        rattacherEnfants(entity);

        DemandeImplantation persiste = demandeImplantationRepository.save(entity);

        try {
            if (authors != null && readers != null) {
                kernelInterface.applySecurity(aclClass.getClasse(), persiste.getId(), authors, readers,
                        new ArrayList<>(), null, null, persiste.getAclObjectIdentity() == null, false);
            }
            if (persiste.getAclObjectIdentity() == null) {
                persiste = setAclObjectIdentity(persiste, aclClass);
                persiste = demandeImplantationRepository.save(persiste);
            }
        } catch (Exception e) {
            log.error("applySecurity a echoue pour le dossier {} : {}", persiste.getId(), e.toString());
        }

        return persiste;
    }


    /**
     * Pose les references retour sur tout le graphe avant persistance.
     *
     * Indispensable : la cascade PERSIST/MERGE ecrit bien les enfants, mais c'est
     * l'enfant qui porte la FK. Sans ce cablage ils sont persistes en orphelins,
     * et la reponse HTTP parait pourtant correcte puisqu'elle serialise le graphe
     * en memoire, pas ce qui est relu de la base.
     */
    private void rattacherEnfants(DemandeImplantation entity) {
        if (entity.getClient() != null) {
            entity.getClient().setDemandeImplantation(entity);
        }
        if (entity.getApplicant() != null) {

            entity.getApplicant().setDemandeImplantation(entity);

        }
        Station station = entity.getStation();
        if (station != null) {
            station.setDemandeImplantation(entity);
            if (station.getSiteImplantation() != null) {
                station.getSiteImplantation().setStation(station);
            }
            if (station.getFrequences() != null) {
                station.getFrequences().forEach(f -> f.setStation(station));
            }
            if (station.getAttestations() != null) {
                station.getAttestations().forEach(a -> a.setStation(station));
            }
        }
    }

    public DemandeImplantation setAclObjectIdentity(DemandeImplantation entity, AclClass aclClass) {
        Integer aclObjectIdentityID = kernelInterface.findACLObjectIdentity(aclClass.getId(), entity.getId());
        if (aclObjectIdentityID == null) {
            return entity;
        }
        AclObjectIdentity aclObjectIdentity = new AclObjectIdentity();
        aclObjectIdentity.setId(aclObjectIdentityID.longValue());
        entity.setAclObjectIdentity(aclObjectIdentity);
        return entity;
    }

    private void publierPiecesJointes(DemandeImplantationInputDTO input, DemandeImplantationOutputDTO output,
                                      DemandeImplantation entity, AclClass aclClass) {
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

    private void saveWorkflowCommentaire(String texte, DemandeImplantation entity, AclClass aclClass) {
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
