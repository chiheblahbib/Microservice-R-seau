package picosoft.biz.arcep.service.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/** Un code USSD que l'operateur detient deja, rubrique 4. */
@Getter
@Setter
@NoArgsConstructor
public class CodeUssdDejaAttribueDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** Chaine : l'etoile et le diese font partie du code. */
    private String code;

    /** Le code est-il exploite aujourd'hui ? */
    private Boolean enUtilisation;

    private Long demandeUssdId;
}
