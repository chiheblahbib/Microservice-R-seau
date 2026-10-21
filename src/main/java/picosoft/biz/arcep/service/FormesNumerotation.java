package picosoft.biz.arcep.service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * La forme des ressources de numerotation, controlee par les services de dossier.
 *
 * Decision du 21/10/2026 : ces controles sont BLOQUANTS a l'Etude technique, ou la
 * ressource s'attribue -- le serveur refuse une forme invalide, comme pour les codes USSD
 * (DemandeUssdService.SYNTAXE_USSD). Le front rappelle les memes regles a la saisie.
 */
public final class FormesNumerotation {

    private FormesNumerotation() {
    }

    /** MMSI : neuf chiffres (UIT-R M.585). */
    private static final Pattern MMSI = Pattern.compile("^[0-9]{9}$");

    /**
     * Code ISPC : zone (0 a 7), reseau (0 a 255), point (0 a 7), note z-uuu-v comme dans la
     * liste de l'UIT (UIT-T Q.708), par exemple 6-024-1.
     */
    private static final Pattern ISPC = Pattern.compile("^([0-7])-([0-9]{1,3})-([0-7])$");

    /** Numero court, numero d'urgence, bloc de numeros : des chiffres seulement. */
    private static final Pattern CHIFFRES = Pattern.compile("^[0-9]+$");

    /** La valeur sans ses espaces (« 626 123 456 » devient « 626123456 ») ; null s'il ne reste rien. */
    public static String sansEspaces(String v) {
        if (v == null) {
            return null;
        }
        String net = v.replaceAll("\\s+", "");
        return net.isEmpty() ? null : net;
    }

    public static boolean estMmsi(String v) {
        return v != null && MMSI.matcher(v).matches();
    }

    public static boolean estCodeIspc(String v) {
        if (v == null) {
            return false;
        }
        Matcher m = ISPC.matcher(v);
        return m.matches() && Integer.parseInt(m.group(2)) <= 255;
    }

    public static boolean estChiffres(String v) {
        return v != null && CHIFFRES.matcher(v).matches();
    }

    public static final String FORME_MMSI = "neuf chiffres";
    public static final String FORME_ISPC = "z-uuu-v, par exemple 6-024-1 (zone 0 a 7, reseau 0 a 255, point 0 a 7)";
    public static final String FORME_CHIFFRES = "des chiffres seulement";
}
