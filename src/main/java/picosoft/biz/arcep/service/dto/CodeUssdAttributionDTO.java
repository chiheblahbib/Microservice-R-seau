package picosoft.biz.arcep.service.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/** Un code USSD que l'ARCEP attribue, saisi a l'Etude technique. */
@Getter
@Setter
@NoArgsConstructor
public class CodeUssdAttributionDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** Format du code, texte libre (« *1XX# »...). */
    private String format;

    /** Chaine : l'etoile et le diese font partie du code. */
    private String code;

    /** Ordre de la ligne dans le tableau du technicien. */
    private Integer rang;

    private Long demandeUssdId;
}
