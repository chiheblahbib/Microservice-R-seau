package picosoft.biz.arcep.configuration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * Le demandeur en ligne n'entre dans le back DRRRS que par ses propres dossiers : les points
 * d'entree internes lui repondent 403, les agents gardent tout.
 */
class AccesDemandeurInterceptorTest {

    private DemandeurEnLigne demandeurEnLigne;
    private AccesDemandeurInterceptor intercepteur;

    @BeforeEach
    void preparer() {
        demandeurEnLigne = mock(DemandeurEnLigne.class);
        intercepteur = new AccesDemandeurInterceptor(demandeurEnLigne);
    }

    /** Vrai si la requete passe ; sinon la reponse doit etre un 403. */
    private boolean passe(String methode, String chemin, String uuid) throws Exception {
        MockHttpServletRequest requete = new MockHttpServletRequest(methode, chemin);
        if (uuid != null) {
            requete.setParameter("uuid", uuid);
        }
        MockHttpServletResponse reponse = new MockHttpServletResponse();
        boolean passe = intercepteur.preHandle(requete, reponse, new Object());
        if (!passe) {
            assertThat(reponse.getStatus()).isEqualTo(403);
        }
        return passe;
    }

    private boolean passe(String methode, String chemin) throws Exception {
        return passe(methode, chemin, null);
    }

    @Nested
    @DisplayName("pour le demandeur en ligne")
    class PourLeDemandeur {

        @BeforeEach
        void demandeur() {
            lenient().when(demandeurEnLigne.estDemandeur()).thenReturn(true);
        }

        @Test
        @DisplayName("ouvre ses propres listes, mais pas celles d'un autre employe")
        void sesListes() throws Exception {
            assertThat(passe("GET", "/api/demande-reseaux/mine")).isTrue();
            assertThat(passe("GET", "/api/demande-reseaux/mine/count")).isTrue();
            assertThat(passe("GET", "/api/demande-reseaux/mine", "autre-employe")).isFalse();
        }

        @Test
        @DisplayName("ferme les listes completes et l'ecriture REST directe")
        void listesCompletes() throws Exception {
            assertThat(passe("GET", "/api/demande-reseaux")).isFalse();
            assertThat(passe("GET", "/api/demande-reseaux/")).isFalse();
            assertThat(passe("GET", "/api/findAllDemandeReseauxEncours")).isFalse();
            assertThat(passe("POST", "/api/demande-ussds")).isFalse();
        }

        @Test
        @DisplayName("laisse lire un dossier, mais pas le modifier ni l'effacer directement")
        void unDossier() throws Exception {
            assertThat(passe("GET", "/api/demande-reseaux/12")).isTrue();
            assertThat(passe("PUT", "/api/demande-reseaux/12")).isFalse();
            assertThat(passe("DELETE", "/api/demande-reseaux/12")).isFalse();
            assertThat(passe("GET", "/api/demande-reseaux/12/stations")).isFalse();
        }

        @Test
        @DisplayName("ferme le registre, les referentiels et les points d'entree d'initialisation")
        void internes() throws Exception {
            assertThat(passe("GET", "/api/registre-numerotation")).isFalse();
            assertThat(passe("GET", "/api/ref-tarifs")).isFalse();
            assertThat(passe("POST", "/api/initClassReseau")).isFalse();
            assertThat(passe("GET", "/api/workflow/delais")).isFalse();
        }

        @Test
        @DisplayName("ne garde des complements que ceux qui le concernent")
        void complements() throws Exception {
            assertThat(passe("GET", "/api/demande-complements/5")).isTrue();
            assertThat(passe("GET", "/api/demande-complements")).isFalse();
            assertThat(passe("POST", "/api/firstSubmitDemandeComplement")).isFalse();
            assertThat(passe("POST", "/api/reponse-demande-complements")).isTrue();
            assertThat(passe("GET", "/api/reponse-demande-complements")).isFalse();
            assertThat(passe("DELETE", "/api/reponse-demande-complements/5")).isFalse();
        }
    }

    @Nested
    @DisplayName("pour un agent de la DRRRS")
    class PourUnAgent {

        @BeforeEach
        void agent() {
            lenient().when(demandeurEnLigne.estDemandeur()).thenReturn(false);
        }

        @Test
        @DisplayName("laisse passer les points d'entree internes")
        void toutPasse() throws Exception {
            assertThat(passe("GET", "/api/demande-reseaux")).isTrue();
            assertThat(passe("GET", "/api/registre-numerotation")).isTrue();
            assertThat(passe("PUT", "/api/demande-reseaux/12")).isTrue();
            assertThat(passe("GET", "/api/demande-reseaux/mine", "autre-employe")).isTrue();
        }
    }
}
