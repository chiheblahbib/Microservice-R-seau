package picosoft.biz.arcep.domain.shared;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import picosoft.biz.arcep.domain.shared.enumeration.StatutRessourceNumerotation;
import picosoft.biz.arcep.domain.shared.enumeration.TypeRessourceNumerotation;

import javax.persistence.*;
import java.io.Serializable;
import java.time.ZonedDateTime;

/**
 * Le registre des ressources de numerotation attribuees par l'ARCEP : codes USSD, MMSI,
 * blocs PQ, numeros courts (ordinaires et d'urgence), codes ISPC.
 *
 * DISTINCT DES DEMANDES : une demande est une operation administrative ; le registre
 * garde les ressources reellement attribuees, operateur par operateur. Une ressource y
 * entre a la CLOTURE du dossier (derniere signature), depuis ce que le technicien a
 * attribue a l'Etude technique ; seul le Directeur DRRRS en change ensuite le statut, avec
 * un motif (decisions du 21/10/2026).
 *
 * L'operateur et le dossier sont recopies, pas lies : le registre doit survivre a la
 * suppression ou a la reprise d'un dossier, et recevoir un jour les ressources
 * attribuees avant l'application. Le dossier se reconnait a (typeRessource, demandeId) :
 * chaque type a sa propre table de dossiers, donc ses propres identifiants.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "registre_numerotation", schema = "drrrs")
@org.hibernate.annotations.Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class RegistreNumerotation implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_ressource")
    private TypeRessourceNumerotation typeRessource;

    /** La ressource attribuee : *124#, 626123456, 062, 1414, 6-024-1... */
    @Column(name = "code")
    private String code;

    /** Le format, quand le type en a un (codes USSD). */
    @Column(name = "format")
    private String format;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut")
    private StatutRessourceNumerotation statut;

    /** L'operateur beneficiaire : raison sociale (ou nom), et registre de commerce s'il est connu. */
    @Column(name = "operateur")
    private String operateur;

    @Column(name = "operateur_rccm")
    private String operateurRccm;

    /** Le dossier d'origine, dans la table de son type. */
    @Column(name = "demande_id")
    private Long demandeId;

    @Column(name = "reference_dossier")
    private String referenceDossier;

    @Column(name = "date_attribution")
    private ZonedDateTime dateAttribution;

    /** Ce a quoi sert la ressource, tel que le dossier le decrit (service, mobile, semaphore...). */
    @Column(name = "service", columnDefinition = "text")
    private String service;

    /** Le dernier changement de statut : motif, date, auteur. */
    @Column(name = "motif_statut", columnDefinition = "text")
    private String motifStatut;

    @Column(name = "date_statut")
    private ZonedDateTime dateStatut;

    @Column(name = "statut_modifie_par")
    private String statutModifiePar;
}
