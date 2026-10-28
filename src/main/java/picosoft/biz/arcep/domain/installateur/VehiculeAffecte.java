package picosoft.biz.arcep.domain.installateur;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CacheConcurrencyStrategy;

import javax.persistence.*;
import java.io.Serializable;

/**
 * Un vehicule affecte a l'activite, rubrique 7-1 : son identification.
 *
 * Le formulaire papier n'ouvre qu'un intitule (« 7-1 VEHICULE ») ; l'ecran
 * demande de quoi reconnaitre chaque vehicule. Le texte `vehicules` du dossier
 * en reste le resume lisible, celui que les modeles Jasper impriment.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "vehicule_affecte", schema = "drrrs")
@org.hibernate.annotations.Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
public class VehiculeAffecte implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Pick-up, camionnette, fourgon... : texte libre. */
    @Column(name = "type_vehicule")
    private String typeVehicule;

    @Column(name = "marque")
    private String marque;

    @Column(name = "modele")
    private String modele;

    /** Annee de mise en circulation. */
    @Column(name = "annee")
    private Integer annee;

    @Column(name = "immatriculation")
    private String immatriculation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "demande_installateur_id")
    private DemandeInstallateur demandeInstallateur;
}
