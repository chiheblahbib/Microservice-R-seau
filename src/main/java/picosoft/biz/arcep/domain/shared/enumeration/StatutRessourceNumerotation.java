package picosoft.biz.arcep.domain.shared.enumeration;

/**
 * Statut d'une ressource du registre de numerotation.
 *
 * ATTRIBUE a l'entree au registre (cloture du dossier) ; le Directeur DRRRS le fait
 * ensuite evoluer, avec un motif. Une ressource RETIREE peut etre attribuee de nouveau.
 */
public enum StatutRessourceNumerotation {
    ATTRIBUE,
    ACTIF,
    SUSPENDU,
    RETIRE
}
