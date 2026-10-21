package picosoft.biz.arcep.service.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/** Un bloc BPQ que l'ARCEP attribue, saisi a l'Etude technique. */
@Getter
@Setter
@NoArgsConstructor
public class BlocAttributionDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    /** Chaine : le zero de tete fait partie du bloc. */
    private String bloc;

    /** Ordre de la ligne dans le tableau du technicien. */
    private Integer rang;

    private Long demandePqId;
}
