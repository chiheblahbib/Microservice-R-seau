package picosoft.biz.arcep.Workflow;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.engine.HistoryService;
import org.flowable.engine.ProcessEngine;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Le circuit du dossier Reseau (processes/processReseau.bpmn20.xml), execute par un moteur Flowable
 * en memoire (H2) : ni PostgreSQL, ni la base Flowable partagee avec le kernel. Les appels au kernel
 * (createEvent) et la creation de l'autorisation (attestationService) sont remplaces par des beans
 * qui les enregistrent ; le dossier est un objet de test qui porte les champs lus par le circuit.
 */
class CircuitReseauTest {

    private static final String CLE = "processReseau";
    private static final String SUITE = "Transmettre";
    private static final String CLOTURE = "Clôturé";
    private static final String A_VERIFIER = "À vérifier";

    private static final Evenements EVENEMENTS = new Evenements();
    private static final Attestations ATTESTATIONS = new Attestations();
    private static ProcessEngine moteur;

    private RuntimeService execution;
    private TaskService taches;
    private HistoryService historique;

    /** Remplace createEvent : retient les evenements que le circuit demande au kernel. */
    public static class Evenements {
        private final List<String> demandes = Collections.synchronizedList(new ArrayList<>());

        public void _execute(DelegateExecution execution, String evenement) {
            demandes.add(evenement);
        }
    }

    /** Remplace attestationService : compte les autorisations creees. */
    public static class Attestations {
        private int creations;

        public Object createAttestationForAutorisation(Object dossier) {
            creations++;
            ((DossierDeTest) dossier).getAttestations().add("autorisation");
            return null;
        }
    }

    /** Les champs du dossier que lit le circuit : depot en ligne, etat, autorisations. */
    public static class DossierDeTest implements Serializable {
        private static final long serialVersionUID = 1L;
        private Boolean web;
        private String state;
        private List<String> attestations = new ArrayList<>();

        public Boolean getWeb() {
            return web;
        }

        public void setWeb(Boolean web) {
            this.web = web;
        }

        public String getState() {
            return state;
        }

        public void setState(String state) {
            this.state = state;
        }

        public List<String> getAttestations() {
            return attestations;
        }

        public void setAttestations(List<String> attestations) {
            this.attestations = attestations;
        }
    }

    @BeforeAll
    static void demarrerLeMoteur() {
        StandaloneInMemProcessEngineConfiguration configuration = new StandaloneInMemProcessEngineConfiguration();
        configuration.setJdbcUrl("jdbc:h2:mem:circuit-reseau;DB_CLOSE_DELAY=-1");
        configuration.setAsyncExecutorActivate(false);
        Map<Object, Object> beans = new HashMap<>();
        beans.put("createEvent", EVENEMENTS);
        beans.put("attestationService", ATTESTATIONS);
        configuration.setBeans(beans);
        moteur = configuration.buildProcessEngine();
        moteur.getRepositoryService().createDeployment()
                .addClasspathResource("processes/processReseau.bpmn20.xml")
                .deploy();
    }

    @AfterAll
    static void arreterLeMoteur() {
        if (moteur != null) {
            moteur.close();
        }
    }

    @BeforeEach
    void preparer() {
        execution = moteur.getRuntimeService();
        taches = moteur.getTaskService();
        historique = moteur.getHistoryService();
        EVENEMENTS.demandes.clear();
        ATTESTATIONS.creations = 0;
    }

    private String deposer(boolean enLigne) {
        DossierDeTest dossier = new DossierDeTest();
        dossier.setWeb(enLigne);
        Map<String, Object> variables = new HashMap<>();
        variables.put("data", dossier);
        variables.put("initiator", "sid-demandeur");
        return execution.startProcessInstanceByKey(CLE, variables).getId();
    }

    private Task tache(String processus) {
        return taches.createTaskQuery().processInstanceId(processus).active().singleResult();
    }

    private String etape(String processus) {
        Task t = tache(processus);
        return t == null ? null : t.getTaskDefinitionKey();
    }

    private void decider(String processus, String decision) {
        Map<String, Object> variables = new HashMap<>();
        variables.put("Decision", decision);
        taches.complete(tache(processus).getId(), variables);
    }

    /** Verifie l'etape active, puis la termine avec cette decision. */
    private void passer(String processus, String etapeAttendue, String decision) {
        assertThat(etape(processus)).isEqualTo(etapeAttendue);
        decider(processus, decision);
    }

    private String etat(String processus) {
        return ((DossierDeTest) execution.getVariable(processus, "data")).getState();
    }

    private Object variableFinale(String processus, String nom) {
        return historique.createHistoricVariableInstanceQuery().processInstanceId(processus).variableName(nom)
                .singleResult().getValue();
    }

    private boolean termine(String processus) {
        return execution.createProcessInstanceQuery().processInstanceId(processus).count() == 0;
    }

    private Set<String> groupes(Task t) {
        return taches.getIdentityLinksForTask(t.getId()).stream()
                .filter(l -> "candidate".equals(l.getType()) && l.getGroupId() != null)
                .map(IdentityLink::getGroupId).collect(Collectors.toSet());
    }

    private Set<String> lecteurs(Task t) {
        return taches.getIdentityLinksForTask(t.getId()).stream()
                .filter(l -> "candidate".equals(l.getType()) && l.getUserId() != null)
                .map(IdentityLink::getUserId).collect(Collectors.toSet());
    }

    /** De la saisie jusqu'au classement, sans retour ni revision. */
    private void parcoursNominal(String processus) {
        passer(processus, "Task_saisie", "Flow_soumettre");
        passer(processus, "Task_annotation_presidence", SUITE);
        passer(processus, "Task_annotation_se", SUITE);
        passer(processus, "Task_annotation_se1", SUITE);
        passer(processus, "Task_analyse", SUITE);
        passer(processus, "Task_etude", "Flow_pour_validation");
        passer(processus, "Task_validation_traitement", "Flow_traitement_valider");
        passer(processus, "Task_validation_dm", "Flow_dm_valider");
        passer(processus, "Task_validation_dj", "Flow_dj_valider");
        passer(processus, "Task_ordre_recette", SUITE);
        passer(processus, "Task_preuve_paiement", SUITE);
        passer(processus, "Task_visa_se1", "Flow_se1_viser");
        passer(processus, "Task_visa_se", "Flow_se_viser");
        passer(processus, "Task_signature_presidence", SUITE);
        passer(processus, "Task_classement", SUITE);
    }

    @Test
    @DisplayName("un dossier remis au guichet va du depot au classement et demande au kernel ses documents")
    void guichetDuDepotAuClassement() {
        String processus = deposer(false);
        parcoursNominal(processus);

        assertThat(termine(processus)).isTrue();
        assertThat(((DossierDeTest) variableFinale(processus, "data")).getState()).isEqualTo(CLOTURE);
        assertThat(EVENEMENTS.demandes).containsSubsequence("DepotReseauNotif", "DechargeReseau",
                "RapportTechniqueReseau", "FicheFacturationReseau", "OrdreRecetteReseau", "SignatureDossierNotif");
        // Le rapport technique et la fiche de facturation sont produits a l'etude, puis de nouveau a la validation du Directeur.
        assertThat(Collections.frequency(EVENEMENTS.demandes, "RapportTechniqueReseau")).isEqualTo(2);
        assertThat(Collections.frequency(EVENEMENTS.demandes, "FicheFacturationReseau")).isEqualTo(2);
        // Un dossier remis au guichet ne declenche aucune notification au demandeur en ligne.
        assertThat(EVENEMENTS.demandes).doesNotContain("RetourDemandeurNotif", "PaiementDemandeurNotif",
                "ClotureDemandeurNotif");
        assertThat(ATTESTATIONS.creations).isEqualTo(1);
    }

    @Test
    @DisplayName("un dossier depose en ligne passe par les seize taches et son demandeur est averti du paiement et de la cloture")
    void enLigneSeizeTaches() {
        String processus = deposer(true);
        Set<String> parcourues = new LinkedHashSet<>();
        parcourues.add(etape(processus));
        passer(processus, "Task_depot_web", "Soumettre");
        while (!termine(processus)) {
            parcourues.add(etape(processus));
            String decision;
            switch (etape(processus)) {
                case "Task_saisie": decision = "Flow_soumettre"; break;
                case "Task_etude": decision = "Flow_pour_validation"; break;
                case "Task_validation_traitement": decision = "Flow_traitement_valider"; break;
                case "Task_validation_dm": decision = "Flow_dm_valider"; break;
                case "Task_validation_dj": decision = "Flow_dj_valider"; break;
                case "Task_visa_se1": decision = "Flow_se1_viser"; break;
                case "Task_visa_se": decision = "Flow_se_viser"; break;
                default: decision = SUITE;
            }
            decider(processus, decision);
        }

        assertThat(parcourues).hasSize(16);
        assertThat(((DossierDeTest) variableFinale(processus, "data")).getState()).isEqualTo(CLOTURE);
        assertThat(EVENEMENTS.demandes).contains("PaiementDemandeurNotif", "ClotureDemandeurNotif");
    }

    @Test
    @DisplayName("le secretariat peut retourner au demandeur un depot en ligne, qui est averti puis le soumet de nouveau")
    void retourAuDemandeur() {
        String processus = deposer(true);
        passer(processus, "Task_depot_web", "Soumettre");
        assertThat(etat(processus)).isEqualTo("En attente");

        passer(processus, "Task_saisie", "Flow_saisie_retour");
        assertThat(etape(processus)).isEqualTo("Task_depot_web");
        assertThat(etat(processus)).isEqualTo(A_VERIFIER);
        assertThat(EVENEMENTS.demandes).contains("RetourDemandeurNotif");

        passer(processus, "Task_depot_web", "Soumettre");
        passer(processus, "Task_saisie", "Flow_soumettre");
        assertThat(etape(processus)).isEqualTo("Task_annotation_presidence");
        assertThat(EVENEMENTS.demandes).contains("DechargeReseau");
    }

    @Test
    @DisplayName("chaque validation et chaque visa peut renvoyer le dossier pour revision, et l'autorisation n'est creee qu'une fois")
    void renvoisPourRevision() {
        String processus = deposer(false);
        passer(processus, "Task_saisie", "Flow_soumettre");
        passer(processus, "Task_annotation_presidence", SUITE);
        passer(processus, "Task_annotation_se", SUITE);
        passer(processus, "Task_annotation_se1", SUITE);
        passer(processus, "Task_analyse", SUITE);
        passer(processus, "Task_etude", "Flow_pour_validation");

        passer(processus, "Task_validation_traitement", "Flow_traitement_revision");
        assertThat(etape(processus)).isEqualTo("Task_etude");
        assertThat(etat(processus)).isEqualTo(A_VERIFIER);

        passer(processus, "Task_etude", "Flow_etude_retour");
        assertThat(etape(processus)).isEqualTo("Task_analyse");
        passer(processus, "Task_analyse", SUITE);
        passer(processus, "Task_etude", "Flow_pour_validation");
        passer(processus, "Task_validation_traitement", "Flow_traitement_valider");

        passer(processus, "Task_validation_dm", "Flow_dm_revision");
        passer(processus, "Task_validation_traitement", "Flow_traitement_valider");
        passer(processus, "Task_validation_dm", "Flow_dm_valider");
        passer(processus, "Task_validation_dj", "Flow_dj_revision");
        passer(processus, "Task_validation_traitement", "Flow_traitement_valider");
        passer(processus, "Task_validation_dm", "Flow_dm_valider");
        passer(processus, "Task_validation_dj", "Flow_dj_valider");

        passer(processus, "Task_ordre_recette", SUITE);
        passer(processus, "Task_preuve_paiement", SUITE);
        passer(processus, "Task_visa_se1", "Flow_se1_revision");
        assertThat(etape(processus)).isEqualTo("Task_preuve_paiement");
        passer(processus, "Task_preuve_paiement", SUITE);
        passer(processus, "Task_visa_se1", "Flow_se1_viser");
        passer(processus, "Task_visa_se", "Flow_se_revision");
        assertThat(etape(processus)).isEqualTo("Task_visa_se1");
        passer(processus, "Task_visa_se1", "Flow_se1_viser");
        passer(processus, "Task_visa_se", "Flow_se_viser");
        passer(processus, "Task_signature_presidence", SUITE);
        passer(processus, "Task_classement", SUITE);

        assertThat(termine(processus)).isTrue();
        // La preuve de paiement a ete transmise deux fois, mais l'autorisation n'est creee qu'au premier passage.
        assertThat(ATTESTATIONS.creations).isEqualTo(1);
        assertThat(variableFinale(processus, "isCreatedAtt")).isEqualTo(true);
    }

    @Test
    @DisplayName("l'analyse du dossier par le Directeur a une echeance de deux jours")
    void echeanceDeLAnalyse() {
        String processus = deposer(false);
        passer(processus, "Task_saisie", "Flow_soumettre");
        passer(processus, "Task_annotation_presidence", SUITE);
        passer(processus, "Task_annotation_se", SUITE);
        passer(processus, "Task_annotation_se1", SUITE);

        Task analyse = tache(processus);
        assertThat(analyse.getTaskDefinitionKey()).isEqualTo("Task_analyse");
        assertThat(analyse.getDueDate()).isCloseTo(Date.from(Instant.now().plus(2, ChronoUnit.DAYS)), 120_000L);

        decider(processus, SUITE);
        assertThat(tache(processus).getDueDate()).isNull();
    }

    @Test
    @DisplayName("chaque etape donne la main a ses auteurs et la lecture a ses lecteurs")
    void auteursEtLecteurs() {
        String processus = deposer(true);
        Task depot = tache(processus);
        assertThat(groupes(depot)).containsExactly("sid-demandeur");

        decider(processus, "Soumettre");
        Task saisie = tache(processus);
        assertThat(groupes(saisie)).containsExactly("Reception");
        assertThat(lecteurs(saisie)).containsExactly("sid-demandeur");

        decider(processus, "Flow_soumettre");
        passer(processus, "Task_annotation_presidence", SUITE);
        passer(processus, "Task_annotation_se", SUITE);
        passer(processus, "Task_annotation_se1", SUITE);
        passer(processus, "Task_analyse", SUITE);
        Task etude = tache(processus);
        assertThat(etude.getTaskDefinitionKey()).isEqualTo("Task_etude");
        assertThat(groupes(etude)).containsExactly("ServiceInfrastructureReseaux");
        assertThat(lecteurs(etude)).containsExactly("DirectionDRRRS");
    }

    @Test
    @DisplayName("une decision inconnue a une passerelle est refusee et le dossier reste a son etape")
    void decisionInconnue() {
        String processus = deposer(false);
        passer(processus, "Task_saisie", "Flow_soumettre");
        passer(processus, "Task_annotation_presidence", SUITE);
        passer(processus, "Task_annotation_se", SUITE);
        passer(processus, "Task_annotation_se1", SUITE);
        passer(processus, "Task_analyse", SUITE);

        assertThatThrownBy(() -> decider(processus, "Decision_inconnue")).isInstanceOf(FlowableException.class);
        assertThat(etape(processus)).isEqualTo("Task_etude");
    }
}
