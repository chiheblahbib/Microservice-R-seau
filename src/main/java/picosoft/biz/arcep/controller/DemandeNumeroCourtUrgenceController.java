package picosoft.biz.arcep.controller;

import javax.validation.Valid;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import picosoft.biz.arcep.client.currentuser.model.CurrentUser;
import picosoft.biz.arcep.client.kernel.intercomm.KernelInterface;
import picosoft.biz.arcep.client.kernel.intercomm.KernelService;
import picosoft.biz.arcep.client.kernel.model.acl.AclClass;
import picosoft.biz.arcep.domain.numerocourturgence.DemandeNumeroCourtUrgence;
import picosoft.biz.arcep.service.DemandeNumeroCourtUrgenceQueryService;
import picosoft.biz.arcep.service.DemandeNumeroCourtUrgenceService;
import picosoft.biz.arcep.service.criteria.DemandeNumeroCourtUrgenceCriteria;
import picosoft.biz.arcep.service.dto.DemandeNumeroCourtUrgenceDTO;
import picosoft.biz.arcep.service.dto.DemandeNumeroCourtUrgenceInputDTO;
import picosoft.biz.arcep.service.dto.DemandeNumeroCourtUrgenceOutputDTO;
import picosoft.biz.arcep.service.dto.RessourceAttribueeDTO;

import io.github.jhipster.service.filter.StringFilter;

import java.util.ArrayList;
import java.util.List;

/**
 * Dossier de demande d'attribution d'un numero court de service d'urgence.
 * Mince par construction : il resout l'AclClass et delegue au service, comme
 * les controleurs d'homologation. Memes adresses, a leur nom pres, que
 * DemandeNumeroCourtUrgenceController et DemandeReseauController.
 */
@RestController
@RequestMapping("/api")
public class DemandeNumeroCourtUrgenceController {

    private final DemandeNumeroCourtUrgenceService demandeNumeroCourtUrgenceService;
    private final DemandeNumeroCourtUrgenceQueryService demandeNumeroCourtUrgenceQueryService;
    private final KernelInterface kernelInterface;
    private final KernelService kernelService;
    private final CurrentUser currentUser;

    public DemandeNumeroCourtUrgenceController(DemandeNumeroCourtUrgenceService demandeNumeroCourtUrgenceService,
                                         DemandeNumeroCourtUrgenceQueryService demandeNumeroCourtUrgenceQueryService,
                                         KernelInterface kernelInterface,
                                         KernelService kernelService,
                                         CurrentUser currentUser) {
        this.demandeNumeroCourtUrgenceService = demandeNumeroCourtUrgenceService;
        this.demandeNumeroCourtUrgenceQueryService = demandeNumeroCourtUrgenceQueryService;
        this.kernelInterface = kernelInterface;
        this.kernelService = kernelService;
        this.currentUser = currentUser;
    }

    private AclClass aclClass() {
        return kernelInterface.getaclClassByClassName(DemandeNumeroCourtUrgence.class.getName());
    }

    // ------------------------------------------------------------------ CRUD

    @PostMapping("/demande-numerocourturgences")
    public ResponseEntity<DemandeNumeroCourtUrgenceDTO> create(@RequestBody @Valid DemandeNumeroCourtUrgenceDTO dto) {
        return ResponseEntity.ok(demandeNumeroCourtUrgenceService.save(dto));
    }

    @PutMapping("/demande-numerocourturgences/{id}")
    public ResponseEntity<DemandeNumeroCourtUrgenceDTO> update(@PathVariable Long id,
                                                         @RequestBody @Valid DemandeNumeroCourtUrgenceDTO dto) {
        return ResponseEntity.ok(demandeNumeroCourtUrgenceService.update(id, dto));
    }

    /**
     * `search` est un RACCOURCI, pas une capacite nouvelle.
     *
     * Le filtre existe deja : `DemandeNumeroCourtUrgenceCriteria` porte un `StringFilter
     * search` que le QueryService traduit en OU sur les colonnes principales.
     * Un appelant peut donc deja ecrire `?search.contains=foo`. Ce parametre
     * plat accepte `?search=foo` en plus -- c'est la forme qu'emploie
     * homologation, et celle que le front connait.
     */
    @GetMapping("/demande-numerocourturgences")
    public ResponseEntity<Page<DemandeNumeroCourtUrgenceDTO>> getAll(DemandeNumeroCourtUrgenceCriteria criteria,
                                                               Pageable pageable,
                                                               @RequestParam(value = "size", required = false) Integer size,
                                                               @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtUrgenceService.findAll(criteria, pageable, size));
    }

    /**
     * Le total, sans la page. Homologation en expose un par liste ; le front
     * s'en sert pour afficher un compteur sans rapatrier de lignes.
     */
    @GetMapping("/demande-numerocourturgences/count")
    public ResponseEntity<Long> countAll(DemandeNumeroCourtUrgenceCriteria criteria,
                                         @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtUrgenceQueryService.countByCriteria(criteria));
    }

    /**
     * Meme requete, restreinte aux dossiers que l'utilisateur courant a le droit de voir
     * (ou, avec `uuid`, un autre employe : « Suivi de performance »).
     */
    @GetMapping("/demande-numerocourturgences/mine")
    public ResponseEntity<Page<DemandeNumeroCourtUrgenceDTO>> getMine(DemandeNumeroCourtUrgenceCriteria criteria,
                                                                Pageable pageable,
                                                                @RequestParam(value = "size", required = false) Integer size,
                                                                @RequestParam(value = "masks", required = false) List<Integer> masks,
                                                                @RequestParam(value = "search", required = false) String search,
                                                                @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeNumeroCourtUrgenceQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEffectifs));
    }

    @GetMapping("/demande-numerocourturgences/mine/count")
    public ResponseEntity<Long> countMine(DemandeNumeroCourtUrgenceCriteria criteria,
                                          @RequestParam(value = "masks", required = false) List<Integer> masks,
                                          @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeNumeroCourtUrgenceQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesEffectifs));
    }

    // ------------------------------------------- les listes nommees d'ASI
    //
    // Elles n'ajoutent AUCUNE capacite : `/demande-numerocourturgences/mine?masks=...`
    // fait deja exactement cela. Ce sont les NOMS qu'emploie homologation, et
    // que le front d'ASI connait -- d'ou leur presence, pour que les ecrans se
    // transposent sans reecrire leurs appels.
    //
    //   findAllDemandeNumeroCourtUrgences        -> masques 1, 2 et 4 (tout ce qu'on peut voir)
    //   findAllDemandeNumeroCourtUrgencesEncours -> masque 2 seul (les dossiers en cours)

    @GetMapping("/findAllDemandeNumeroCourtUrgences")
    public ResponseEntity<Page<DemandeNumeroCourtUrgenceDTO>> findAllDemandeNumeroCourtUrgences(
            DemandeNumeroCourtUrgenceCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtUrgenceQueryService.findByCriteriaAcl(
                criteria, pageable, size, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeNumeroCourtUrgences/count")
    public ResponseEntity<Long> countAllDemandeNumeroCourtUrgences(
            DemandeNumeroCourtUrgenceCriteria criteria,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtUrgenceQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeNumeroCourtUrgencesEncours")
    public ResponseEntity<Page<DemandeNumeroCourtUrgenceDTO>> findAllDemandeNumeroCourtUrgencesEncours(
            DemandeNumeroCourtUrgenceCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtUrgenceQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEnCours()));
    }

    @GetMapping("/findAllDemandeNumeroCourtUrgencesEncours/count")
    public ResponseEntity<Long> countAllDemandeNumeroCourtUrgencesEncours(
            DemandeNumeroCourtUrgenceCriteria criteria,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtUrgenceQueryService.countByCriteriaAcl(
                criteria, sidsDe(uuid), masquesEnCours()));
    }

    /**
     * Change l'etape du dossier et note qui le traite.
     *
     * En GET, comme chez homologation, bien que la methode ecrive. La forme est
     * heritee ; elle est conservee pour que le front n'ait pas deux conventions
     * a suivre selon le module.
     */
    @GetMapping("/updateStepDemandeNumeroCourtUrgence")
    public ResponseEntity<DemandeNumeroCourtUrgenceDTO> updateStep(
            @RequestParam(value = "idDossier") Long idDossier,
            @RequestParam(value = "step") Long step,
            @RequestParam(value = "username") String username,
            @RequestParam(value = "sid", required = false) String sid) {
        return ResponseEntity.ok(demandeNumeroCourtUrgenceService.updateStep(idDossier, step, username, sid));
    }

    // ------------------------------------------------------------- internes

    /**
     * `search` est lu a la main (appliquerRecherche) : on l'ote du binding pour
     * que `?search=foo` ne tente pas de construire un StringFilter depuis une
     * chaine. Meme garde que HomologationController.initBinder.
     */
    @InitBinder
    public void initBinder(WebDataBinder binder) {
        if (binder.getTarget() instanceof DemandeNumeroCourtUrgenceCriteria) {
            binder.setDisallowedFields("search");
        }
    }

    /**
     * Les dossiers d'un autre employe (« Suivi de performance » du Chef Centre),
     * sinon ceux de l'utilisateur courant -- comme findAllHomologationsEncours.
     */
    private List<String> sidsDe(String uuid) {
        if (uuid != null && !uuid.isBlank()) {
            return kernelInterface.getSids(uuid);
        }
        return currentUser.getSid();
    }

    private void appliquerRecherche(DemandeNumeroCourtUrgenceCriteria criteria, String search) {
        if (search != null && !search.isBlank()) {
            StringFilter sf = new StringFilter();
            sf.setContains(search.trim());
            criteria.setSearch(sf);
        }
    }

    private List<Integer> masquesTous() {
        List<Integer> m = new ArrayList<>();
        m.add(1); m.add(2); m.add(4);
        return m;
    }

    private List<Integer> masquesEnCours() {
        List<Integer> m = new ArrayList<>();
        m.add(2);
        return m;
    }

    @GetMapping("/demande-numerocourturgences/{id}")
    public ResponseEntity<DemandeNumeroCourtUrgenceDTO> getOne(@PathVariable Long id) {
        return demandeNumeroCourtUrgenceService.findOne(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Les numeros d'urgence -- et numeros courts ordinaires -- deja attribues hors du
     * dossier {id} : la Numerotation les confronte au numero souhaite, l'Etude au numero
     * qu'elle saisit.
     */
    @PreAuthorize("hasAuthority(@kernelService.numerocourturgence_role_canReadNumeroCourtUrgence())")
    @GetMapping("/demande-numerocourturgences/{id}/attribues-ailleurs")
    public List<RessourceAttribueeDTO> attribuesAilleurs(@PathVariable Long id) {
        return demandeNumeroCourtUrgenceService.numerosAttribuesAilleurs(id, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.numerocourturgence_role_canReadNumeroCourtUrgence())")
    @GetMapping("/demande-numerocourturgence/{id}")
    public DemandeNumeroCourtUrgenceOutputDTO detail(@PathVariable Long id) {
        return demandeNumeroCourtUrgenceService.byId(id);
    }

    @PreAuthorize("hasAuthority(@kernelService.numerocourturgence_role_canEditNumeroCourtUrgence())")
    @DeleteMapping("/demande-numerocourturgences/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        demandeNumeroCourtUrgenceService.delete(id, aclClass());
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------- workflow

    @PreAuthorize("hasAuthority(@kernelService.numerocourturgence_role_canCreateNumeroCourtUrgence())")
    @PatchMapping("/firstSubmitDemandeNumeroCourtUrgence")
    public DemandeNumeroCourtUrgenceOutputDTO firstSubmit(@RequestBody @Valid DemandeNumeroCourtUrgenceInputDTO input) throws Exception {
        // Valide AVANT aclClass() : celui-ci est un appel Feign au kernel. Sans cet
        // ordre, un dossier incomplet exigerait un aller-retour reseau pour se voir
        // refuser, et une panne du kernel masquerait la vraie raison du refus.
        demandeNumeroCourtUrgenceService.exigerPourSoumission(input);
        return demandeNumeroCourtUrgenceService.initAndSubmit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.numerocourturgence_role_canEditNumeroCourtUrgence())")
    @PatchMapping("/submitDemandeNumeroCourtUrgence")
    public DemandeNumeroCourtUrgenceOutputDTO submit(@RequestBody @Valid DemandeNumeroCourtUrgenceInputDTO input) throws Exception {
        // La validation de depot est faite par le service, et seulement a la saisie.
        return demandeNumeroCourtUrgenceService.submit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.numerocourturgence_role_canEditNumeroCourtUrgence())")
    @PatchMapping("/saveDemandeNumeroCourtUrgenceAsDraft")
    public DemandeNumeroCourtUrgenceOutputDTO saveAsDraft(@RequestBody @Valid DemandeNumeroCourtUrgenceInputDTO input) {
        return demandeNumeroCourtUrgenceService.saveAsDraft(input, aclClass());
    }

    // ------------------------------------------------------------------
    // Declaration du service aupres du kernel
    //
    // A INVOQUER UNE FOIS, A LA MAIN, apres un deploiement sur un nouvel
    // environnement. Ce n'est pas un demarrage automatique : rejouer ces
    // appels a chaque lancement reecrirait la configuration du kernel, et
    // masquerait une declaration faite entre-temps par un administrateur.
    //
    // AUCUN @PreAuthorize, volontairement, et c'est aussi ce que fait
    // homologation : les roles que ces methodes controleraient sont
    // precisement ceux que `initVaraible()` CREE. Les exiger ici rendrait la
    // declaration impossible -- on ne pourrait jamais franchir le premier
    // appel.
    //
    // CONSEQUENCE A TRAITER AVANT LA PRODUCTION : ces trois adresses sont
    // ouvertes. Elles doivent etre fermees au public par le reverse proxy,
    // au meme titre que celles d'homologation.
    // ------------------------------------------------------------------

    /**
     * Declare la classe ACL du DOSSIER, ses variables et ses sequences.
     *
     * L'ordre compte : les variables portent les roles, les sequences
     * alimentent la numerotation, et la classe s'appuie sur les deux.
     *
     * Ne pose pas fw_process : le rattachement de la classe a processNumeroCourtUrgence
     * reste un second geste, a faire dans l'administration du kernel.
     */
    @GetMapping("/initClassDemandeNumeroCourtUrgence")
    public void initClassDemandeNumeroCourtUrgence() {
        kernelService.initVaraible();
        kernelService.initSequences();
        kernelService.initClassDemandeNumeroCourtUrgence();
    }
}
