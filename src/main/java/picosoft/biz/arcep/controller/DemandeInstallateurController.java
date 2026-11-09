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
import picosoft.biz.arcep.domain.installateur.DemandeInstallateur;
import picosoft.biz.arcep.service.DemandeInstallateurQueryService;
import picosoft.biz.arcep.service.DemandeInstallateurService;
import picosoft.biz.arcep.service.criteria.DemandeInstallateurCriteria;
import picosoft.biz.arcep.service.dto.DemandeInstallateurDTO;
import picosoft.biz.arcep.service.dto.DemandeInstallateurInputDTO;
import picosoft.biz.arcep.service.dto.DemandeInstallateurOutputDTO;

import io.github.jhipster.service.filter.StringFilter;

import java.util.ArrayList;
import java.util.List;

/**
 * Dossier d'installateur, distributeur ou sous-distributeur. Mince par
 * construction : il resout l'AclClass et delegue au service, comme les
 * controleurs d'homologation et du Reseau.
 */
@RestController
@RequestMapping("/api")
public class DemandeInstallateurController {

    private final DemandeInstallateurService demandeInstallateurService;
    private final DemandeInstallateurQueryService demandeInstallateurQueryService;
    private final KernelInterface kernelInterface;
    private final KernelService kernelService;
    private final CurrentUser currentUser;

    public DemandeInstallateurController(DemandeInstallateurService demandeInstallateurService,
                                         DemandeInstallateurQueryService demandeInstallateurQueryService,
                                         KernelInterface kernelInterface,
                                         KernelService kernelService,
                                         CurrentUser currentUser) {
        this.demandeInstallateurService = demandeInstallateurService;
        this.demandeInstallateurQueryService = demandeInstallateurQueryService;
        this.kernelInterface = kernelInterface;
        this.kernelService = kernelService;
        this.currentUser = currentUser;
    }

    private AclClass aclClass() {
        return kernelInterface.getaclClassByClassName(DemandeInstallateur.class.getName());
    }

    // ------------------------------------------------------------------ CRUD

    @PostMapping("/demande-installateurs")
    public ResponseEntity<DemandeInstallateurDTO> create(@RequestBody @Valid DemandeInstallateurDTO dto) {
        return ResponseEntity.ok(demandeInstallateurService.save(dto));
    }

    @PutMapping("/demande-installateurs/{id}")
    public ResponseEntity<DemandeInstallateurDTO> update(@PathVariable Long id,
                                                         @RequestBody @Valid DemandeInstallateurDTO dto) {
        return ResponseEntity.ok(demandeInstallateurService.update(id, dto));
    }

    /**
     * `search` est un RACCOURCI, pas une capacite nouvelle : le QueryService
     * traduit deja `?search.contains=foo` en OU sur les colonnes principales. Ce
     * parametre plat accepte `?search=foo` en plus, la forme d'homologation et du
     * Reseau.
     */
    @GetMapping("/demande-installateurs")
    public ResponseEntity<Page<DemandeInstallateurDTO>> getAll(DemandeInstallateurCriteria criteria,
                                                               Pageable pageable,
                                                               @RequestParam(value = "size", required = false) Integer size,
                                                               @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeInstallateurService.findAll(criteria, pageable, size));
    }

    /** Le total, sans la page : le front s'en sert pour un compteur. */
    @GetMapping("/demande-installateurs/count")
    public ResponseEntity<Long> countAll(DemandeInstallateurCriteria criteria,
                                         @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeInstallateurQueryService.countByCriteria(criteria));
    }

    /**
     * Meme requete, restreinte aux dossiers que l'utilisateur courant a le droit de voir
     * (ou, avec `uuid`, un autre employe : « Suivi de performance »).
     */
    @GetMapping("/demande-installateurs/mine")
    public ResponseEntity<Page<DemandeInstallateurDTO>> getMine(DemandeInstallateurCriteria criteria,
                                                                Pageable pageable,
                                                                @RequestParam(value = "size", required = false) Integer size,
                                                                @RequestParam(value = "masks", required = false) List<Integer> masks,
                                                                @RequestParam(value = "search", required = false) String search,
                                                                @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeInstallateurQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEffectifs));
    }

    @GetMapping("/demande-installateurs/mine/count")
    public ResponseEntity<Long> countMine(DemandeInstallateurCriteria criteria,
                                          @RequestParam(value = "masks", required = false) List<Integer> masks,
                                          @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeInstallateurQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesEffectifs));
    }

    // ------------------------------------------- les listes nommees d'ASI
    //
    // Elles n'ajoutent AUCUNE capacite : `/demande-installateurs/mine?masks=...`
    // fait deja exactement cela. Ce sont les NOMS qu'emploie homologation, et
    // que le front d'ASI connait, comme au Reseau.
    //
    //   findAllDemandeInstallateurs        -> masques 1, 2 et 4 (tout ce qu'on peut voir)
    //   findAllDemandeInstallateursEncours -> masque 2 seul (les dossiers en cours)

    @GetMapping("/findAllDemandeInstallateurs")
    public ResponseEntity<Page<DemandeInstallateurDTO>> findAllDemandeInstallateurs(
            DemandeInstallateurCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeInstallateurQueryService.findByCriteriaAcl(
                criteria, pageable, size, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeInstallateurs/count")
    public ResponseEntity<Long> countAllDemandeInstallateurs(
            DemandeInstallateurCriteria criteria,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeInstallateurQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeInstallateursEncours")
    public ResponseEntity<Page<DemandeInstallateurDTO>> findAllDemandeInstallateursEncours(
            DemandeInstallateurCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeInstallateurQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEnCours()));
    }

    @GetMapping("/findAllDemandeInstallateursEncours/count")
    public ResponseEntity<Long> countAllDemandeInstallateursEncours(
            DemandeInstallateurCriteria criteria,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeInstallateurQueryService.countByCriteriaAcl(
                criteria, sidsDe(uuid), masquesEnCours()));
    }

    /**
     * Change l'etape du dossier et note qui le traite.
     *
     * En GET, comme chez homologation et au Reseau, bien que la methode ecrive :
     * la forme est conservee pour que le front n'ait pas deux conventions.
     */
    @GetMapping("/updateStepDemandeInstallateur")
    public ResponseEntity<DemandeInstallateurDTO> updateStep(
            @RequestParam(value = "idDossier") Long idDossier,
            @RequestParam(value = "step") Long step,
            @RequestParam(value = "username") String username,
            @RequestParam(value = "sid", required = false) String sid) {
        return ResponseEntity.ok(demandeInstallateurService.updateStep(idDossier, step, username, sid));
    }

    @GetMapping("/demande-installateurs/{id}")
    public ResponseEntity<DemandeInstallateurDTO> getOne(@PathVariable Long id) {
        return demandeInstallateurService.findOne(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PreAuthorize("hasAuthority(@kernelService.installateur_role_canReadInstallateur())")
    @GetMapping("/demande-installateur/{id}")
    public DemandeInstallateurOutputDTO detail(@PathVariable Long id) {
        return demandeInstallateurService.byId(id);
    }

    @PreAuthorize("hasAuthority(@kernelService.installateur_role_canEditInstallateur())")
    @DeleteMapping("/demande-installateurs/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        demandeInstallateurService.delete(id, aclClass());
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------- workflow

    @PreAuthorize("hasAuthority(@kernelService.installateur_role_canCreateInstallateur())")
    @PatchMapping("/firstSubmitDemandeInstallateur")
    public DemandeInstallateurOutputDTO firstSubmit(@RequestBody @Valid DemandeInstallateurInputDTO input) throws Exception {
        // Valide AVANT aclClass() : celui-ci est un appel Feign au kernel. Sans cet
        // ordre, un dossier incomplet exigerait un aller-retour reseau pour se voir
        // refuser, et une panne du kernel masquerait la vraie raison du refus.
        demandeInstallateurService.exigerPourSoumission(input);
        return demandeInstallateurService.initAndSubmit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.installateur_role_canEditInstallateur())")
    @PatchMapping("/submitDemandeInstallateur")
    public DemandeInstallateurOutputDTO submit(@RequestBody @Valid DemandeInstallateurInputDTO input) throws Exception {
        // La validation de depot est faite par le service, et seulement a la saisie.
        return demandeInstallateurService.submit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.installateur_role_canEditInstallateur())")
    @PatchMapping("/saveDemandeInstallateurAsDraft")
    public DemandeInstallateurOutputDTO saveAsDraft(@RequestBody @Valid DemandeInstallateurInputDTO input) {
        return demandeInstallateurService.saveAsDraft(input, aclClass());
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
    @GetMapping("/initClassDemandeInstallateur")
    public void initClassDemandeInstallateur() {
        kernelService.initVaraible();
        kernelService.initSequences();
        kernelService.initClassDemandeInstallateur();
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
        if (binder.getTarget() instanceof DemandeInstallateurCriteria) {
            binder.setDisallowedFields("search");
        }
    }

    private void appliquerRecherche(DemandeInstallateurCriteria criteria, String search) {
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
