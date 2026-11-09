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
 * Etat renvoye au front, et objet transporte dans la variable BPMN 'data'.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DemandeImplantationOutputDTO implements Serializable {

    /**
     * Fixe des l'origine : Flowable range ce DTO, serialise en Java, dans la
     * variable `data` de chaque instance processImplantation. Un champ ajoute ne
     * rend donc pas illisibles les dossiers deja en circuit, tant que cette
     * valeur ne change pas.
     */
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

    /** Conclusion de l'Etude Technique, imprimee sur le rapport technique. */
    private String conclusion;

    /** Preuve de paiement, saisie a « Insertion de la Preuve de Paiement ». */
    private String referencePaiement;
    private LocalDate datePaiement;
    private String modePaiement;
    private String preuvePaiementUuid;

    /** Frais d'etude de dossier (annexe 1), arretes au depot. */
    private BigDecimal fraisDossier;

    /** Redevance d'implantation (annexe 1), arretee au depot, facturee avec les frais. */
    private BigDecimal redevanceImplantation;

    private String deviseFrais;

    /** Motif d'un ajustement des frais de dossier, saisi a l'Etude technique. */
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
     * technique et a l'Ordre de recette ; jamais persiste. La fiche de
     * facturation et l'ordre de recette l'impriment sur la ligne des frais.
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
     * d'etude de dossier et redevance d'implantation, avec leur code comptable.
     * Posees par le service aux memes transitions que codeNatureFraisDossier ;
     * jamais persistees. Les modeles Jasper les impriment telles quelles.
     */
    private List<LigneFacturationDTO> lignesFacturation;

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

}
