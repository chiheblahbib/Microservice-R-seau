package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.ussd.enumeration.*;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import picosoft.biz.arcep.client.kernel.model.objects.AttachementInputDTO;

/** Ce que le front envoie : le dossier, ses pieces et sa decision. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DemandeUssdInputDTO implements Serializable {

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
     * Gw_signataire (processUssd transpose de processReseau v27).
     */
    private String typeDossier;

    private NatureDemande natureDemande;

    // ---------------- rubrique 3
    private NatureActivite natureActivite;

    private String natureActivitePrecision;

    // ---------------- rubrique 4 : le bilan de l'existant
    private Integer codesAttribues;
    private Integer codesEnUtilisation;

    /** Declare par l'operateur, non recalcule -- voir DemandeUssd. */
    private BigDecimal tauxUtilisation;

    // ---------------- rubrique 5
    private Integer nombreCodesSollicites;

    private String formatCodes;

    // ---------------- rubriques 6 et 7
    private String descriptionServices;

    /** Le tarif aux USAGERS, une grille et non un montant. */
    private String tarifUsagers;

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

    /** Rubrique 5 : les codes USSD sollicites. */
    private List<CodeUssdDTO> codes;

    /** Rubrique 4 : les codes que l'operateur detient deja, avec leur usage. */
    private List<CodeUssdDejaAttribueDTO> codesDejaAttribues;

    /** Les codes que l'ARCEP attribue, saisis a l'Etude technique. */
    private List<CodeUssdAttributionDTO> attributions;

    /**
     * Ancien rapport d'instruction (entite RapportTechnique). Le service ne
     * l'ouvre plus : le rapport technique sort de `conclusion` par l'evenement
     * RapportTechniqueUssd, comme pour le reseau.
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
    private Long step;
    private String commentaire;

    /** Pieces jointes au depot, publiees ensuite cote kernel. */
    private List<AttachementInputDTO> attachements;

    /** Identifiant du flux choisi dans le circuit, jamais son libelle. */
    private String decision;

    /**
     * Signature du groupe DirectionDRRRS, que le front joint a la decision du Directeur DRRRS
     * (Validation du traitement, « Demander le Paiement »). Le service ne la reprend qu'a ces
     * deux etapes ; elle n'est jamais persistee.
     */
    private String signatureDirecteurDrrrs;

    /**
     * Commentaire porte par la transition de circuit.
     *
     * Distinct de `commentaire`, qui est celui du dossier : celui-ci est remis a
     * Flowable et reste attache a l'etape franchie.
     */
    private String WfComment;
}
