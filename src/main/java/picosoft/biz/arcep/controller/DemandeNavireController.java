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
import picosoft.biz.arcep.domain.navire.DemandeNavire;
import picosoft.biz.arcep.service.DemandeNavireQueryService;
import picosoft.biz.arcep.service.DemandeNavireService;
import picosoft.biz.arcep.service.criteria.DemandeNavireCriteria;
import picosoft.biz.arcep.service.dto.DemandeNavireDTO;
import picosoft.biz.arcep.service.dto.DemandeNavireInputDTO;
import picosoft.biz.arcep.service.dto.DemandeNavireOutputDTO;

import io.github.jhipster.service.filter.StringFilter;

import java.util.ArrayList;
import java.util.List;

/**
 * Dossier d'exploitation d'une station radioelectrique a bord d'un navire. Mince par construction : il resout l'AclClass et delegue au
 * service, comme les controleurs d'homologation et du Reseau.
 */
@RestController
@RequestMapping("/api")
public class DemandeNavireController {

    private final DemandeNavireService demandeNavireService;
    private final DemandeNavireQueryService demandeNavireQueryService;
    private final KernelInterface kernelInterface;
    private final KernelService kernelService;
    private final CurrentUser currentUser;

    public DemandeNavireController(DemandeNavireService demandeNavireService,
                                         DemandeNavireQueryService demandeNavireQueryService,
                                         KernelInterface kernelInterface,
                                         KernelService kernelService,
                                         CurrentUser currentUser) {
        this.demandeNavireService = demandeNavireService;
        this.demandeNavireQueryService = demandeNavireQueryService;
        this.kernelInterface = kernelInterface;
        this.kernelService = kernelService;
        this.currentUser = currentUser;
    }

    private AclClass aclClass() {
        return kernelInterface.getaclClassByClassName(DemandeNavire.class.getName());
    }

    // ------------------------------------------------------------------ CRUD

    @PostMapping("/demande-navires")
    public ResponseEntity<DemandeNavireDTO> create(@RequestBody @Valid DemandeNavireDTO dto) {
        return ResponseEntity.ok(demandeNavireService.save(dto));
    }

    @PutMapping("/demande-navires/{id}")
    public ResponseEntity<DemandeNavireDTO> update(@PathVariable Long id,
                                                         @RequestBody @Valid DemandeNavireDTO dto) {
        return ResponseEntity.ok(demandeNavireService.update(id, dto));
    }

    /**
     * `search` est un RACCOURCI, pas une capacite nouvelle : le QueryService
     * traduit deja `?search.contains=foo` en OU sur les colonnes principales. Ce
     * parametre plat accepte `?search=foo` en plus, la forme d'homologation et du
     * Reseau.
     */
    @GetMapping("/demande-navires")
    public ResponseEntity<Page<DemandeNavireDTO>> getAll(DemandeNavireCriteria criteria,
                                                               Pageable pageable,
                                                               @RequestParam(value = "size", required = false) Integer size,
                                                               @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNavireService.findAll(criteria, pageable, size));
    }

    /** Le total, sans la page : le front s'en sert pour un compteur. */
    @GetMapping("/demande-navires/count")
    public ResponseEntity<Long> countAll(DemandeNavireCriteria criteria,
                                         @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNavireQueryService.countByCriteria(criteria));
    }

    /**
     * Meme requete, restreinte aux dossiers que l'utilisateur courant a le droit de voir
     * (ou, avec `uuid`, un autre employe : « Suivi de performance »).
     */
    @GetMapping("/demande-navires/mine")
    public ResponseEntity<Page<DemandeNavireDTO>> getMine(DemandeNavireCriteria criteria,
                                                                Pageable pageable,
                                                                @RequestParam(value = "size", required = false) Integer size,
                                                                @RequestParam(value = "masks", required = false) List<Integer> masks,
                                                                @RequestParam(value = "search", required = false) String search,
                                                                @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeNavireQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEffectifs));
    }

    @GetMapping("/demande-navires/mine/count")
    public ResponseEntity<Long> countMine(DemandeNavireCriteria criteria,
                                          @RequestParam(value = "masks", required = false) List<Integer> masks,
                                          @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeNavireQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesEffectifs));
    }

    // ------------------------------------------- les listes nommees d'ASI
    //
    // Elles n'ajoutent AUCUNE capacite : `/demande-navires/mine?masks=...`
    // fait deja exactement cela. Ce sont les NOMS qu'emploie homologation, et
    // que le front d'ASI connait, comme au Reseau.
    //
    //   findAllDemandeNavires        -> masques 1, 2 et 4 (tout ce qu'on peut voir)
    //   findAllDemandeNaviresEncours -> masque 2 seul (les dossiers en cours)

    @GetMapping("/findAllDemandeNavires")
    public ResponseEntity<Page<DemandeNavireDTO>> findAllDemandeNavires(
            DemandeNavireCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNavireQueryService.findByCriteriaAcl(
                criteria, pageable, size, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeNavires/count")
    public ResponseEntity<Long> countAllDemandeNavires(
            DemandeNavireCriteria criteria,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNavireQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeNaviresEncours")
    public ResponseEntity<Page<DemandeNavireDTO>> findAllDemandeNaviresEncours(
            DemandeNavireCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNavireQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEnCours()));
    }

    @GetMapping("/findAllDemandeNaviresEncours/count")
    public ResponseEntity<Long> countAllDemandeNaviresEncours(
            DemandeNavireCriteria criteria,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNavireQueryService.countByCriteriaAcl(
                criteria, sidsDe(uuid), masquesEnCours()));
    }

    /**
     * Change l'etape du dossier et note qui le traite.
     *
     * En GET, comme chez homologation et au Reseau, bien que la methode ecrive :
     * la forme est conservee pour que le front n'ait pas deux conventions.
     */
    @GetMapping("/updateStepDemandeNavire")
    public ResponseEntity<DemandeNavireDTO> updateStep(
            @RequestParam(value = "idDossier") Long idDossier,
            @RequestParam(value = "step") Long step,
            @RequestParam(value = "username") String username,
            @RequestParam(value = "sid", required = false) String sid) {
        return ResponseEntity.ok(demandeNavireService.updateStep(idDossier, step, username, sid));
    }

    @GetMapping("/demande-navires/{id}")
    public ResponseEntity<DemandeNavireDTO> getOne(@PathVariable Long id) {
        return demandeNavireService.findOne(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PreAuthorize("hasAuthority(@kernelService.navire_role_canReadNavire())")
    @GetMapping("/demande-navire/{id}")
    public DemandeNavireOutputDTO detail(@PathVariable Long id) {
        return demandeNavireService.byId(id);
    }

    @PreAuthorize("hasAuthority(@kernelService.navire_role_canEditNavire())")
    @DeleteMapping("/demande-navires/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        demandeNavireService.delete(id, aclClass());
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------- workflow

    @PreAuthorize("hasAuthority(@kernelService.navire_role_canCreateNavire())")
    @PatchMapping("/firstSubmitDemandeNavire")
    public DemandeNavireOutputDTO firstSubmit(@RequestBody @Valid DemandeNavireInputDTO input) throws Exception {
        // Valide AVANT aclClass() : celui-ci est un appel Feign au kernel. Sans cet
        // ordre, un dossier incomplet exigerait un aller-retour reseau pour se voir
        // refuser, et une panne du kernel masquerait la vraie raison du refus.
        demandeNavireService.exigerPourSoumission(input);
        return demandeNavireService.initAndSubmit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.navire_role_canEditNavire())")
    @PatchMapping("/submitDemandeNavire")
    public DemandeNavireOutputDTO submit(@RequestBody @Valid DemandeNavireInputDTO input) throws Exception {
        // La validation de depot est faite par le service, et seulement a la saisie.
        return demandeNavireService.submit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.navire_role_canEditNavire())")
    @PatchMapping("/saveDemandeNavireAsDraft")
    public DemandeNavireOutputDTO saveAsDraft(@RequestBody @Valid DemandeNavireInputDTO input) {
        return demandeNavireService.saveAsDraft(input, aclClass());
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
    @GetMapping("/initClassDemandeNavire")
    public void initClassDemandeNavire() {
        kernelService.initVaraible();
        kernelService.initSequences();
        kernelService.initClassDemandeNavire();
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
        if (binder.getTarget() instanceof DemandeNavireCriteria) {
            binder.setDisallowedFields("search");
        }
    }

    private void appliquerRecherche(DemandeNavireCriteria criteria, String search) {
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
