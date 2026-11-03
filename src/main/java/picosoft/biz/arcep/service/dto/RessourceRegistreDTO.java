package picosoft.biz.arcep.service.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/**
 * Une ressource attribuee avant la plateforme, a inscrire au registre a la main ou par
 * import. Type, statut et date restent des chaines : une valeur illisible d'un fichier
 * doit revenir comme un refus de sa ligne, et non comme un 400 sur toute la requete.
 */
@Getter
@Setter
@NoArgsConstructor
public class RessourceRegistreDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String typeRessource;
    private String code;
    private String format;
    private String operateur;
    private String operateurRccm;
    /** ATTRIBUE par defaut ; ACTIF ou SUSPENDU acceptes. */
    private String statut;
    /** yyyy-MM-dd ou dd/MM/yyyy ; maintenant par defaut. */
    private String dateAttribution;
    /** La decision ou le dossier papier d'origine. */
    private String referenceDossier;
    private String service;
}
