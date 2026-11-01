package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.reseau.enumeration.*;

import java.io.Serializable;

/** Une liaison entre deux sites, decrite par ses caracteristiques radio. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LiaisonReseauDTO implements Serializable {

    /**
     * Fige a la valeur calculee AVANT l'ajout de `geometrie` : Flowable garde le
     * dossier serialise (DemandeReseauOutputDTO, liaisons comprises) ; sans elle,
     * le nouveau champ changerait l'identifiant et les circuits en cours ne se
     * reliraient plus.
     */
    private static final long serialVersionUID = 5370645802839841300L;

    private Long id;

    private NatureLiaison nature;

    private String precisionAutre;

    private String bandeFrequences;

    private Double debitEmission;
    private Double debitReception;
    private Integer nombreBonds;
    /** Points de passage en JSON [[lat, lon], ...] ; vide : ligne directe (voir LiaisonReseau). */
    private String geometrie;

    private Long siteOrigineId;
    private Long siteExtremiteId;

    private Long demandeReseauId;
}
