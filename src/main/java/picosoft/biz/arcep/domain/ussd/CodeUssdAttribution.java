package picosoft.biz.arcep.domain.ussd;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CacheConcurrencyStrategy;

import javax.persistence.*;
import java.io.Serializable;

/**
 * Un code USSD que l'ARCEP attribue, saisi par le technicien a l'Etude technique.
 *
 * DISTINCT DES CODES SOLLICITES : le technicien peut attribuer moins, plus ou d'autres
 * codes que ceux demandes. C'est cette liste que le rapport et la decision impriment,
 * et qu'a la cloture du dossier le registre des codes attribues reprend
 * (RegistreCodeUssdService.inscrireAttributions). Elle ne s'ecrit qu'a l'Etude
 * technique : le Chef Centre la voit a la validation du rapport, la signature la rend
 * officielle, personne d'autre ne la modifie.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "code_ussd_attribution", schema = "drrrs")
@org.hibernate.annotations.Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class CodeUssdAttribution implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Le format du code, texte libre (« *1XX# »...). */
    @Column(name = "format")
    private String format;

    /** Le code attribue : *124#, *4*2#... */
    @Column(name = "code")
    private String code;

    /** L'ordre de la ligne dans le tableau du technicien. */
    @Column(name = "rang")
    private Integer rang;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "demande_ussd_id")
    private DemandeUssd demandeUssd;
}
