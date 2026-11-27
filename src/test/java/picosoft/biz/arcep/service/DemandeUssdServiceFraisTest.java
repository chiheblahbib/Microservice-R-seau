package picosoft.biz.arcep.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import picosoft.biz.arcep.client.referentiel.ReferentielInterface;
import picosoft.biz.arcep.client.referentiel.model.ParametreDTO;
import picosoft.biz.arcep.client.referentiel.model.ParametresPage;
import picosoft.biz.arcep.service.dto.DemandeUssdInputDTO;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Les frais de dossier USSD, arretes au depot a partir du referentiel (parametre de type
 * FRAIS_DOSSIER_DRRRS, cle USSD) : le montant n'est pose que s'il est absent, et un referentiel
 * muet ou une valeur illisible ne bloque pas le depot. Le referentiel est simule.
 *
 * L'USSD represente ici les types dont les frais viennent du referentiel ; le Reseau, dont le
 * bareme est arrete a l'Etude technique, a ses propres tests (DemandeReseauServiceFacturationTest).
 */
@ExtendWith(MockitoExtension.class)
class DemandeUssdServiceFraisTest {

    @Mock
    private ReferentielInterface referentiel;

    private DemandeUssdService service;

    @BeforeEach
    void preparer() {
        // Seul le referentiel intervient dans le calcul des frais : les autres collaborateurs sont absents.
        service = new DemandeUssdService(null, null, null, null, null, null, null, null, null,
                referentiel, null, null, null);
    }

    /** Le referentiel tient pour la cle USSD la valeur donnee. */
    private void referentielTient(String valeur) {
        ParametreDTO parametre = new ParametreDTO();
        parametre.setCle("USSD");
        parametre.setValeur(valeur);
        ParametresPage page = new ParametresPage();
        page.setContent(List.of(parametre));
        when(referentiel.getParametres("FRAIS_DOSSIER_DRRRS", "USSD")).thenReturn(page);
    }

    @Test
    @DisplayName("au depot, le montant est celui du referentiel, en XAF")
    void montantDuReferentiel() {
        // Montant d'essai, ecrit avec un espace comme dans un parametre saisi a la main.
        referentielTient("150 000");
        DemandeUssdInputDTO depot = new DemandeUssdInputDTO();

        service.arreterFraisDossier(depot);

        assertThat(depot.getFraisDossier()).isEqualByComparingTo("150000");
        assertThat(depot.getDeviseFrais()).isEqualTo("XAF");
    }

    @Test
    @DisplayName("un dossier qui porte deja un montant le garde, sans consulter le referentiel")
    void montantDejaPresentConserve() {
        DemandeUssdInputDTO depot = new DemandeUssdInputDTO();
        depot.setFraisDossier(new BigDecimal("200000"));
        depot.setDeviseFrais("XAF");

        service.arreterFraisDossier(depot);

        assertThat(depot.getFraisDossier()).isEqualByComparingTo("200000");
        verifyNoInteractions(referentiel);
    }

    @Test
    @DisplayName("un referentiel injoignable ne bloque pas le depot : le dossier part sans montant")
    void referentielInjoignable() {
        when(referentiel.getParametres("FRAIS_DOSSIER_DRRRS", "USSD"))
                .thenThrow(new IllegalStateException("referentiel injoignable"));
        DemandeUssdInputDTO depot = new DemandeUssdInputDTO();

        assertThatCode(() -> service.arreterFraisDossier(depot)).doesNotThrowAnyException();

        assertThat(depot.getFraisDossier()).isNull();
        assertThat(depot.getDeviseFrais()).isEqualTo("XAF");
    }

    @Test
    @DisplayName("une valeur illisible au referentiel n'est pas prise pour un montant")
    void valeurIllisible() {
        referentielTient("a definir");
        DemandeUssdInputDTO depot = new DemandeUssdInputDTO();

        service.arreterFraisDossier(depot);

        assertThat(depot.getFraisDossier()).isNull();
    }
}
