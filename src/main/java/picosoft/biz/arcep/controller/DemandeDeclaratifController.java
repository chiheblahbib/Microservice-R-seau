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
import picosoft.biz.arcep.domain.declaratif.DemandeDeclaratif;
import picosoft.biz.arcep.service.DemandeDeclaratifQueryService;
import picosoft.biz.arcep.service.DemandeDeclaratifService;
import picosoft.biz.arcep.service.criteria.DemandeDeclaratifCriteria;
import picosoft.biz.arcep.service.dto.DemandeDeclaratifDTO;
import picosoft.biz.arcep.service.dto.DemandeDeclaratifInputDTO;
import picosoft.biz.arcep.service.dto.DemandeDeclaratifOutputDTO;

import io.github.jhipster.service.filter.StringFilter;

import java.util.ArrayList;
import java.util.List;

/**
 * Declaration des activites relevant du regime declaratif. Mince par construction : il resout l'AclClass et delegue au
 * service, comme les controleurs d'homologation et du Reseau.
 */
@RestController
@RequestMapping("/api")
public class DemandeDeclaratifController {

    private final DemandeDeclaratifService demandeDeclaratifService;
    private final DemandeDeclaratifQueryService demandeDeclaratifQueryService;
    private final KernelInterface kernelInterface;
    private final KernelService kernelService;
    private final CurrentUser currentUser;

    public DemandeDeclaratifController(DemandeDeclaratifService demandeDeclaratifService,
                                         DemandeDeclaratifQueryService demandeDeclaratifQueryService,
                                         KernelInterface kernelInterface,
                                         KernelService kernelService,
                                         CurrentUser currentUser) {
        this.demandeDeclaratifService = demandeDeclaratifService;
        this.demandeDeclaratifQueryService = demandeDeclaratifQueryService;
        this.kernelInterface = kernelInterface;
        this.kernelService = kernelService;
        this.currentUser = currentUser;
    }

    private AclClass aclClass() {
        return kernelInterface.getaclClassByClassName(DemandeDeclaratif.class.getName());
    }

    // ------------------------------------------------------------------ CRUD

    @PostMapping("/demande-declaratifs")
    public ResponseEntity<DemandeDeclaratifDTO> create(@RequestBody @Valid DemandeDeclaratifDTO dto) {
        return ResponseEntity.ok(demandeDeclaratifService.save(dto));
    }

    @PutMapping("/demande-declaratifs/{id}")
    public ResponseEntity<DemandeDeclaratifDTO> update(@PathVariable Long id,
                                                         @RequestBody @Valid DemandeDeclaratifDTO dto) {
        return ResponseEntity.ok(demandeDeclaratifService.update(id, dto));
    }

    /**
     * `search` est un RACCOURCI, pas une capacite nouvelle : le QueryService
     * traduit deja `?search.contains=foo` en OU sur les colonnes principales. Ce
     * parametre plat accepte `?search=foo` en plus, la forme d'homologation et du
     * Reseau.
     */
    @GetMapping("/demande-declaratifs")
    public ResponseEntity<Page<DemandeDeclaratifDTO>> getAll(DemandeDeclaratifCriteria criteria,
                                                               Pageable pageable,
                                                               @RequestParam(value = "size", required = false) Integer size,
                                                               @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeDeclaratifService.findAll(criteria, pageable, size));
    }

    /** Le total, sans la page : le front s'en sert pour un compteur. */
    @GetMapping("/demande-declaratifs/count")
    public ResponseEntity<Long> countAll(DemandeDeclaratifCriteria criteria,
                                         @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeDeclaratifQueryService.countByCriteria(criteria));
    }

    /**
     * Meme requete, restreinte aux dossiers que l'utilisateur courant a le droit de voir
     * (ou, avec `uuid`, un autre employe : « Suivi de performance »).
     */
    @GetMapping("/demande-declaratifs/mine")
    public ResponseEntity<Page<DemandeDeclaratifDTO>> getMine(DemandeDeclaratifCriteria criteria,
                                                                Pageable pageable,
                                                                @RequestParam(value = "size", required = false) Integer size,
                                                                @RequestParam(value = "masks", required = false) List<Integer> masks,
                                                                @RequestParam(value = "search", required = false) String search,
                                                                @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeDeclaratifQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEffectifs));
    }

    @GetMapping("/demande-declaratifs/mine/count")
    public ResponseEntity<Long> countMine(DemandeDeclaratifCriteria criteria,
                                          @RequestParam(value = "masks", required = false) List<Integer> masks,
                                          @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeDeclaratifQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesEffectifs));
    }

    // ------------------------------------------- les listes nommees d'ASI
    //
    // Elles n'ajoutent AUCUNE capacite : `/demande-declaratifs/mine?masks=...`
    // fait deja exactement cela. Ce sont les NOMS qu'emploie homologation, et
    // que le front d'ASI connait, comme au Reseau.
    //
    //   findAllDemandeDeclaratifs        -> masques 1, 2 et 4 (tout ce qu'on peut voir)
    //   findAllDemandeDeclaratifsEncours -> masque 2 seul (les dossiers en cours)

    @GetMapping("/findAllDemandeDeclaratifs")
    public ResponseEntity<Page<DemandeDeclaratifDTO>> findAllDemandeDeclaratifs(
            DemandeDeclaratifCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeDeclaratifQueryService.findByCriteriaAcl(
                criteria, pageable, size, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeDeclaratifs/count")
    public ResponseEntity<Long> countAllDemandeDeclaratifs(
            DemandeDeclaratifCriteria criteria,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeDeclaratifQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeDeclaratifsEncours")
    public ResponseEntity<Page<DemandeDeclaratifDTO>> findAllDemandeDeclaratifsEncours(
            DemandeDeclaratifCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeDeclaratifQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEnCours()));
    }

    @GetMapping("/findAllDemandeDeclaratifsEncours/count")
    public ResponseEntity<Long> countAllDemandeDeclaratifsEncours(
            DemandeDeclaratifCriteria criteria,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeDeclaratifQueryService.countByCriteriaAcl(
                criteria, sidsDe(uuid), masquesEnCours()));
    }

    /**
     * Change l'etape du dossier et note qui le traite.
     *
     * En GET, comme chez homologation et au Reseau, bien que la methode ecrive :
     * la forme est conservee pour que le front n'ait pas deux conventions.
     */
    @GetMapping("/updateStepDemandeDeclaratif")
    public ResponseEntity<DemandeDeclaratifDTO> updateStep(
            @RequestParam(value = "idDossier") Long idDossier,
            @RequestParam(value = "step") Long step,
            @RequestParam(value = "username") String username,
            @RequestParam(value = "sid", required = false) String sid) {
        return ResponseEntity.ok(demandeDeclaratifService.updateStep(idDossier, step, username, sid));
    }

    @GetMapping("/demande-declaratifs/{id}")
    public ResponseEntity<DemandeDeclaratifDTO> getOne(@PathVariable Long id) {
        return demandeDeclaratifService.findOne(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PreAuthorize("hasAuthority(@kernelService.declaratif_role_canReadDeclaratif())")
    @GetMapping("/demande-declaratif/{id}")
    public DemandeDeclaratifOutputDTO detail(@PathVariable Long id) {
        return demandeDeclaratifService.byId(id);
    }

    @PreAuthorize("hasAuthority(@kernelService.declaratif_role_canEditDeclaratif())")
    @DeleteMapping("/demande-declaratifs/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        demandeDeclaratifService.delete(id, aclClass());
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------- workflow

    @PreAuthorize("hasAuthority(@kernelService.declaratif_role_canCreateDeclaratif())")
    @PatchMapping("/firstSubmitDemandeDeclaratif")
    public DemandeDeclaratifOutputDTO firstSubmit(@RequestBody @Valid DemandeDeclaratifInputDTO input) throws Exception {
        // Valide AVANT aclClass() : celui-ci est un appel Feign au kernel. Sans cet
        // ordre, un dossier incomplet exigerait un aller-retour reseau pour se voir
        // refuser, et une panne du kernel masquerait la vraie raison du refus.
        demandeDeclaratifService.exigerPourSoumission(input);
        return demandeDeclaratifService.initAndSubmit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.declaratif_role_canEditDeclaratif())")
    @PatchMapping("/submitDemandeDeclaratif")
    public DemandeDeclaratifOutputDTO submit(@RequestBody @Valid DemandeDeclaratifInputDTO input) throws Exception {
        // La validation de depot est faite par le service, et seulement a la saisie.
        return demandeDeclaratifService.submit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.declaratif_role_canEditDeclaratif())")
    @PatchMapping("/saveDemandeDeclaratifAsDraft")
    public DemandeDeclaratifOutputDTO saveAsDraft(@RequestBody @Valid DemandeDeclaratifInputDTO input) {
        return demandeDeclaratifService.saveAsDraft(input, aclClass());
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
    @GetMapping("/initClassDemandeDeclaratif")
    public void initClassDemandeDeclaratif() {
        kernelService.initVaraible();
        kernelService.initSequences();
        kernelService.initClassDemandeDeclaratif();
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
        if (binder.getTarget() instanceof DemandeDeclaratifCriteria) {
            binder.setDisallowedFields("search");
        }
    }

    private void appliquerRecherche(DemandeDeclaratifCriteria criteria, String search) {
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
