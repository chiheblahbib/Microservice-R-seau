package picosoft.biz.arcep.service.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import picosoft.biz.arcep.domain.ussd.enumeration.StatutCodeUssd;

import java.io.Serializable;
import java.time.ZonedDateTime;

/** Une ligne du registre des codes USSD attribues. */
@Getter
@Setter
@NoArgsConstructor
public class RegistreCodeUssdDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private String code;
    private String format;
    private StatutCodeUssd statut;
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
