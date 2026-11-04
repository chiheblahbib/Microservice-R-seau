package picosoft.biz.arcep.domain.pq;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CacheConcurrencyStrategy;

import javax.persistence.*;
import java.io.Serializable;

/**
 * Un bloc BPQ que l'ARCEP attribue, saisi par le technicien a l'Etude technique.
 *
 * DISTINCT DES BLOCS SOLLICITES (decision du 21/10/2026, comme les codes USSD) : le
 * technicien peut attribuer moins, plus ou d'autres blocs que ceux demandes. C'est cette
 * liste que le rapport et la decision impriment, et qu'a la cloture du dossier le
 * registre de numerotation reprend (RegistreNumerotationService.inscrire). Elle ne
 * s'ecrit qu'a l'Etude technique : le Directeur DRRRS la voit a la validation du traitement, la
 * signature la rend officielle, personne d'autre ne la modifie.
 *
 * Le bloc reste une CHAINE, comme BlocNumeros : « 062 » et « 62 » ne sont pas le meme.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "bloc_attribution", schema = "drrrs")
@org.hibernate.annotations.Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class BlocAttribution implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Le BPQ attribue : 062, 063... */
    @Column(name = "bloc")
    private String bloc;

    /** L'ordre de la ligne dans le tableau du technicien. */
    @Column(name = "rang")
    private Integer rang;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "demande_pq_id")
    private DemandePq demandePq;
}
