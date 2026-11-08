package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.aeronef.enumeration.*;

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
public class DemandeAeronefInputDTO implements Serializable {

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

    private NatureDemande natureDemande;

    /** Absente du formulaire papier -- voir DemandeAeronef. */
    private String immatriculationAeronef;

    /** Rubrique 4 : null signifie « question non repondue », pas « non ». */
    private Boolean possedaitAeronefRadio;

    /** Rubrique 5 : IFR ou FR. */
    private RestrictionParcours restrictionParcours;

    /** Rubrique 6 : trois cases cumulables, plus la nature du trafic. */
    private Boolean traficVoix;
    private Boolean traficDonnees;
    private Boolean traficAutres;

    private String traficAutresPrecision;

    private Boolean traficNational;
    private Boolean traficInternational;

    private String referenceAutorisationAnterieure;

    /** Conclusion de l'Etude Technique, envoyee avec « Pour Validation ». */
    private String conclusion;

    /** Preuve de paiement, saisie a « Insertion de la Preuve de Paiement ». */
    private String referencePaiement;
    private LocalDate datePaiement;
    private String modePaiement;
    private String preuvePaiementUuid;

    /**
     * Arretes par le service au depot, d'apres le referentiel ; l'agent habilite
     * peut les ajuster a l'Etude technique, avec un motif (commentaireFrais).
     */
    private BigDecimal fraisDossier;

    private String deviseFrais;

    private String commentaireFrais;

    private ClientDTO client;

    private ApplicantDTO applicant;

    /** Rubrique 5 : les equipements de bord. */
    private List<EquipementBordAeronefDTO> equipements;

    /**
     * Rubrique 7 : les controles. Remplis par l'ARCEP pendant l'instruction,
     * jamais par le demandeur -- voir DemandeAeronef.
     */
    private List<VerificationControleDTO> verifications;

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
