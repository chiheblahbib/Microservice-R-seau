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
import picosoft.biz.arcep.domain.implantation.DemandeImplantation;
import picosoft.biz.arcep.service.DemandeImplantationQueryService;
import picosoft.biz.arcep.service.DemandeImplantationService;
import picosoft.biz.arcep.service.criteria.DemandeImplantationCriteria;
import picosoft.biz.arcep.service.dto.DemandeImplantationDTO;
import picosoft.biz.arcep.service.dto.DemandeImplantationInputDTO;
import picosoft.biz.arcep.service.dto.DemandeImplantationOutputDTO;

import io.github.jhipster.service.filter.StringFilter;

import java.util.ArrayList;
import java.util.List;

/**
 * Dossier parent d'implantation. Mince par construction : il resout l'AclClass
 * et delegue au service, comme les controleurs d'homologation.
 */
@RestController
@RequestMapping("/api")
public class DemandeImplantationController {

    private final DemandeImplantationService demandeImplantationService;
    private final DemandeImplantationQueryService demandeImplantationQueryService;
    private final KernelInterface kernelInterface;
    private final KernelService kernelService;
    private final CurrentUser currentUser;

    public DemandeImplantationController(DemandeImplantationService demandeImplantationService,
                                         DemandeImplantationQueryService demandeImplantationQueryService,
                                         KernelInterface kernelInterface,
                                         KernelService kernelService,
                                         CurrentUser currentUser) {
        this.demandeImplantationService = demandeImplantationService;
        this.demandeImplantationQueryService = demandeImplantationQueryService;
        this.kernelInterface = kernelInterface;
        this.kernelService = kernelService;
        this.currentUser = currentUser;
    }

    private AclClass aclClass() {
        return kernelInterface.getaclClassByClassName(DemandeImplantation.class.getName());
    }

    // ------------------------------------------------------------------ CRUD

    @PostMapping("/demande-implantations")
    public ResponseEntity<DemandeImplantationDTO> create(@RequestBody @Valid DemandeImplantationDTO dto) {
        return ResponseEntity.ok(demandeImplantationService.save(dto));
    }

    @PutMapping("/demande-implantations/{id}")
    public ResponseEntity<DemandeImplantationDTO> update(@PathVariable Long id,
                                                         @RequestBody @Valid DemandeImplantationDTO dto) {
        return ResponseEntity.ok(demandeImplantationService.update(id, dto));
    }

    /**
     * `search` est un RACCOURCI, pas une capacite nouvelle : le QueryService
     * traduit deja `?search.contains=foo` en OU sur les colonnes principales. Ce
     * parametre plat accepte `?search=foo` en plus, la forme d'homologation et du
     * Reseau.
     */
    @GetMapping("/demande-implantations")
    public ResponseEntity<Page<DemandeImplantationDTO>> getAll(DemandeImplantationCriteria criteria,
                                                               Pageable pageable,
                                                               @RequestParam(value = "size", required = false) Integer size,
                                                               @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeImplantationService.findAll(criteria, pageable, size));
    }

    /** Le total, sans la page : le front s'en sert pour un compteur. */
    @GetMapping("/demande-implantations/count")
    public ResponseEntity<Long> countAll(DemandeImplantationCriteria criteria,
                                         @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeImplantationQueryService.countByCriteria(criteria));
    }

    /**
     * Meme requete, restreinte aux dossiers que l'utilisateur courant a le droit de voir
     * (ou, avec `uuid`, un autre employe : « Suivi de performance »).
     */
    @GetMapping("/demande-implantations/mine")
    public ResponseEntity<Page<DemandeImplantationDTO>> getMine(DemandeImplantationCriteria criteria,
                                                                Pageable pageable,
                                                                @RequestParam(value = "size", required = false) Integer size,
                                                                @RequestParam(value = "masks", required = false) List<Integer> masks,
                                                                @RequestParam(value = "search", required = false) String search,
                                                                @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeImplantationQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEffectifs));
    }

    @GetMapping("/demande-implantations/mine/count")
    public ResponseEntity<Long> countMine(DemandeImplantationCriteria criteria,
                                          @RequestParam(value = "masks", required = false) List<Integer> masks,
                                          @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeImplantationQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesEffectifs));
    }

    // ------------------------------------------- les listes nommees d'ASI
    //
    // Elles n'ajoutent AUCUNE capacite : `/demande-implantations/mine?masks=...`
    // fait deja exactement cela. Ce sont les NOMS qu'emploie homologation, et
    // que le front d'ASI connait, comme au Reseau.
    //
    //   findAllDemandeImplantations        -> masques 1, 2 et 4 (tout ce qu'on peut voir)
    //   findAllDemandeImplantationsEncours -> masque 2 seul (les dossiers en cours)

    @GetMapping("/findAllDemandeImplantations")
    public ResponseEntity<Page<DemandeImplantationDTO>> findAllDemandeImplantations(
            DemandeImplantationCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeImplantationQueryService.findByCriteriaAcl(
                criteria, pageable, size, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeImplantations/count")
    public ResponseEntity<Long> countAllDemandeImplantations(
            DemandeImplantationCriteria criteria,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeImplantationQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeImplantationsEncours")
    public ResponseEntity<Page<DemandeImplantationDTO>> findAllDemandeImplantationsEncours(
            DemandeImplantationCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeImplantationQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEnCours()));
    }

    @GetMapping("/findAllDemandeImplantationsEncours/count")
    public ResponseEntity<Long> countAllDemandeImplantationsEncours(
            DemandeImplantationCriteria criteria,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeImplantationQueryService.countByCriteriaAcl(
                criteria, sidsDe(uuid), masquesEnCours()));
    }

    /**
     * Change l'etape du dossier et note qui le traite.
     *
     * En GET, comme chez homologation et au Reseau, bien que la methode ecrive :
     * la forme est conservee pour que le front n'ait pas deux conventions.
     */
    @GetMapping("/updateStepDemandeImplantation")
    public ResponseEntity<DemandeImplantationDTO> updateStep(
            @RequestParam(value = "idDossier") Long idDossier,
            @RequestParam(value = "step") Long step,
            @RequestParam(value = "username") String username,
            @RequestParam(value = "sid", required = false) String sid) {
        return ResponseEntity.ok(demandeImplantationService.updateStep(idDossier, step, username, sid));
    }

    @GetMapping("/demande-implantations/{id}")
    public ResponseEntity<DemandeImplantationDTO> getOne(@PathVariable Long id) {
        return demandeImplantationService.findOne(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PreAuthorize("hasAuthority(@kernelService.implantation_role_canReadImplantation())")
    @GetMapping("/demande-implantation/{id}")
    public DemandeImplantationOutputDTO detail(@PathVariable Long id) {
        return demandeImplantationService.byId(id);
    }

    @PreAuthorize("hasAuthority(@kernelService.implantation_role_canEditImplantation())")
    @DeleteMapping("/demande-implantations/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        demandeImplantationService.delete(id, aclClass());
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------- workflow

    @PreAuthorize("hasAuthority(@kernelService.implantation_role_canCreateImplantation())")
    @PatchMapping("/firstSubmitDemandeImplantation")
    public DemandeImplantationOutputDTO firstSubmit(@RequestBody @Valid DemandeImplantationInputDTO input) throws Exception {
        // Valide AVANT aclClass() : celui-ci est un appel Feign au kernel. Sans cet
        // ordre, un dossier incomplet exigerait un aller-retour reseau pour se voir
        // refuser, et une panne du kernel masquerait la vraie raison du refus.
        demandeImplantationService.exigerPourSoumission(input);
        return demandeImplantationService.initAndSubmit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.implantation_role_canEditImplantation())")
    @PatchMapping("/submitDemandeImplantation")
    public DemandeImplantationOutputDTO submit(@RequestBody @Valid DemandeImplantationInputDTO input) throws Exception {
        // La validation de depot est faite par le service, et seulement a la saisie.
        return demandeImplantationService.submit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.implantation_role_canEditImplantation())")
    @PatchMapping("/saveDemandeImplantationAsDraft")
    public DemandeImplantationOutputDTO saveAsDraft(@RequestBody @Valid DemandeImplantationInputDTO input) {
        return demandeImplantationService.saveAsDraft(input, aclClass());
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
     */
    @GetMapping("/initClassDemandeImplantation")
    public void initClassDemandeImplantation() {
        kernelService.initVaraible();
        kernelService.initSequences();
        kernelService.initClassDemandeImplantation();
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

    /**
     * `search` est lu a la main (appliquerRecherche) : on l'ote du binding pour
     * que `?search=foo` ne tente pas de construire un StringFilter depuis une
     * chaine. Meme garde que HomologationController.initBinder.
     */
    @InitBinder
    public void initBinder(WebDataBinder binder) {
        if (binder.getTarget() instanceof DemandeImplantationCriteria) {
            binder.setDisallowedFields("search");
        }
    }

    private void appliquerRecherche(DemandeImplantationCriteria criteria, String search) {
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
}
