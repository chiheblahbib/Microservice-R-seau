package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.installateur.enumeration.*;

import picosoft.biz.arcep.domain.installateur.enumeration.EtendueActivite;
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
public class DemandeInstallateurOutputDTO implements Serializable {

    /**
     * La valeur que Java calculait pour ce DTO avant le 22/10/2026, figee alors :
     * Flowable range ce DTO, serialise en Java, dans la variable `data` de chaque
     * instance processInstallateur. Les champs ajoutes depuis ne rendent pas
     * illisibles les dossiers deja en circuit, tant que cette valeur ne change pas.
     */
    private static final long serialVersionUID = -1653781352327491433L;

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

    /** Nouvelle demande, ou renouvellement -- voir DemandeInstallateur. */
    private NatureDemande natureDemande;

    private String referenceAutorisationAnterieure;

    /** Conclusion de l'Etude Technique, imprimee sur le rapport technique. */
    private String conclusion;

    /** Preuve de paiement, saisie a « Insertion de la Preuve de Paiement ». */
    private String referencePaiement;
    private LocalDate datePaiement;
    private String modePaiement;
    private String preuvePaiementUuid;

    // ---------------- identite de l'entreprise : ce que `client` ne porte pas
    private String formeJuridique;

    private String nif;

    private String boitePostale;

    /** Distincte de l'adresse postale : sert a trouver les locaux. */
    private String localisation;

    // ---------------- rubrique 2
    private String etendueAutrePrecision;

    // ---------------- rubrique 3 : deux questions oui / non / non repondu
    private Boolean permanenceAccueil;
    private Boolean repondeurEnregistreur;

    // ---------------- rubrique 6
    /** En metres carres : une vraie mesure, d'ou un decimal. */
    private BigDecimal surfaceLocaux;

    // ---------------- rubrique 7-1
    private String vehicules;

    // ---------------- rubrique 8
    private Boolean zoneLibreville;

    private String autresLocalites;

    private String agences;

    // ---------------- rubrique 9
    private String activitesAnterieures;

    // ---------------- rubrique 11
    /** Somme des redevances des qualites demandees, facturee avec les frais. */
    private BigDecimal redevanceAnnuelle;

    /** Le detail de la redevance, par qualite ; nul pour une qualite non demandee. */
    private BigDecimal redevanceInstallateur;
    private BigDecimal redevanceDistributeur;
    private BigDecimal redevanceSousDistributeur;

    private BigDecimal fraisDossier;

    private String deviseFrais;

    /** Motif d'un ajustement des frais de dossier, saisi a l'Etude technique. */
    private String commentaireFrais;

    private ClientDTO client;

    private ApplicantDTO applicant;

    /** Rubrique 1 : les qualites demandees, cumulables. */
    private List<QualiteDemandeeDTO> qualites;

    /** Rubrique 2 : l'etendue de l'activite, cumulable. */
    private java.util.Set<EtendueActivite> etendues;

    /** Rubrique 5 : les techniciens specialistes. */
    private List<TechnicienSpecialisteDTO> techniciens;

    /** Rubrique 7-2 : l'outillage professionnel. */
    private List<OutillageDeclareDTO> outillages;

    /** Rubrique 7-1 : l'identification des vehicules affectes a l'activite. */
    private List<VehiculeAffecteDTO> vehiculesAffectes;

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
     * Code comptable (code nature) des frais de dossier, lu dans le referentiel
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
     * Les lignes de la fiche de facturation et de l'ordre de recette : frais de
     * dossier puis une redevance annuelle par qualite, avec leur code comptable.
     * Posees par le service aux memes transitions que codeNatureFraisDossier ;
     * jamais persistees. Les modeles Jasper les impriment telles quelles.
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
