package picosoft.biz.arcep.service.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.ussd.enumeration.StatutCodeUssd;

import java.io.Serializable;

/** Le corps d'un changement de statut au registre des codes USSD : le statut et son motif. */
@Getter
@Setter
@NoArgsConstructor
public class ChangementStatutCodeUssdDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private StatutCodeUssd statut;
    private String motif;
}
