package picosoft.biz.arcep.configuration;

import com.google.gson.Gson;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Le Gson qui sert a createEvent pour envoyer les donnees d'un dossier au kernel. Sans adaptateur,
 * Java 17 refuse a Gson la lecture d'un LocalDate par reflexion, et tous les evenements d'un dossier
 * portant une date etaient perdus (commit 5956622).
 */
class GsonConfigTest {

    /** Un objet qui porte une date, comme un dossier avec sa date d'attribution ou de paiement. */
    static class Porteur {
        LocalDate date;
        ZonedDateTime instant;
    }

    private final Gson gson = new GsonConfig().gson();

    @Test
    @DisplayName("sans adaptateur, Gson ne sait pas ecrire un LocalDate sous Java 17")
    void sansAdaptateurGsonEchoue() {
        Porteur p = new Porteur();
        p.date = LocalDate.of(2026, 3, 2);
        assertThatThrownBy(() -> new Gson().toJson(p)).isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("ecrit un LocalDate au format ISO")
    void ecritUneDateLocale() {
        Porteur p = new Porteur();
        p.date = LocalDate.of(2026, 3, 2);
        assertThat(gson.toJson(p)).contains("\"date\":\"2026-03-02\"");
    }

    @Test
    @DisplayName("relit un LocalDate ecrit au format ISO")
    void relitUneDateLocale() {
        Porteur p = gson.fromJson("{\"date\":\"2026-03-02\"}", Porteur.class);
        assertThat(p.date).isEqualTo(LocalDate.of(2026, 3, 2));
    }

    @Test
    @DisplayName("fait l'aller-retour d'un ZonedDateTime avec son fuseau")
    void allerRetourDUnInstant() {
        Porteur p = new Porteur();
        p.instant = ZonedDateTime.parse("2026-03-02T10:15:30+01:00[Africa/Libreville]");
        Porteur relu = gson.fromJson(gson.toJson(p), Porteur.class);
        assertThat(relu.instant).isEqualTo(p.instant);
    }
}
