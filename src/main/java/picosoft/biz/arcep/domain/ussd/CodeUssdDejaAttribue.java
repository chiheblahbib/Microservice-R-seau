package picosoft.biz.arcep.domain.ussd;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CacheConcurrencyStrategy;

import javax.persistence.*;
import java.io.Serializable;

/**
 * Un code USSD que l'operateur detient deja, rubrique 4 (le bilan de l'existant).
 *
 * Declare code par code, avec son usage : les compteurs de la rubrique -- codes deja
 * attribues, en cours d'utilisation, taux d'utilisation -- s'en deduisent au lieu
 * d'etre saisis a part (voir DemandeUssdService.codesDetenusDuServeur).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "code_ussd_deja_attribue", schema = "drrrs")
@org.hibernate.annotations.Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class CodeUssdDejaAttribue implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Le code tel que l'operateur l'ecrit : *150#, *155*1#... */
    @Column(name = "code")
    private String code;

    /** Le code est-il exploite aujourd'hui ? */
    @Column(name = "en_utilisation")
    private Boolean enUtilisation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "demande_ussd_id")
    private DemandeUssd demandeUssd;
}
