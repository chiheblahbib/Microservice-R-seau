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

/**
 * Le dossier reseau, tel qu'il circule entre le front et le service.
 *
 * Les bornes de taille reprennent celles des colonnes : le back les fait
 * respecter lui-meme, ce qui produit un 400 explicite plutot qu'une erreur 500
 * de la base.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DemandeInstallateurDTO implements Serializable {

    private Long id;

    private UUID uuid;

    private Boolean web;

    private String reference;

    /**
     * Date de DEPOT : posee par initAndSubmit, donc nulle tant que le dossier
     * est un brouillon.
     */
    private ZonedDateTime createdDate;
    private ZonedDateTime sendedDate;

    /**
     * Date de CREATION de la ligne, ecrite par l'audit Hibernate des le premier
     * enregistrement.
     *
     * Exposee parce que `createdDate` reste vide sur un brouillon : sans elle,
     * la colonne « Date » de l'ecran de suivi serait blanche pour tous les
     * dossiers non encore deposes. En lecture seule -- la valeur vient de
     * l'entite, une valeur envoyee par le client serait ignoree (updatable=false).
     */
    private ZonedDateTime sysdateCreated;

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
     * Ce que le kernel autorise CET utilisateur a faire sur CE dossier.
     *
     * Meme champ que sur le DTO de sortie, et pour la meme raison : le
     * formulaire lit par ici, et c'est de cette valeur qu'il deduit si ses
     * rubriques sont saisissables. Jamais persiste, jamais relu en entree.
     */
    private String userPermission;

    private Long step;
    private String commentaire;
}
