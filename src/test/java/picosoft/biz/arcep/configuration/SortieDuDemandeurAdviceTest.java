package picosoft.biz.arcep.configuration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import picosoft.biz.arcep.service.dto.CodeUssdAttributionDTO;
import picosoft.biz.arcep.service.dto.DemandeReseauDTO;
import picosoft.biz.arcep.service.dto.DemandeUssdDTO;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Ce que le back renvoie d'un dossier au demandeur en ligne : sans l'instruction interne, et sans
 * les ressources attribuees tant que le circuit n'est pas termine. Les agents recoivent tout.
 */
class SortieDuDemandeurAdviceTest {

    private DemandeurEnLigne demandeurEnLigne;
    private SortieDuDemandeurAdvice advice;

    /** Des controleurs factices : seul leur nom compte pour l'advice. */
    public static class DemandeReseauController {
        public Object lire() {
            return null;
        }
    }

    public static class TableauDeBordController {
        public Object lire() {
            return null;
        }
    }

    @BeforeEach
    void preparer() {
        demandeurEnLigne = mock(DemandeurEnLigne.class);
        advice = new SortieDuDemandeurAdvice(demandeurEnLigne);
    }

    private static DemandeReseauDTO dossierReseauInstruit() {
        DemandeReseauDTO d = new DemandeReseauDTO();
        d.setReference("RES-001");
        d.setConclusion("Avis favorable du service");
        d.setAssignee("agent.infra");
        d.setTraitedBy("agent.infra");
        return d;
    }

    private static DemandeUssdDTO dossierUssdAvecAttribution(Boolean clos) {
        CodeUssdAttributionDTO code = new CodeUssdAttributionDTO();
        code.setCode("*123#");
        DemandeUssdDTO d = new DemandeUssdDTO();
        d.setAttributions(new ArrayList<>(List.of(code)));
        d.setEndProcess(clos);
        return d;
    }

    private Object sortie(Object corps) {
        return advice.beforeBodyWrite(corps, null, null, null, null, null);
    }

    @Test
    @DisplayName("ne s'applique qu'aux controleurs des douze types de dossiers")
    void controleursConcernes() throws Exception {
        MethodParameter dossier = new MethodParameter(DemandeReseauController.class.getMethod("lire"), -1);
        MethodParameter autre = new MethodParameter(TableauDeBordController.class.getMethod("lire"), -1);
        assertThat(advice.supports(dossier, null)).isTrue();
        assertThat(advice.supports(autre, null)).isFalse();
    }

    @Test
    @DisplayName("retire au demandeur l'instruction interne, et lui laisse sa declaration")
    void retireLInstruction() {
        when(demandeurEnLigne.estDemandeur()).thenReturn(true);
        DemandeReseauDTO d = (DemandeReseauDTO) sortie(dossierReseauInstruit());
        assertThat(d.getConclusion()).isNull();
        assertThat(d.getAssignee()).isNull();
        assertThat(d.getTraitedBy()).isNull();
        assertThat(d.getReference()).isEqualTo("RES-001");
    }

    @Test
    @DisplayName("renvoie le dossier entier a un agent")
    void agentRecoitTout() {
        when(demandeurEnLigne.estDemandeur()).thenReturn(false);
        DemandeReseauDTO d = (DemandeReseauDTO) sortie(dossierReseauInstruit());
        assertThat(d.getConclusion()).isEqualTo("Avis favorable du service");
        assertThat(d.getAssignee()).isEqualTo("agent.infra");
    }

    @Test
    @DisplayName("cache les ressources attribuees tant que le circuit n'est pas termine")
    void ressourcesAvantLaCloture() {
        when(demandeurEnLigne.estDemandeur()).thenReturn(true);
        DemandeUssdDTO d = (DemandeUssdDTO) sortie(dossierUssdAvecAttribution(false));
        assertThat(d.getAttributions()).isNull();
    }

    @Test
    @DisplayName("montre les ressources attribuees une fois le circuit termine")
    void ressourcesApresLaCloture() {
        when(demandeurEnLigne.estDemandeur()).thenReturn(true);
        DemandeUssdDTO d = (DemandeUssdDTO) sortie(dossierUssdAvecAttribution(true));
        assertThat(d.getAttributions()).extracting(CodeUssdAttributionDTO::getCode).containsExactly("*123#");
    }

    @Test
    @DisplayName("traite chaque dossier d'une liste")
    void listeDeDossiers() {
        when(demandeurEnLigne.estDemandeur()).thenReturn(true);
        @SuppressWarnings("unchecked")
        List<DemandeReseauDTO> liste = (List<DemandeReseauDTO>) sortie(List.of(dossierReseauInstruit(), dossierReseauInstruit()));
        assertThat(liste).allSatisfy(d -> assertThat(d.getConclusion()).isNull());
    }
}
