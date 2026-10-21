package picosoft.biz.arcep.domain.ussd;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CacheConcurrencyStrategy;
import picosoft.biz.arcep.domain.ussd.enumeration.StatutCodeUssd;

import javax.persistence.*;
import java.io.Serializable;
import java.time.ZonedDateTime;

/**
 * Le registre des codes USSD attribues par l'ARCEP, operateur par operateur.
 *
 * DISTINCT DES DEMANDES : une demande est une operation administrative ; le registre
 * garde les codes reellement attribues, quel que soit le nombre de demandes d'un
 * operateur. Un code y entre a la CLOTURE du dossier (derniere signature), depuis
 * les codes a attribuer saisis a l'Etude technique ; seul le Chef Centre en change
 * ensuite le statut, avec un motif.
 *
 * L'operateur et le dossier sont recopies, pas lies : le registre doit survivre a la
 * suppression ou a la reprise d'un dossier, et recevoir un jour les codes attribues
 * avant l'application.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "registre_code_ussd", schema = "drrrs")
@org.hibernate.annotations.Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class RegistreCodeUssd implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code")
    private String code;

    @Column(name = "format")
    private String format;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut")
    private StatutCodeUssd statut;

    /** L'operateur beneficiaire : raison sociale (ou nom), et registre de commerce s'il est connu. */
    @Column(name = "operateur")
    private String operateur;

    @Column(name = "operateur_rccm")
    private String operateurRccm;

    /** Le dossier d'origine. */
    @Column(name = "demande_id")
    private Long demandeId;

    @Column(name = "reference_dossier")
    private String referenceDossier;

    @Column(name = "date_attribution")
    private ZonedDateTime dateAttribution;

    /** Le service propose sur le code, tel que le dossier le decrit. */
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
