package picosoft.biz.arcep.configuration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Le demandeur qui depose en ligne (decision du 09/11/2026) n'entre dans le back DRRRS que par
 * ses propres dossiers : ses listes filtrees par l'ACL (/mine, sans `uuid`), la lecture d'un
 * dossier (que les services soumettent au kernel), ses soumissions et ses brouillons (dont il doit
 * etre l'auteur). Le back a ete ecrit pour les seuls agents : ses points d'entree internes lui sont
 * fermes ici, en un seul endroit -- listes completes, suivi d'un autre employe, ecriture REST
 * directe, marque d'etape, sous-objets d'un dossier, registre, referentiels, initialisations.
 * Des demandes de complement, il ne garde que les siennes : les lire, y repondre, soumettre sa
 * reponse ; il n'en cree, n'en modifie et n'en efface aucune.
 *
 * Le demandeur : voir DemandeurEnLigne.
 */
@Component
public class AccesDemandeurInterceptor implements HandlerInterceptor {

    private final Logger log = LoggerFactory.getLogger(AccesDemandeurInterceptor.class);

    private static final String DOSSIERS =
            "(reseaux|implantations|installateurs|aeronefs|navires|declaratifs|ussds|mmsis|pqs"
            + "|numerocourts|numerocourturgences|ispcs)";
    private static final String LISTES =
            "(Reseaux|Implantations|Installateurs|Aeronefs|Navires|Declaratifs|Ussds|Mmsis|Pqs"
            + "|NumeroCourts|NumeroCourtUrgences|Ispcs)";

    /** Les points d'entree internes, quelle que soit la methode. */
    private static final List<Pattern> INTERNES = List.of(
            // les listes completes et leur total, et l'ecriture REST directe (POST, PUT, DELETE)
            Pattern.compile("/api/demande-" + DOSSIERS + "(/count)?"),
            // les sous-objets d'un dossier (stations, ressources attribuees ailleurs)
            Pattern.compile("/api/demande-" + DOSSIERS + "/\\d+/.+"),
            // les listes par employe
            Pattern.compile("/api/findAllDemande" + LISTES + "(Encours)?(/count)?"),
            // la marque d'etape de l'affectation
            Pattern.compile("/api/updateStepDemande[A-Za-z]+"),
            // le suivi interne
            Pattern.compile("/api/attestations-drrrs"),
            Pattern.compile("/api/workflow/delais"),
            // le registre, les referentiels et les sous-objets en direct
            Pattern.compile("/api/registre-numerotation(/.*)?"),
            Pattern.compile("/api/ref-tarifs(/.*)?"),
            Pattern.compile("/api/(frequences|site-implantations|stations)(/.*)?"),
            Pattern.compile("/api/station/.*"),
            // les initialisations du kernel
            Pattern.compile("/api/init[A-Za-z]+"),
            // les demandes de complement : toutes, celles d'un dossier, en creer une
            Pattern.compile("/api/demande-complements(/asi/\\d+)?"),
            Pattern.compile("/api/(saveDraft|firstSubmit)DemandeComplement"));

    /** Un dossier, ou une demande de complement : la lecture reste ouverte (le service la soumet au kernel). */
    private static final Pattern UN_DOSSIER = Pattern.compile("/api/demande-" + DOSSIERS + "/\\d+");
    private static final Pattern UNE_DEMANDE_DE_COMPLEMENT = Pattern.compile("/api/demande-complements/\\d+");

    /** Les reponses aux complements : la liste de toutes est interne ; creer la sienne reste ouvert. */
    private static final Pattern LES_REPONSES = Pattern.compile("/api/reponse-demande-complements");
    /** Une reponse : la lire et la modifier sont controles par le controleur ; l'effacer est interne. */
    private static final Pattern UNE_REPONSE = Pattern.compile("/api/reponse-demande-complements/\\d+");

    /** Ses listes, mais pas celles d'un autre employe (`uuid`, « Suivi de performance »). */
    private static final Pattern MES_LISTES = Pattern.compile("/api/demande-" + DOSSIERS + "/mine(/count)?");

    private final DemandeurEnLigne demandeurEnLigne;

    public AccesDemandeurInterceptor(DemandeurEnLigne demandeurEnLigne) {
        this.demandeurEnLigne = demandeurEnLigne;
    }

    @Override
    public boolean preHandle(HttpServletRequest requete, HttpServletResponse reponse, Object handler) throws IOException {
        String chemin = requete.getRequestURI().substring(requete.getContextPath().length());
        if (chemin.length() > 1 && chemin.endsWith("/")) {
            chemin = chemin.substring(0, chemin.length() - 1);
        }
        if (!estInterne(chemin, requete.getMethod(), requete.getParameter("uuid") != null)
                || !demandeurEnLigne.estDemandeur()) {
            return true;
        }
        log.warn("Point d'entree interne refuse au demandeur : {} {}", requete.getMethod(), chemin);
        reponse.sendError(HttpServletResponse.SC_FORBIDDEN, "Reserve aux agents DRRRS");
        return false;
    }

    static boolean estInterne(String chemin, String methode, boolean avecUuid) {
        boolean lecture = "GET".equalsIgnoreCase(methode);
        if (MES_LISTES.matcher(chemin).matches()) {
            return avecUuid;
        }
        if (UN_DOSSIER.matcher(chemin).matches() || UNE_DEMANDE_DE_COMPLEMENT.matcher(chemin).matches()) {
            return !lecture;
        }
        if (LES_REPONSES.matcher(chemin).matches()) {
            return lecture;
        }
        if (UNE_REPONSE.matcher(chemin).matches()) {
            return "DELETE".equalsIgnoreCase(methode);
        }
        return INTERNES.stream().anyMatch(p -> p.matcher(chemin).matches());
    }
}
