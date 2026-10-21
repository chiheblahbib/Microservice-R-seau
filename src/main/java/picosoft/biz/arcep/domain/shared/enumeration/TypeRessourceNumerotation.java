package picosoft.biz.arcep.domain.shared.enumeration;

/**
 * Les ressources de numerotation que l'ARCEP attribue, une par type de dossier
 * Numerotation. Le registre (RegistreNumerotation) les tient toutes, par type.
 */
public enum TypeRessourceNumerotation {
    /** Code USSD (DemandeUssd, attributions). */
    CODE_USSD,
    /** Numero MMSI d'une station (DemandeMmsi, mmsiAttribue). */
    MMSI,
    /** Bloc de numeros PQ (DemandePq, attributions). */
    BLOC_PQ,
    /** Numero court (DemandeNumeroCourt, numeroAttribue). */
    NUMERO_COURT,
    /** Numero court des services d'urgence (DemandeNumeroCourtUrgence, numeroAttribue). */
    NUMERO_COURT_URGENCE,
    /** Code de point semaphore international (DemandeIspc, codeIspcAttribue). */
    CODE_ISPC
}
