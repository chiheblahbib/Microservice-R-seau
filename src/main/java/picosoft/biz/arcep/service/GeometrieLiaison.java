package picosoft.biz.arcep.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Le controle du trace d'une liaison (LiaisonReseau.geometrie) : un tableau JSON de points
 * de passage [[lat, lon], ...] en WGS84. Vide ou absent : ligne directe.
 *
 * L'editeur cartographique n'ecrit que cette forme, mais le champ arrive du navigateur : sans
 * ce controle, un texte quelconque serait enregistre, puis exporte dans les fichiers SIG.
 */
final class GeometrieLiaison {

    /** Bien au-dela d'un trace reel : seulement pour refuser un champ demesure. */
    static final int POINTS_MAX = 500;

    private static final ObjectMapper JSON = new ObjectMapper();

    private GeometrieLiaison() {
    }

    /** Pourquoi ce trace est refuse, ou null s'il est valide. */
    static String motifInvalide(String geometrie) {
        if (geometrie == null || geometrie.isBlank()) {
            return null;
        }
        JsonNode points;
        try {
            points = JSON.readTree(geometrie);
        } catch (JsonProcessingException e) {
            return "le trace n'est pas un JSON lisible";
        }
        if (points == null || !points.isArray()) {
            return "le trace doit etre une liste de points [latitude, longitude]";
        }
        if (points.size() > POINTS_MAX) {
            return "le trace compte plus de " + POINTS_MAX + " points de passage";
        }
        for (int i = 0; i < points.size(); i++) {
            JsonNode p = points.get(i);
            if (!p.isArray() || p.size() != 2 || !p.get(0).isNumber() || !p.get(1).isNumber()) {
                return "le point de passage n" + (i + 1) + " doit etre [latitude, longitude]";
            }
            double lat = p.get(0).asDouble();
            double lon = p.get(1).asDouble();
            if (Math.abs(lat) > 90 || Math.abs(lon) > 180) {
                return "le point de passage n" + (i + 1) + " est hors des bornes (latitude 90, longitude 180)";
            }
        }
        return null;
    }
}
