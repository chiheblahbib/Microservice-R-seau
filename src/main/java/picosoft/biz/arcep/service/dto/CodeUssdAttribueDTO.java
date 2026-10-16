package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/**
 * Un code USSD deja attribue par l'ARCEP, et le dossier qui le porte.
 *
 * Sert a l'Etude technique : avant d'attribuer un code, le technicien voit s'il
 * figure deja sur un autre dossier. L'etape et la fin du circuit disent si ce
 * dossier a abouti -- un dossier rejete apres l'etude garde son code attribue
 * sans l'avoir recu, d'ou une information et non un refus.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CodeUssdAttribueDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String code;
    private Long demandeId;
    private String reference;
    private String activityName;
    private Boolean endProcess;
}
