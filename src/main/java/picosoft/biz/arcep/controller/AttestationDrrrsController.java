package picosoft.biz.arcep.controller;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import java.util.*;

/**
 * Les references des certificats (autorisations) de dossiers DRRRS, pour la
 * colonne « Certificat » du suivi.
 *
 * Les listes /mine ne portent pas les attestations -- seule la lecture complete
 * d'un dossier les rend --, et lire chaque dossier un par un ferait une requete
 * par ligne. Ici, une requete par type : l'ecran envoie les identifiants qu'il
 * affiche deja, on ne rend que leurs references, rien d'un dossier qu'il ne voit
 * pas.
 */
@RestController
@RequestMapping("/api")
public class AttestationDrrrsController {

    /**
     * La colonne de homologation.attestation par type (module du front). Liste
     * blanche : le nom de colonne entre dans le SQL, il ne vient jamais de la requete.
     * L'implantation est autorisee par station : on remonte au dossier par la station.
     */
    private static final Map<String, String> COLONNES = Map.ofEntries(
        Map.entry("reseau", "a.demande_reseau_id"),
        Map.entry("implantation", "st.demande_implantation_id"),
        Map.entry("installateur", "a.demande_installateur_id"),
        Map.entry("aeronef", "a.demande_aeronef_id"),
        Map.entry("navire", "a.demande_navire_id"),
        Map.entry("declaratif", "a.demande_declaratif_id"),
        Map.entry("ussd", "a.demande_ussd_id"),
        Map.entry("mmsi", "a.demande_mmsi_id"),
        Map.entry("pq", "a.demande_pq_id"),
        Map.entry("numerocourt", "a.demande_numerocourt_id"),
        Map.entry("numerocourturgence", "a.demande_numerocourturgence_id"),
        Map.entry("ispc", "a.demande_ispc_id")
    );

    @PersistenceContext
    private EntityManager em;

    /**
     * La reference du dernier certificat de chaque dossier demande :
     * { "12": "0089-26-10-2026", ... }. Un dossier sans certificat est absent.
     */
    @GetMapping("/attestations-drrrs")
    @Transactional(readOnly = true)
    public Map<Long, String> references(@RequestParam("module") String module,
                                        @RequestParam("ids") List<Long> ids) {
        String colonne = COLONNES.get(module);
        if (colonne == null || ids == null || ids.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> demandes = ids.size() > 500 ? ids.subList(0, 500) : ids;
        @SuppressWarnings("unchecked")
        List<Object[]> lignes = em.createNativeQuery(
                "select " + colonne + ", a.reference from homologation.attestation a"
                + " left join drrrs.station st on st.id = a.station_id"
                + " where " + colonne + " in (:ids) and a.reference is not null"
                + " order by a.id")
            .setParameter("ids", demandes)
            .getResultList();
        // Trie par id croissant : le dernier certificat d'un dossier l'emporte.
        Map<Long, String> resultat = new LinkedHashMap<>();
        for (Object[] l : lignes) {
            resultat.put(((Number) l[0]).longValue(), String.valueOf(l[1]));
        }
        return resultat;
    }
}
