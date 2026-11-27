package picosoft.biz.arcep.service;

import org.flowable.task.api.Task;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import picosoft.biz.arcep.Workflow.domain.BpmJob;
import picosoft.biz.arcep.Workflow.service.WorkflowService;
import picosoft.biz.arcep.client.currentuser.model.CurrentUser;
import picosoft.biz.arcep.client.kernel.intercomm.KernelInterface;
import picosoft.biz.arcep.client.kernel.model.acl.AclClass;
import picosoft.biz.arcep.client.referentiel.ReferentielInterface;
import picosoft.biz.arcep.controller.errors.BadRequestAlertException;
import picosoft.biz.arcep.domain.reseau.DemandeReseau;
import picosoft.biz.arcep.domain.reseau.ServiceDeclare;
import picosoft.biz.arcep.domain.reseau.SiteReseau;
import picosoft.biz.arcep.domain.reseau.TypeReseauDeclare;
import picosoft.biz.arcep.domain.reseau.enumeration.TypeReseau;
import picosoft.biz.arcep.domain.reseau.enumeration.TypeService;
import picosoft.biz.arcep.repository.CommentaireRepository;
import picosoft.biz.arcep.repository.DemandeReseauRepository;
import picosoft.biz.arcep.service.dto.DemandeReseauInputDTO;
import picosoft.biz.arcep.service.dto.DemandeReseauOutputDTO;
import picosoft.biz.arcep.service.mapper.DemandeReseauInputMapper;
import picosoft.biz.arcep.service.mapper.DemandeReseauMapper;
import picosoft.biz.arcep.service.mapper.DemandeReseauOutputMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * La facturation et le paiement du dossier Reseau, au travers de submit(), comme dans l'application :
 * les frais de dossier arretes a la transmission de l'Etude technique (300 000 XAF pour un reseau PMR
 * seul, 500 000 XAF sinon, un montant deja arrete n'etant jamais recalcule), et la preuve de paiement
 * exigee avant la transmission aux visas.
 *
 * Le depot, le kernel, le referentiel et le moteur sont simules : aucune base n'est touchee. Les
 * decisions sont les identifiants des transitions de processReseau.bpmn20.xml.
 */
@ExtendWith(MockitoExtension.class)
class DemandeReseauServiceFacturationTest {

    private static final Long ID = 42L;
    private static final String PROCESSUS = "processus-42";

    /** Etude technique : « Pour Validation » et « Retourner ». */
    private static final String POUR_VALIDATION = "Flow_pour_validation";
    private static final String RETOUR_ANALYSE = "Flow_etude_retour";
    /** Demande de Preuve de Paiement : « Demander le Paiement ». */
    private static final String DEMANDER_LE_PAIEMENT = "Flow_ordre_demander";
    /** Insertion de la Preuve de Paiement : « Transmettre pour Visa ». */
    private static final String TRANSMETTRE_POUR_VISA = "Flow_preuve_transmettre";

    @Mock
    private DemandeReseauRepository repository;
    @Mock
    private DemandeReseauQueryService queryService;
    @Mock
    private DemandeReseauMapper mapper;
    @Mock
    private DemandeReseauInputMapper inputMapper;
    @Mock
    private DemandeReseauOutputMapper outputMapper;
    @Mock
    private CommentaireRepository commentaireRepository;
    @Mock
    private KernelInterface kernel;
    @Mock
    private WorkflowService workflow;
    @Mock
    private CurrentUser currentUser;
    @Mock
    private ReferentielInterface referentiel;
    @Mock
    private Task tacheActive;

    private DemandeReseauService service;
    private AclClass classe;
    private DemandeReseau dossier;

    @BeforeEach
    void preparer() {
        service = new DemandeReseauService(repository, queryService, mapper, inputMapper, outputMapper,
                commentaireRepository, kernel, workflow, currentUser, referentiel);

        classe = new AclClass();
        classe.setId(7L);
        classe.setSimpleName("DemandeReseau");
        classe.setClasse("picosoft.biz.arcep.domain.reseau.DemandeReseau");

        // Un dossier engage dans son circuit, dont l'agent courant a la main (WRITE au kernel).
        dossier = new DemandeReseau();
        dossier.setId(ID);
        dossier.setWfProcessID(PROCESSUS);
        when(repository.findById(ID)).thenReturn(Optional.of(dossier));
        when(kernel.checkSecurity(eq("DemandeReseau"), eq(ID), any())).thenReturn("WRITE");
        when(workflow.getActifTaskOfProcessInstance(PROCESSUS)).thenReturn(tacheActive);
    }

    /** La tache ou se trouve le dossier, par sa cle dans processReseau.bpmn20.xml. */
    private void aLaTache(String cle) {
        when(tacheActive.getTaskDefinitionKey()).thenReturn(cle);
    }

    private static DemandeReseauInputDTO decision(String decision) {
        DemandeReseauInputDTO input = new DemandeReseauInputDTO();
        input.setId(ID);
        input.setDecision(decision);
        return input;
    }

    /** Les donnees metier saisies a l'Etude : les types de reseau donnes, un service et un site. */
    private void donneesMetier(TypeReseau... types) {
        List<TypeReseauDeclare> declares = new ArrayList<>();
        for (TypeReseau type : types) {
            TypeReseauDeclare declare = new TypeReseauDeclare();
            declare.setType(type);
            declares.add(declare);
        }
        dossier.setTypesReseau(declares);

        ServiceDeclare acces = new ServiceDeclare();
        acces.setType(TypeService.ACCES_INTERNET);
        dossier.setServices(new ArrayList<>(List.of(acces)));

        SiteReseau site = new SiteReseau();
        site.setNomSite("Site principal");
        site.setProvince("Estuaire");
        dossier.setSites(new ArrayList<>(List.of(site)));
    }

    /** La suite de la transaction : le dossier est enregistre puis transmis au moteur, qui l'accepte. */
    private void moteurAccepte() throws Exception {
        when(repository.save(any(DemandeReseau.class))).thenAnswer(appel -> appel.getArgument(0));
        when(outputMapper.toDto(any(DemandeReseau.class))).thenAnswer(appel -> {
            DemandeReseauOutputDTO sortie = new DemandeReseauOutputDTO();
            sortie.setId(ID);
            return sortie;
        });
        when(workflow._nextTask(eq(PROCESSUS), anyString(), any(), any(), eq(classe))).thenAnswer(appel -> {
            BpmJob job = new BpmJob();
            job.setProcessID(PROCESSUS);
            job.setDataObject(appel.getArgument(3));
            return job;
        });
    }

    /** Le dossier tel qu'il est enregistre avant d'etre transmis au moteur. */
    private DemandeReseau dossierEnregistre() {
        ArgumentCaptor<DemandeReseau> enregistre = ArgumentCaptor.forClass(DemandeReseau.class);
        verify(repository, atLeastOnce()).save(enregistre.capture());
        return enregistre.getAllValues().get(0);
    }

    @Nested
    @DisplayName("Frais de dossier, a la transmission de l'Etude technique")
    class FraisDeDossier {

        @Test
        @DisplayName("un reseau PMR seul est facture 300 000 XAF")
        void reseauPmrSeul() throws Exception {
            aLaTache("Task_etude");
            donneesMetier(TypeReseau.PMR);
            moteurAccepte();

            service.submit(decision(POUR_VALIDATION), classe);

            assertThat(dossierEnregistre().getFraisDossier()).isEqualByComparingTo("300000");
            assertThat(dossierEnregistre().getDeviseFrais()).isEqualTo("XAF");
        }

        @Test
        @DisplayName("des qu'un autre type est declare, le dossier est facture 500 000 XAF")
        void autresTypesDeReseau() throws Exception {
            aLaTache("Task_etude");
            donneesMetier(TypeReseau.PMR, TypeReseau.FH);
            moteurAccepte();

            service.submit(decision(POUR_VALIDATION), classe);

            assertThat(dossierEnregistre().getFraisDossier()).isEqualByComparingTo("500000");
            assertThat(dossierEnregistre().getDeviseFrais()).isEqualTo("XAF");
        }

        @Test
        @DisplayName("un montant deja arrete, par exemple ajuste par l'agent, n'est pas recalcule")
        void montantDejaArreteConserve() throws Exception {
            aLaTache("Task_etude");
            donneesMetier(TypeReseau.FH);
            dossier.setFraisDossier(new BigDecimal("250000"));
            dossier.setDeviseFrais("XAF");
            moteurAccepte();

            service.submit(decision(POUR_VALIDATION), classe);

            assertThat(dossierEnregistre().getFraisDossier()).isEqualByComparingTo("250000");
        }

        @Test
        @DisplayName("des donnees metier incompletes bloquent la transmission : rien n'est enregistre ni facture")
        void donneesMetierIncompletes() throws Exception {
            aLaTache("Task_etude");

            assertThatThrownBy(() -> service.submit(decision(POUR_VALIDATION), classe))
                    .isInstanceOf(BadRequestAlertException.class)
                    .hasMessageContaining("Le dossier ne peut pas etre transmis")
                    .hasMessageContaining("au moins un type de reseau a exploiter")
                    .hasMessageContaining("au moins un site d'implantation");
            assertThat(dossier.getFraisDossier()).isNull();
            verify(repository, never()).save(any());
            verify(workflow, never())._nextTask(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("un retour a l'analyse n'exige pas les donnees metier et ne fixe pas les frais")
        void retourALAnalyse() throws Exception {
            aLaTache("Task_etude");
            // Un type de reseau connu, mais ni service ni site : une transmission serait refusee,
            // et le bareme pourrait s'appliquer (300 000 XAF) ; un retour ne fait ni l'un ni l'autre.
            TypeReseauDeclare pmr = new TypeReseauDeclare();
            pmr.setType(TypeReseau.PMR);
            dossier.setTypesReseau(new ArrayList<>(List.of(pmr)));
            moteurAccepte();

            service.submit(decision(RETOUR_ANALYSE), classe);

            assertThat(dossierEnregistre().getFraisDossier()).isNull();
            verify(workflow)._nextTask(eq(PROCESSUS), eq(RETOUR_ANALYSE), any(), any(), eq(classe));
        }
    }

    @Nested
    @DisplayName("Preuve de paiement, avant la transmission aux visas")
    class PreuveDePaiement {

        @Test
        @DisplayName("sans reference, date ni piece justificative, le dossier n'est pas transmis")
        void preuveAbsente() throws Exception {
            aLaTache("Task_preuve_paiement");

            assertThatThrownBy(() -> service.submit(decision(TRANSMETTRE_POUR_VISA), classe))
                    .isInstanceOf(BadRequestAlertException.class)
                    .hasMessageContaining("Preuve de paiement incomplete")
                    .hasMessageContaining("la reference du paiement")
                    .hasMessageContaining("la date du paiement")
                    .hasMessageContaining("la piece justificative du paiement");
            verify(repository, never()).save(any());
            verify(workflow, never())._nextTask(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("la reference et la date ne suffisent pas : la piece justificative est exigee")
        void pieceJustificativeManquante() throws Exception {
            aLaTache("Task_preuve_paiement");
            dossier.setReferencePaiement("VIR-2026-0042");
            dossier.setDatePaiement(LocalDate.of(2026, 6, 15));

            assertThatThrownBy(() -> service.submit(decision(TRANSMETTRE_POUR_VISA), classe))
                    .isInstanceOf(BadRequestAlertException.class)
                    .hasMessageContaining("la piece justificative du paiement")
                    .hasMessageNotContaining("la reference du paiement")
                    .hasMessageNotContaining("la date du paiement");
            verify(workflow, never())._nextTask(any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("une preuve complete laisse le dossier partir aux visas")
        void preuveComplete() throws Exception {
            aLaTache("Task_preuve_paiement");
            dossier.setReferencePaiement("VIR-2026-0042");
            dossier.setDatePaiement(LocalDate.of(2026, 6, 15));
            dossier.setPreuvePaiementUuid("6f1c2a9e-preuve");
            moteurAccepte();

            service.submit(decision(TRANSMETTRE_POUR_VISA), classe);

            verify(workflow)._nextTask(eq(PROCESSUS), eq(TRANSMETTRE_POUR_VISA), any(), any(), eq(classe));
        }

        @Test
        @DisplayName("la preuve n'est pas exigee quand le Directeur demande le paiement")
        void demandeDePaiementSansPreuve() throws Exception {
            aLaTache("Task_ordre_recette");
            moteurAccepte();

            service.submit(decision(DEMANDER_LE_PAIEMENT), classe);

            verify(workflow)._nextTask(eq(PROCESSUS), eq(DEMANDER_LE_PAIEMENT), any(), any(), eq(classe));
        }
    }
}
