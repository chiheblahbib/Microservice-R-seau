package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.pq.enumeration.*;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

/** Ce que le service renvoie apres une action de circuit. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DemandePqOutputDTO implements Serializable {

    /**
     * FIGE avant l'alignement sur l'USSD, comme sur DemandeReseauOutputDTO et
     * DemandeUssdOutputDTO.
     *
     * Flowable range ce DTO, serialise en Java, dans la variable `data` de
     * chaque instance processPq. Sans valeur explicite, tout champ ajoute
     * change l'identifiant calcule et rend illisibles les dossiers deja en
     * circuit (InvalidClassException a la tache suivante). La valeur est celle
     * que calculait serialver sur la classe AVANT l'ajout de conclusion,
     * agentDecision et codeNatureFraisDossier (07/10/2026) : une instance
     * processPq demarree avant reste lisible. Elle ne doit plus changer.
     */
    private static final long serialVersionUID = -7968590080251416406L;

    private Long id;

    private UUID uuid;

    private Boolean web;

    private String reference;

    private ZonedDateTime createdDate;
    private ZonedDateTime sendedDate;

    private String approvedBy;

    private String statutDossier;

    /**
     * Pose par le front. Le circuit ne le teste plus depuis le retrait de
     * Gw_signataire (processPq transpose de processUssd, lui-meme de processReseau v27).
     */
    private String typeDossier;

    /** Absente du formulaire, conservee pour la plomberie -- voir DemandePq. */
    private NatureDemande natureDemande;

    /** Rubrique 3, premiere question : mobile ou fixe. */
    private NatureActivite natureActivite;

    /** Rubrique 3, seconde question : attribution ou restitution. */
    private TypeOperationPq typeOperation;

    /** Le rapport d'utilisation des blocs existants, exige en cas d'extension. */
    private String etatUtilisationBlocs;

    private String referenceAutorisationAnterieure;

    /** Conclusion de l'Etude Technique, imprimee sur le rapport technique. */
    private String conclusion;

    /** Preuve de paiement, saisie a « Insertion de la Preuve de Paiement ». */
    private String referencePaiement;
    private LocalDate datePaiement;
    private String modePaiement;
    private String preuvePaiementUuid;

    private BigDecimal fraisDossier;

    private String deviseFrais;

    /** Motif d'un ajustement des frais de dossier, saisi a l'Etude technique. */
    private String commentaireFrais;

    private ClientDTO client;

    private ApplicantDTO applicant;

    /**
     * Rubrique 4 : les BPQ sollicites ou restitues. Chaque ligne porte aussi le
     * bloc attribue par l'ARCEP (blocAttribue), saisi a l'Etude Technique.
     */
    private List<BlocNumerosDTO> blocs;
    /** Les blocs que l'ARCEP attribue : le rapport et la decision les impriment. */
    private List<BlocAttributionDTO> attributions;

    /**
     * Ancien rapport d'instruction (entite RapportTechnique). Le service ne
     * l'ouvre plus : le rapport technique sort de `conclusion` par l'evenement
     * RapportTechniquePq, comme pour le reseau et l'USSD.
     */
    private RapportTechniqueDTO rapportTechnique;

    /**
     * Les autorisations deja delivrees.
     *
     * INDISPENSABLE au diagramme, et pas seulement informatif : la garde
     * d'idempotence posee sur le flux « Pour Signature » teste
     * ${empty data.attestations}. Sans ce champ sur le DTO serialise dans la
     * variable `data`, l'expression leverait une PropertyNotFoundException a
     * l'execution -- et le circuit se bloquerait au moment de signer.
     */
    private List<AttestationDTO> attestations;

    // ------------------------- workflow / ACL -------------------------

    private String idsPostAttachments;
    private String labelsPostAttachments;
    private String labelsMissingPostAttachments;
    private String signataire;
    private String signataireKcId;
    private String wfProcessID;
    private Long classId;
    private String className;
    private String activityName;
    private String assignee;
    private String traitedBy;
    private String sidTraitedBy;

    /**
     * Nom de l'agent qui prend la decision en cours, pose par le service juste
     * avant de faire avancer le circuit ; jamais persiste.
     *
     * `assignee` ne peut pas tenir ce role : c'est le LIBELLE de l'etape
     * (flowable:assignee, « Service Numerotation »). La decharge, emise a
     * l'« Accepter » de la Numerotation, imprime ce nom comme agent recepteur.
     */
    private String agentDecision;

    /**
     * Code comptable (code nature) des frais de dossier, lu dans le referentiel
     * (parametre CODE_COMPTABLE / FRAIS_DOSSIER) et pose par le service au
     * « Pour Validation » de l'Ordre de Recette ; jamais persiste. La fiche de
     * facturation, produite sur cette transition, l'imprime sur la ligne des frais.
     */
    private String codeNatureFraisDossier;

    /**
     * Visa du Directeur DRRRS (image en base64), repris de la decision du Directeur a la
     * Validation du traitement et a « Demander le Paiement » : le rapport technique, la fiche
     * de facturation et l'ordre de recette que le kernel produit alors l'impriment. Jamais
     * persiste.
     */
    private String signatureDirecteurDrrrs;

    /**
     * Le demandeur d'un dossier depose en ligne (son SID : la variable `initiator` du circuit),
     * destinataire des notifications que le kernel lui envoie -- retour pour correction, paiement
     * demande, cloture (09/11/2026). Vide pour un dossier depose au guichet. Jamais persiste.
     */
    private String demandeurEnLigne;

    private Boolean endProcess;
    private String state;
    private Long numberOfattachments;

    /**
     * Ce que le kernel autorise CET utilisateur a faire sur CE dossier :
     * WRITE, READ ou NONE. Pose a la lecture par le service, jamais persiste.
     *
     * Meme champ, meme role et meme nom que sur AsiOutputDTO. Le front s'en
     * sert pour decider si la barre de decisions s'affiche et si les sections
     * sont saisissables : sans lui, l'ecran ne peut qu'ouvrir tout a tout le
     * monde, quelle que soit la tache en cours et quel que soit le role.
     */
    private String userPermission;

    private Long step;
    private String commentaire;
}
