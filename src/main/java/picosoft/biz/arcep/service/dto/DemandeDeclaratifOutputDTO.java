package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.declaratif.enumeration.*;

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
public class DemandeDeclaratifOutputDTO implements Serializable {

    /**
     * La valeur que Java calculait pour ce DTO avant le 22/10/2026, figee alors :
     * Flowable range ce DTO, serialise en Java, dans la variable `data` de chaque
     * instance processDeclaratif. Les champs ajoutes depuis ne rendent pas
     * illisibles les dossiers deja en circuit, tant que cette valeur ne change pas.
     */
    private static final long serialVersionUID = 8622428321036630814L;

    private Long id;

    private UUID uuid;

    private Boolean web;

    private String reference;

    private ZonedDateTime createdDate;
    private ZonedDateTime sendedDate;

    private String approvedBy;

    private String statutDossier;

    /** Pose par le front ; le circuit refait sur processReseau ne le teste plus. */
    private String typeDossier;

    /** Absente du formulaire, conservee pour la plomberie -- voir DemandeDeclaratif. */
    private NatureDemande natureDemande;

    /** La categorie de l'annexe, qui fixe les montants dus. */
    private CategorieDeclaratif categorie;

    // ---------------- rubrique 4
    private TypeEnregistrement typeEnregistrement;

    private String numeroCertificat;

    /** Le certificat delivre : livrable du dossier, vide au depot. */
    private String certificatDelivre;

    // ---------------- rubrique 1 : ce que `client` ne porte pas
    private String formeJuridique;

    private String boitePostale;

    // ---------------- rubrique 5 : clientele cible, cumulable
    private Boolean clienteleGrandPublic;
    private Boolean clienteleProfessionnels;
    private Boolean clienteleOperateurs;

    // ---------------- rubrique 6
    private TypeCouverture typeCouverture;

    private String provinces;

    // ---------------- rubrique 8 : quatre questions oui / non / non repondu
    private Boolean reseauCollecteHertzien;
    private Boolean reseauCollecteFilaire;
    private String reseauCollecteDescription;

    private Boolean coeurReseauPropre;
    private String coeurReseauDescription;

    private Boolean plateformesPropres;
    private String plateformesDescription;

    private Boolean produitsDeGros;
    private String produitsDeGrosDescription;

    // ---------------- rubrique 9
    /** Le tarif aux USAGERS : une grille, pas une somme due a l'ARCEP. */
    private String tarifUsagers;

    /** Conclusion de l'Etude Technique, imprimee sur le rapport technique. */
    private String conclusion;

    /** Preuve de paiement, saisie a « Insertion de la Preuve de Paiement ». */
    private String referencePaiement;
    private LocalDate datePaiement;
    private String modePaiement;
    private String preuvePaiementUuid;

    // ---------------- annexe : les montants fixes de la categorie, arretes au depot
    private BigDecimal fraisDossier;

    private BigDecimal contrepartieFinanciere;

    private BigDecimal redevanceAnnuelle;

    private String deviseFrais;

    /** Motif d'un ajustement des frais d'instruction, saisi a l'Etude technique. */
    private String commentaireFrais;

    private ClientDTO client;

    private ApplicantDTO applicant;

    /** Rubrique 7 : les services declares, avec leur calendrier. */
    private List<ServiceDeclareDeclaratifDTO> services;

    /** Rubrique 8.a : les caracteristiques de reseau declarees. */
    private List<InfrastructureDeclareeDTO> infrastructures;

    /**
     * Le rapport d'instruction. Renseigne par l'ARCEP, jamais par le
     * demandeur -- voir RapportTechnique.
     */
    private RapportTechniqueDTO rapportTechnique;

    /**
     * Les autorisations deja delivrees.
     *
     * INDISPENSABLE au diagramme, et pas seulement informatif : la garde
     * d'idempotence posee sur la passerelle de signature teste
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
    private Boolean endProcess;
    private String state;
    private Long numberOfattachments;

    /**
     * Nom de l'agent qui prend la decision en cours, pose par le service juste
     * avant de faire avancer le circuit ; jamais persiste. La decharge, emise a
     * l'« Accepter » de la Numerotation, l'imprime comme agent recepteur
     * (`assignee` n'est que le libelle de l'etape).
     */
    private String agentDecision;

    /**
     * Code comptable (code nature) des frais d'instruction, lu dans le referentiel
     * (CODE_COMPTABLE / FRAIS_DOSSIER_DRRRS) et pose par le service a l'Etude
     * technique et a l'Ordre de recette ; jamais persiste.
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

    /**
     * Les lignes de la fiche de facturation et de l'ordre de recette : frais
     * d'instruction, contrepartie financiere et redevance annuelle de la
     * categorie, avec leur code comptable. Posees par le service aux memes
     * transitions que codeNatureFraisDossier ; jamais persistees. Les modeles
     * Jasper les impriment telles quelles.
     */
    private List<LigneFacturationDTO> lignesFacturation;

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
