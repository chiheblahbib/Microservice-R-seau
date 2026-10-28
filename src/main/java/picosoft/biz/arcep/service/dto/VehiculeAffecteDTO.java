package picosoft.biz.arcep.service.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import javax.validation.constraints.Size;
import java.io.Serializable;

/** Voir l'entite {@link picosoft.biz.arcep.domain.installateur.VehiculeAffecte}. */
@Getter
@Setter
@NoArgsConstructor
public class VehiculeAffecteDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    @Size(max = 255)
    private String typeVehicule;

    @Size(max = 255)
    private String marque;

    @Size(max = 255)
    private String modele;

    private Integer annee;

    @Size(max = 255)
    private String immatriculation;

    private Long demandeInstallateurId;
}
