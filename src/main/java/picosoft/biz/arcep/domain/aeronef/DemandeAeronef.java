package picosoft.biz.arcep.domain.aeronef;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;
import picosoft.biz.arcep.configuration.audit.Auditable;
import picosoft.biz.arcep.domain.shared.Applicant;
import picosoft.biz.arcep.domain.drrrs.RapportTechnique;
import picosoft.biz.arcep.domain.aeronef.enumeration.*;
import picosoft.biz.arcep.client.kernel.model.acl.AclObjectIdentity;
import picosoft.biz.arcep.domain.shared.Attestation;
import picosoft.biz.arcep.domain.shared.Client;

import javax.persistence.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Demande d'autorisation d'exploitation d'une station radioelectrique a bord
 * d'un aeronef.
 *
 * Reprend le formulaire de l'ARCEP rubrique par rubrique : operateur (1),
 * representant (2), nature de la demande (3), situation anterieure (4),
 * declaration de la station (5), trafic (6), verifications (7), pieces (8),
 * frais (9), engagement (10).
 *
 *
 * DEUX ACTEURS
 *
 *   - l'OPERATEUR ou EXPLOITANT -> Client, table partagee avec homologation ;
 *   - son REPRESENTANT, une personne physique -> Applicant, table partagee,
 *     reconnaissable a son role REPRESENTANT.
 *
 * Le formulaire n'en demande qu'un seul, a la difference du reseau qui
 * distingue requerant et responsable. Depuis le 09/09/2026 la relation est
 * neanmoins une COLLECTION, comme partout : c'est le role qui distingue, et
 * collection : une collection aurait laisse croire qu'on peut en saisir
 * plusieurs, et il aurait fallu inventer un role pour les distinguer.
 *
 *
 * IMMATRICULATION : UN CHAMP QUE LE FORMULAIRE N'A PAS
 *
 * `immatriculationAeronef` NE FIGURE PAS sur le formulaire papier. Il est
 * ajoute ici parce que sans lui rien n'identifie l'appareil couvert par
 * l'autorisation, alors que les frais sont dus « par aeronef » et que le
 * certificat d'immatriculation de l'ANAC est une piece exigee. A confirmer
 * avec le metier : si l'ARCEP se contente de la piece jointe, le champ peut
 * etre rendu facultatif -- il l'est deja techniquement.
 *
 *
 * LES VERIFICATIONS NE SONT PAS SAISIES PAR LE DEMANDEUR
 *
 * La rubrique 7 est un tableau de controles (date, lieu, visa, observations)
 * que l'ARCEP remplit pendant l'instruction, pas au depot. Elle est modelisee
 * comme les autres, mais l'ecran de saisie ne doit pas la proposer a l'usager.
 *
 *
 * L'ENGAGEMENT SUR L'HONNEUR N'EST PAS SAISI
 *
 * La rubrique figure bien sur l'imprime papier, mais le dossier ne la reprend
 * pas : le circuit trace deja qui a depose et qui a signe -- `approvedBy`, le
 * signataire, la date de depot, puis le rapport technique et l'attestation.
 * Redemander au demandeur de se nommer une fois de plus n'ajoutait aucune
 * information, et donnait quatre champs de plus a remplir.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "demande_aeronef", schema = "drrrs")
@org.hibernate.annotations.Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
@EntityListeners(AuditingEntityListener.class)
public class DemandeAeronef extends Auditable implements Serializable {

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
     * Pose par le front (« soumis »). Chaine et non enumeration, comme chez Asi.
     * Le circuit refait sur processReseau (22/10/2026) ne le teste plus.
     */
    @Column(name = "statut_dossier")
    private String statutDossier;

    /**
     * Pose par le front (« COMMERCE »). Le circuit refait sur processReseau ne le
     * teste plus : tout dossier passe par la signature du President.
     */
    @Column(name = "type_dossier")
    private String typeDossier;

    // ---------------------------- rubrique 3 ----------------------------

    @Enumerated(EnumType.STRING)
    @Column(name = "nature_demande")
    private NatureDemande natureDemande;

    /**
     * L'immatriculation de l'appareil.
     *
     * Absente du formulaire papier -- voir l'en-tete de classe. Facultative
     * tant que le metier n'a pas tranche.
     */
    @Column(name = "immatriculation_aeronef")
    private String immatriculationAeronef;

    // ---------------------------- rubrique 4 ----------------------------

    /**
     * « Possediez-vous auparavant un aeronef equipe de radio ? »
     *
     * Trois etats et non deux : null signifie que la question n'a pas ete
     * repondue, ce qu'un boolean primitif aurait confondu avec « non ».
     */
    @Column(name = "possedait_aeronef_radio")
    private Boolean possedaitAeronefRadio;

    // ---------------------------- rubrique 5 ----------------------------

    /** Restriction de parcours : IFR ou FR. */
    @Enumerated(EnumType.STRING)
    @Column(name = "restriction_parcours")
    private RestrictionParcours restrictionParcours;

    // ---------------------------- rubrique 6 ----------------------------

    /**
     * Type de trafic a ecouler : le formulaire propose trois cases a cocher,
     * cumulables, et non un choix unique.
     */
    @Column(name = "trafic_voix")
    private Boolean traficVoix;

    @Column(name = "trafic_donnees")
    private Boolean traficDonnees;

    @Column(name = "trafic_autres")
    private Boolean traficAutres;

    /** N'a de sens que si traficAutres est coche. */
    @Column(name = "trafic_autres_precision")
    private String traficAutresPrecision;

    /** Nature du trafic : national et international sont cumulables. */
    @Column(name = "trafic_national")
    private Boolean traficNational;

    @Column(name = "trafic_international")
    private Boolean traficInternational;

    /**
     * Reference de l'autorisation precedente, exigee en cas de renouvellement.
     * Le formulaire demande d'en joindre une copie ; on garde ici de quoi la
     * retrouver.
     */
    @Column(name = "reference_autorisation_anterieure")
    private String referenceAutorisationAnterieure;

    /**
     * Conclusion de l'Etude Technique, saisie par le technicien et envoyee avec sa
     * decision « Pour Validation ». Le rapport technique la lit dans `data` : il est
     * produit par l'evenement kernel RapportTechniqueAeronef sur cette transition.
     * Meme champ que DemandeReseau.conclusion et DemandeUssd.conclusion.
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

    // ---------------------------- rubrique 9 ----------------------------

    /**
     * Frais de dossier retenus, en FCFA : « par aeronef, deux cent mille (200 000)
     * francs CFA » a la rubrique 9 du formulaire. Un dossier vise un seul appareil.
     *
     * CONSERVES SUR LE DOSSIER et non recalcules a l'affichage : le bareme
     * evolue, et un dossier instruit l'an dernier doit continuer d'afficher le
     * montant qui lui a ete reclame. La valeur est arretee au depot d'apres le
     * referentiel (FRAIS_DOSSIER_DRRRS, cle AERONEF).
     */
    @Column(name = "frais_dossier", precision = 12, scale = 2)
    private BigDecimal fraisDossier;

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
    // Le titulaire porte la FK, comme Client le fait pour Asi et pour la
    // demande d'implantation : cette entite n'ajoute donc aucune colonne.
    // ------------------------------------------------------------------

    @OneToOne(mappedBy = "demandeAeronef", fetch = FetchType.LAZY,
              cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE}, orphanRemoval = true)
    private Client client;

    /**
     * LA personne physique du dossier : le representant de l'operateur, rubrique 2.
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
    @OneToOne(mappedBy = "demandeAeronef", fetch = FetchType.LAZY,
              cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE}, orphanRemoval = true)
    private Applicant applicant;

    /** Rubrique 5 : le tableau des equipements de bord. */
    @OneToMany(mappedBy = "demandeAeronef", fetch = FetchType.LAZY,
               cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE}, orphanRemoval = true)
    private List<EquipementBord> equipements;

    /**
     * Rubrique 7 : les controles, remplis par l'ARCEP pendant l'instruction.
     * Voir l'en-tete de classe -- l'ecran de depot ne les propose pas.
     */
    @OneToMany(mappedBy = "demandeAeronef", fetch = FetchType.LAZY,
               cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE}, orphanRemoval = true)
    private List<VerificationControle> verifications;

    /**
     * Ancien rapport technique d'instruction (entite partagee RapportTechnique).
     *
     * Le service ne l'ouvre plus : depuis l'alignement sur le Reseau (22/10/2026),
     * le rapport technique est le PDF que produit l'evenement RapportTechniqueAeronef
     * a partir de `conclusion`, comme a l'USSD. La relation est gardee pour les
     * dossiers anterieurs et pour ne pas toucher a l'entite RapportTechnique, que
     * d'autres types emploient.
     */
    @OneToOne(mappedBy = "demandeAeronef", fetch = FetchType.LAZY,
              cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    private RapportTechnique rapportTechnique;

    /**
     * L'autorisation d'exploitation, delivree pour le reseau ENTIER.
     *
     * Une liste, et non une relation un-a-un : le titre peut etre reemis --
     * renouvellement, correction -- et l'historique doit rester lisible. C'est
     * la meme regle que pour l'implantation (decision metier du 27/08/2026),
     * a ceci pres que la cle de regroupement est le dossier et non la station.
     *
     * Pas de REMOVE ni d'orphanRemoval dans la cascade : un titre delivre est
     * un document officiel, il ne disparait pas avec un nettoyage de dossier.
     * La suppression du dossier est d'ailleurs refusee des qu'une autorisation
     * existe -- voir DemandeAeronefService.delete.
     */
    @OneToMany(mappedBy = "demandeAeronef", fetch = FetchType.LAZY,
               cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    private List<Attestation> attestations;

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

    @PrePersist
    public void generateUuid() {
        if (uuid == null) {
            uuid = UUID.randomUUID();
        }
    }
}
