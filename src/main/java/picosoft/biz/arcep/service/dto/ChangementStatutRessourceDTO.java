package picosoft.biz.arcep.service.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.shared.enumeration.StatutRessourceNumerotation;

import java.io.Serializable;

/** Le corps d'un changement de statut au registre de numerotation : le statut et son motif. */
@Getter
@Setter
@NoArgsConstructor
public class ChangementStatutRessourceDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private StatutRessourceNumerotation statut;
    private String motif;
}
