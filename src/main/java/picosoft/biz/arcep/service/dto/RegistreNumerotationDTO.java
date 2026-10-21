package picosoft.biz.arcep.service.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.shared.enumeration.StatutRessourceNumerotation;
import picosoft.biz.arcep.domain.shared.enumeration.TypeRessourceNumerotation;

import java.io.Serializable;
import java.time.ZonedDateTime;

/** Une ligne du registre des ressources de numerotation attribuees. */
@Getter
@Setter
@NoArgsConstructor
public class RegistreNumerotationDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private TypeRessourceNumerotation typeRessource;
    private String code;
    private String format;
    private StatutRessourceNumerotation statut;
    private String operateur;
    private String operateurRccm;
    private Long demandeId;
    private String referenceDossier;
    private ZonedDateTime dateAttribution;
    private String service;
    private String motifStatut;
    private ZonedDateTime dateStatut;
    private String statutModifiePar;
}
