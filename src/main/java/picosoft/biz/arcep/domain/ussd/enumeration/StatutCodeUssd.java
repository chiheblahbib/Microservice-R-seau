package picosoft.biz.arcep.domain.ussd.enumeration;

/**
 * Statut d'un code du registre des codes USSD attribues.
 *
 * ATTRIBUE a l'entree au registre (cloture du dossier) ; le Chef Centre le fait
 * ensuite evoluer, avec un motif. Un code RETIRE peut etre attribue de nouveau.
 */
public enum StatutCodeUssd {
    ATTRIBUE,
    ACTIF,
    SUSPENDU,
    RETIRE
}
