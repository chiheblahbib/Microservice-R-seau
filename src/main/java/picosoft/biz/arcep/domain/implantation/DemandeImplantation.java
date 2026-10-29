package picosoft.biz.arcep.domain.implantation;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import picosoft.biz.arcep.configuration.audit.Auditable;
import picosoft.biz.arcep.domain.implantation.enumeration.*;
import picosoft.biz.arcep.client.kernel.model.acl.AclObjectIdentity;
import picosoft.biz.arcep.domain.shared.Applicant;
import picosoft.biz.arcep.domain.shared.Client;
import javax.persistence.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "demande_implantation", schema = "drrrs")
@org.hibernate.annotations.Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
@EntityListeners(AuditingEntityListener.class)
public class DemandeImplantation extends Auditable implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(columnDefinition = "uuid", updatable = false)
    private UUID uuid;

    @Column(name = "web")
    private Boolean web;

    @Column(name = "reference")
    private String reference;

    @Column(name = "created_date")
    private ZonedDateTime createdDate;

    @Column(name = "sended_date")
    private ZonedDateTime sendedDate;

    @Column(name = "approvedBy")
    private String approvedBy;

    /**
     * Teste tel quel par la gateway du circuit parent : ${data.statutDossier== 'soumis'}.
     * String et non enumeration, pour s'aligner sur Asi.java:130 et sur les diagrammes
     * deployes, qui comparent a des chaines nues. La valeur est posee par le front.
     */
    @Column(name = "statut_dossier")
    private String statutDossier;

    /**
     * Pose par le front (« COMMERCE »). Le circuit refait sur processReseau ne le
     * teste plus : tout dossier passe par la signature du President.
     */
    @Column(name = "type_dossier")
    private String typeDossier;

    /**
     * Conclusion de l'Etude Technique, saisie par le technicien et envoyee avec sa
     * decision « Pour Validation ». Le rapport technique la lit dans `data` : il est
     * produit par l'evenement kernel RapportTechniqueImplantation sur cette transition.
     */
    @Column(name = "conclusion", length = 4000)
    private String conclusion;

    /**
     * La preuve de paiement des frais, inseree par la DRRRS a « Insertion de la Preuve
     * de Paiement » (circuit du rapport d'etude ARCEP, comme DemandeReseau) : la reference
     * et la date du reglement, son mode, et l'uuid de la piece deposee au kernel. Le dossier
     * ne part au visa du SE1 qu'avec la reference, la date et la piece.
     */
    @Column(name = "reference_paiement")
    private String referencePaiement;

    @Column(name = "date_paiement")
    private LocalDate datePaiement;

    @Column(name = "mode_paiement")
    private String modePaiement;

    @Column(name = "preuve_paiement_uuid")
    private String preuvePaiementUuid;

    /**
     * Frais d'etude de dossier retenus, en FCFA : 100 000 a l'annexe 1 du
     * formulaire, « payable pour chaque site lors du depot ».
     *
     * CONSERVES SUR LE DOSSIER et non recalcules a l'affichage : le montant est
     * arrete au depot d'apres le referentiel (FRAIS_DOSSIER_DRRRS, cle
     * IMPLANTATION), et un dossier instruit garde celui qui lui a ete reclame
     * meme si le referentiel change ensuite.
     */
    @Column(name = "frais_dossier", precision = 12, scale = 2)
    private BigDecimal fraisDossier;

    /**
     * Redevance d'implantation retenue, en FCFA : 500 000 a l'annexe 1,
     * « payable une seule fois lors de la delivrance de l'autorisation ».
     *
     * Arretee au depot d'apres le referentiel (REDEVANCE_DRRRS, cle IMPLANTATION)
     * et conservee, comme les frais d'etude. Facturee avec eux sur la fiche de
     * facturation et l'ordre de recette (decision du 22/10/2026) : l'ordre de
     * recette precede la signature, l'autorisation n'est delivree qu'une fois
     * tout regle. Les frais de controle annuels de l'annexe, dus chaque annee
     * par station deployee, restent hors du dossier.
     */
    @Column(name = "redevance_implantation", precision = 12, scale = 2)
    private BigDecimal redevanceImplantation;

    @Column(name = "devise_frais")
    private String deviseFrais;

    /**
     * Le motif d'un ajustement des frais de dossier, saisi a l'Etude technique par
     * l'agent habilite (particulier_frais_facturation), comme au Reseau. Vide tant
     * que le montant arrete au depot n'a pas ete modifie.
     */
    @Column(name = "commentaire_frais", columnDefinition = "text")
    private String commentaireFrais;

    // ------------------------------------------------------------------
    // Client et Applicant : la FK est portee par la table enfant, comme
    // pour Homologation et Asi. Cette entite n'ajoute donc aucune colonne.
    // ------------------------------------------------------------------

    @OneToOne(mappedBy = "demandeImplantation", fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE}, orphanRemoval = true)
    private Client client;

    /**
     * LA personne physique du dossier : le demandeur.
     *
     * MOITIE D'UNE PAIRE avec `Client` -- la structure d'un cote, la personne
     * qui agit pour elle de l'autre. C'est ainsi qu'ASI emploie ses deux tables
     * partagees, dans une seule rubrique « Demandeur ».
     *
     * UN-A-UN : le dossier n'a qu'une personne, et pas de tiers.
     *
     * Le nom et les prenoms s'y fondent dans `applicantName`, comme chez ASI :
     * les tables partagees n'ont pas de champ de prenom, et c'est le contrat que
     * le front suit deja pour le demandeur.
     */
    @OneToOne(mappedBy = "demandeImplantation", fetch = FetchType.LAZY,
              cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE}, orphanRemoval = true)
    private Applicant applicant;

    /**
     * LA station du dossier. Une autorisation d'implantation en vise une seule.
     *
     * La cle etrangere reste portee par l'enfant (station.demande_implantation_id),
     * exactement comme Client et Applicant ci-dessus : passer de @OneToMany a
     * @OneToOne(mappedBy=...) ne change donc aucune colonne.
     */
    @OneToOne(mappedBy = "demandeImplantation", fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE}, orphanRemoval = true)
    private Station station;

    // ------------------------------------------------------------------
    // workflow / ACL  (le circuit BPMN ecrit dans ces colonnes)
    // ------------------------------------------------------------------

    @Column(name = "id_post_attachments")
    private String idsPostAttachments;

    @Column(name = "label_post_attachments")
    private String labelsPostAttachments;

    @Column(name = "label_missing_post_attachments")
    private String labelsMissingPostAttachments;

    @Column(name = "signataire")
    private String signataire;

    @Column(name = "signataire_kc_id")
    private String signataireKcId;

    @Column(name = "wf_process_id")
    private String wfProcessID;

    @Column(name = "class_id")
    private Long classId;

    @Column(name = "activity_name")
    private String activityName;

    @Column(name = "assignee")
    private String assignee;

    @Column(name = "traited_by")
    private String traitedBy;

    @Column(name = "sid_trated_by")
    private String sidTraitedBy;

    @Column(name = "end_process")
    private Boolean endProcess = false;

    @Column(name = "state")
    private String state;

    @Column(name = "number_of_attachments")
    private Long numberOfattachments = 0L;

    @Column(name = "step")
    private Long step;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "acl_object_identity_id")
    private AclObjectIdentity aclObjectIdentity;

    /** Couvre aussi les cascades : une Station creee via le dossier parent passe ici. */
    @PrePersist
    public void generateUuid() {
        if (uuid == null) {
            uuid = UUID.randomUUID();
        }
    }
}
