package picosoft.biz.arcep.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import picosoft.biz.arcep.Workflow.service.WorkflowService;
import picosoft.biz.arcep.client.currentuser.model.CurrentUser;
import picosoft.biz.arcep.controller.errors.BadRequestAlertException;
import picosoft.biz.arcep.domain.shared.Client;
import picosoft.biz.arcep.domain.shared.RegistreNumerotation;
import picosoft.biz.arcep.domain.shared.enumeration.StatutRessourceNumerotation;
import picosoft.biz.arcep.repository.RegistreNumerotationRepository;
import picosoft.biz.arcep.service.RegistreNumerotationService.DossierConsulte;
import picosoft.biz.arcep.service.RegistreNumerotationService.RessourceSurDossier;
import picosoft.biz.arcep.service.dto.ImportRegistreDTO;
import picosoft.biz.arcep.service.dto.RessourceRegistreDTO;
import picosoft.biz.arcep.service.mapper.RegistreNumerotationMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static picosoft.biz.arcep.domain.shared.enumeration.StatutRessourceNumerotation.ATTRIBUE;
import static picosoft.biz.arcep.domain.shared.enumeration.StatutRessourceNumerotation.RETIRE;
import static picosoft.biz.arcep.domain.shared.enumeration.StatutRessourceNumerotation.SUSPENDU;
import static picosoft.biz.arcep.domain.shared.enumeration.TypeRessourceNumerotation.CODE_USSD;

/**
 * Les regles du registre de numerotation : l'import reserve au Directeur DRRRS, simule puis applique
 * en entier ou pas du tout, et le refus d'une ressource deja prise, sauf reconduction par son titulaire.
 * Le depot et le moteur sont simules : aucune base n'est touchee.
 */
@ExtendWith(MockitoExtension.class)
class RegistreNumerotationServiceTest {

    @Mock
    private RegistreNumerotationRepository repository;
    @Mock
    private RegistreNumerotationMapper mapper;
    @Mock
    private CurrentUser currentUser;
    @Mock
    private WorkflowService workflowService;

    private RegistreNumerotationService service;

    /** La nature d'un dossier : seul son nom compte pour la reconduction. */
    enum Nature { NOUVELLE_DEMANDE, RENOUVELLEMENT }

    @BeforeEach
    void preparer() {
        service = new RegistreNumerotationService(repository, mapper, currentUser, workflowService);
    }

    private static RessourceRegistreDTO ligne(String type, String code, String operateur) {
        RessourceRegistreDTO d = new RessourceRegistreDTO();
        d.setTypeRessource(type);
        d.setCode(code);
        d.setOperateur(operateur);
        return d;
    }

    private static RegistreNumerotation inscrite(String code, StatutRessourceNumerotation statut, String operateur) {
        RegistreNumerotation r = new RegistreNumerotation();
        r.setTypeRessource(CODE_USSD);
        r.setCode(code);
        r.setStatut(statut);
        r.setOperateur(operateur);
        r.setDemandeId(7L);
        r.setReferenceDossier("USSD-007");
        return r;
    }

    private static Client titulaire(String societe) {
        Client c = new Client();
        c.setCompany(societe);
        return c;
    }

    @Test
    @DisplayName("seules les decisions qui menent vers l'ordre de recette engagent les ressources")
    void decisionsQuiEngagent() {
        assertThat(RegistreNumerotationService.engageLesRessources("Flow_pour_validation")).isTrue();
        assertThat(RegistreNumerotationService.engageLesRessources("Flow_traitement_valider")).isTrue();
        assertThat(RegistreNumerotationService.engageLesRessources("Flow_dm_valider")).isTrue();
        assertThat(RegistreNumerotationService.engageLesRessources("Flow_dj_valider")).isTrue();
        assertThat(RegistreNumerotationService.engageLesRessources("Flow_etude_retour")).isFalse();
        assertThat(RegistreNumerotationService.engageLesRessources("Flow_traitement_revision")).isFalse();
        assertThat(RegistreNumerotationService.engageLesRessources(null)).isFalse();
    }

    @Nested
    @DisplayName("import des attributions anterieures")
    class Import {

        private void directeur() {
            when(currentUser.aLeRole("role_directeur_drrrs")).thenReturn(true);
        }

        @Test
        @DisplayName("est refuse a qui n'est pas Directeur DRRRS")
        void reserveAuDirecteur() {
            when(currentUser.aLeRole("role_directeur_drrrs")).thenReturn(false);
            assertThatThrownBy(() -> service.importer(List.of(ligne("CODE_USSD", "*123#", "Operateur A")), true))
                    .isInstanceOf(BadRequestAlertException.class)
                    .hasMessageContaining("Seul le Directeur DRRRS");
            verify(repository, never()).saveAll(anyList());
        }

        @Test
        @DisplayName("n'ecrit rien en simulation")
        void simulation() {
            directeur();
            when(repository.findAll()).thenReturn(List.of());
            ImportRegistreDTO r = service.importer(List.of(
                    ligne("CODE_USSD", "*123#", "Operateur A"), ligne("CODE_USSD", "*124#", "Operateur B")), true);
            assertThat(r.getErreurs()).isZero();
            assertThat(r.getInseres()).isZero();
            assertThat(r.getLignes()).allMatch(ImportRegistreDTO.Ligne::isAccepte);
            verify(repository, never()).saveAll(anyList());
        }

        @Test
        @DisplayName("est bloque en entier par une seule ligne en erreur")
        void toutOuRien() {
            directeur();
            when(repository.findAll()).thenReturn(List.of());
            ImportRegistreDTO r = service.importer(List.of(
                    ligne("CODE_USSD", "*123#", "Operateur A"), ligne("CODE_USSD", "123", "Operateur B")), false);
            assertThat(r.getErreurs()).isEqualTo(1);
            assertThat(r.getInseres()).isZero();
            assertThat(r.getLignes().get(1).getMotif()).contains("forme attendue");
            verify(repository, never()).saveAll(anyList());
        }

        @Test
        @DisplayName("refuse une ligne sans operateur")
        void operateurAbsent() {
            directeur();
            when(repository.findAll()).thenReturn(List.of());
            ImportRegistreDTO r = service.importer(List.of(ligne("CODE_USSD", "*123#", " ")), true);
            assertThat(r.getErreurs()).isEqualTo(1);
            assertThat(r.getLignes().get(0).getMotif()).isEqualTo("operateur absent");
        }

        @Test
        @DisplayName("refuse une ressource deja inscrite, ou presente deux fois dans le fichier")
        void dejaInscriteOuRepetee() {
            directeur();
            when(repository.findAll()).thenReturn(List.of(inscrite("*123#", ATTRIBUE, "Operateur A")));
            ImportRegistreDTO r = service.importer(List.of(
                    ligne("CODE_USSD", "*123#", "Operateur B"),
                    ligne("CODE_USSD", "*130#", "Operateur B"),
                    ligne("CODE_USSD", "* 130 #", "Operateur C")), true);
            assertThat(r.getErreurs()).isEqualTo(2);
            assertThat(r.getLignes()).extracting(ImportRegistreDTO.Ligne::isAccepte).containsExactly(false, true, false);
            assertThat(r.getLignes().get(2).getMotif()).contains("deux fois");
        }

        @Test
        @DisplayName("accepte une ressource retiree du registre")
        void ressourceRetiree() {
            directeur();
            when(repository.findAll()).thenReturn(List.of(inscrite("*123#", RETIRE, "Operateur A")));
            ImportRegistreDTO r = service.importer(List.of(ligne("CODE_USSD", "*123#", "Operateur B")), true);
            assertThat(r.getErreurs()).isZero();
        }

        @Test
        @DisplayName("inscrit toutes les lignes d'un fichier valide")
        void importValide() {
            directeur();
            when(repository.findAll()).thenReturn(List.of());
            when(repository.saveAll(anyList())).thenAnswer(appel -> appel.getArgument(0));
            ImportRegistreDTO r = service.importer(List.of(
                    ligne("CODE_USSD", "*123#", "Operateur A"), ligne("CODE_USSD", "*124#", "Operateur B")), false);
            assertThat(r.getInseres()).isEqualTo(2);
            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<RegistreNumerotation>> inscrites = ArgumentCaptor.forClass(List.class);
            verify(repository).saveAll(inscrites.capture());
            assertThat(inscrites.getValue()).extracting(RegistreNumerotation::getCode).containsExactly("*123#", "*124#");
            assertThat(inscrites.getValue()).extracting(RegistreNumerotation::getStatut).containsOnly(ATTRIBUE);
        }
    }

    @Nested
    @DisplayName("controle des ressources a l'etude technique")
    class ControleALEtude {

        private final DossierConsulte nouvelleDemandeB = new DossierConsulte(8L, Nature.NOUVELLE_DEMANDE, titulaire("Operateur B"));

        @Test
        @DisplayName("refuse une ressource deja attribuee a un autre operateur")
        void dejaAttribuee() {
            when(repository.findHors(any(), any(), any())).thenReturn(List.of(inscrite("*123#", ATTRIBUE, "Operateur A")));
            assertThatThrownBy(() -> service.exigerRessourcesLibres(CODE_USSD, nouvelleDemandeB, List.of("*123#"), List.of()))
                    .isInstanceOf(BadRequestAlertException.class)
                    .hasMessageContaining("*123#");
        }

        @Test
        @DisplayName("laisse un renouvellement reconduire la ressource de son titulaire")
        void reconduction() {
            when(repository.findHors(any(), any(), any())).thenReturn(List.of(inscrite("*123#", ATTRIBUE, "Operateur A")));
            DossierConsulte renouvellementA = new DossierConsulte(8L, Nature.RENOUVELLEMENT, titulaire("Operateur A"));
            assertThatCode(() -> service.exigerRessourcesLibres(CODE_USSD, renouvellementA, List.of("*123#"), List.of()))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("ne reconduit pas une ressource suspendue")
        void suspendue() {
            when(repository.findHors(any(), any(), any())).thenReturn(List.of(inscrite("*123#", SUSPENDU, "Operateur A")));
            DossierConsulte renouvellementA = new DossierConsulte(8L, Nature.RENOUVELLEMENT, titulaire("Operateur A"));
            assertThatThrownBy(() -> service.exigerRessourcesLibres(CODE_USSD, renouvellementA, List.of("*123#"), List.of()))
                    .isInstanceOf(BadRequestAlertException.class);
        }

        @Test
        @DisplayName("ne fait que signaler une ressource portee par un dossier qui peut encore revenir a l'etude")
        void conflitSimple() {
            when(repository.findHors(any(), any(), any())).thenReturn(List.of());
            when(workflowService.getClesTachesActives(any())).thenReturn(Map.of("processus-9", "Task_etude"));
            List<RessourceSurDossier> autres = List.of(new RessourceSurDossier(CODE_USSD, "*140#", 9L, "USSD-009",
                    "Etude Technique", false, "Operateur C", "processus-9"));
            assertThatCode(() -> service.exigerRessourcesLibres(CODE_USSD, nouvelleDemandeB, List.of("*140#"), autres))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("refuse une ressource reservee par un dossier qui ne reviendra plus a l'etude")
        void ressourceReservee() {
            when(repository.findHors(any(), any(), any())).thenReturn(List.of());
            when(workflowService.getClesTachesActives(any())).thenReturn(Map.of("processus-9", "Task_visa_se1"));
            List<RessourceSurDossier> autres = List.of(new RessourceSurDossier(CODE_USSD, "*140#", 9L, "USSD-009",
                    "Visa du Secretaire Executif Adjoint 1", false, "Operateur C", "processus-9"));
            assertThatThrownBy(() -> service.exigerRessourcesLibres(CODE_USSD, nouvelleDemandeB, List.of("*140#"), autres))
                    .isInstanceOf(BadRequestAlertException.class)
                    .hasMessageContaining("*140#");
        }
    }
}
