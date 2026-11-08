package picosoft.biz.arcep.service.dto;


import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.client.kernel.model.objects.AttachementInputDTO;
import picosoft.biz.arcep.domain.implantation.enumeration.*;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Charge utile recue du front pour creer ou faire avancer un dossier.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DemandeImplantationInputDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private UUID uuid;

    private Boolean web;


    private String reference;

    private ZonedDateTime createdDate;

    private ZonedDateTime sendedDate;


    private String approvedBy;


    private String statutDossier;


    private String typeDossier;

    /** Conclusion de l'Etude Technique, envoyee avec « Pour Validation ». */
    private String conclusion;

    /** Preuve de paiement, saisie a « Insertion de la Preuve de Paiement ». */
    private String referencePaiement;
    private LocalDate datePaiement;
    private String modePaiement;
    private String preuvePaiementUuid;

    /**
     * Arretes par le service au depot, d'apres le referentiel. A l'Etude
     * technique, l'agent habilite peut les ajuster, avec un motif.
     */
    private BigDecimal fraisDossier;

    /** Arretee par le service au depot, d'apres le referentiel ; jamais ajustee. */
    private BigDecimal redevanceImplantation;

    private String deviseFrais;

    private String commentaireFrais;

    private ClientDTO client;

    private ApplicantDTO applicant;

    /** LA station du dossier : une autorisation en vise une seule. */
    private StationDTO station;

    private String idsPostAttachments;

    private String labelsPostAttachments;

    private String labelsMissingPostAttachments;

    private String wfProcessID;

    private Long classId;

    private String className;

    private String activityName;

    private String assignee;

    private String traitedBy;

    private String sidTraitedBy;

    private Boolean endProcess;


    private String state;

    private String signataire;

    private String signataireKcId;

    private Long numberOfattachments;

    private Long step;


    // ---- pilotage du workflow (jamais persiste tel quel) ----

    private List<AttachementInputDTO> attachements;

    private List<AttachementInputDTO> autorisationAttachments;

    /** Id du sequence flow choisi ; voir WorkflowService.getGatewayDecision. */
    private String decision;

    /**
     * Signature du groupe DirectionDRRRS, que le front joint a la decision du Directeur DRRRS
     * (Validation du traitement, « Demander le Paiement »). Le service ne la reprend qu'a ces
     * deux etapes ; elle n'est jamais persistee.
     */
    private String signatureDirecteurDrrrs;

    private String WfComment;


    private String commentaire;
}
