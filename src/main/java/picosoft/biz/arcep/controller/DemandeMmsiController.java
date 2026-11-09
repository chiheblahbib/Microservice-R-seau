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
import picosoft.biz.arcep.domain.mmsi.DemandeMmsi;
import picosoft.biz.arcep.service.DemandeMmsiQueryService;
import picosoft.biz.arcep.service.DemandeMmsiService;
import picosoft.biz.arcep.service.criteria.DemandeMmsiCriteria;
import picosoft.biz.arcep.service.dto.DemandeMmsiDTO;
import picosoft.biz.arcep.service.dto.DemandeMmsiInputDTO;
import picosoft.biz.arcep.service.dto.DemandeMmsiOutputDTO;
import picosoft.biz.arcep.service.dto.RessourceAttribueeDTO;

import io.github.jhipster.service.filter.StringFilter;

import java.util.ArrayList;
import java.util.List;

/**
 * Dossier de demande de numero d'identification du service mobile maritime
 * (MMSI). Mince par construction : il resout l'AclClass et delegue au service,
 * comme les controleurs d'homologation. Memes adresses, a leur nom pres, que
 * DemandeUssdController et DemandeReseauController.
 */
@RestController
@RequestMapping("/api")
public class DemandeMmsiController {

    private final DemandeMmsiService demandeMmsiService;
    private final DemandeMmsiQueryService demandeMmsiQueryService;
    private final KernelInterface kernelInterface;
    private final KernelService kernelService;
    private final CurrentUser currentUser;

    public DemandeMmsiController(DemandeMmsiService demandeMmsiService,
                                         DemandeMmsiQueryService demandeMmsiQueryService,
                                         KernelInterface kernelInterface,
                                         KernelService kernelService,
                                         CurrentUser currentUser) {
        this.demandeMmsiService = demandeMmsiService;
        this.demandeMmsiQueryService = demandeMmsiQueryService;
        this.kernelInterface = kernelInterface;
        this.kernelService = kernelService;
        this.currentUser = currentUser;
    }

    private AclClass aclClass() {
        return kernelInterface.getaclClassByClassName(DemandeMmsi.class.getName());
    }

    // ------------------------------------------------------------------ CRUD

    @PostMapping("/demande-mmsis")
    public ResponseEntity<DemandeMmsiDTO> create(@RequestBody @Valid DemandeMmsiDTO dto) {
        return ResponseEntity.ok(demandeMmsiService.save(dto));
    }

    @PutMapping("/demande-mmsis/{id}")
    public ResponseEntity<DemandeMmsiDTO> update(@PathVariable Long id,
                                                         @RequestBody @Valid DemandeMmsiDTO dto) {
        return ResponseEntity.ok(demandeMmsiService.update(id, dto));
    }

    /**
     * `search` est un RACCOURCI, pas une capacite nouvelle.
     *
     * Le filtre existe deja : `DemandeMmsiCriteria` porte un `StringFilter
     * search` que le QueryService traduit en OU sur les colonnes principales.
     * Un appelant peut donc deja ecrire `?search.contains=foo`. Ce parametre
     * plat accepte `?search=foo` en plus -- c'est la forme qu'emploie
     * homologation, et celle que le front connait.
     */
    @GetMapping("/demande-mmsis")
    public ResponseEntity<Page<DemandeMmsiDTO>> getAll(DemandeMmsiCriteria criteria,
                                                               Pageable pageable,
                                                               @RequestParam(value = "size", required = false) Integer size,
                                                               @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeMmsiService.findAll(criteria, pageable, size));
    }

    /**
     * Le total, sans la page. Homologation en expose un par liste ; le front
     * s'en sert pour afficher un compteur sans rapatrier de lignes.
     */
    @GetMapping("/demande-mmsis/count")
    public ResponseEntity<Long> countAll(DemandeMmsiCriteria criteria,
                                         @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeMmsiQueryService.countByCriteria(criteria));
    }

    /**
     * Meme requete, restreinte aux dossiers que l'utilisateur courant a le droit de voir
     * (ou, avec `uuid`, un autre employe : « Suivi de performance »).
     */
    @GetMapping("/demande-mmsis/mine")
    public ResponseEntity<Page<DemandeMmsiDTO>> getMine(DemandeMmsiCriteria criteria,
                                                                Pageable pageable,
                                                                @RequestParam(value = "size", required = false) Integer size,
                                                                @RequestParam(value = "masks", required = false) List<Integer> masks,
                                                                @RequestParam(value = "search", required = false) String search,
                                                                @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeMmsiQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEffectifs));
    }

    @GetMapping("/demande-mmsis/mine/count")
    public ResponseEntity<Long> countMine(DemandeMmsiCriteria criteria,
                                          @RequestParam(value = "masks", required = false) List<Integer> masks,
                                          @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeMmsiQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesEffectifs));
    }

    // ------------------------------------------- les listes nommees d'ASI
    //
    // Elles n'ajoutent AUCUNE capacite : `/demande-mmsis/mine?masks=...`
    // fait deja exactement cela. Ce sont les NOMS qu'emploie homologation, et
    // que le front d'ASI connait -- d'ou leur presence, pour que les ecrans se
    // transposent sans reecrire leurs appels.
    //
    //   findAllDemandeMmsis        -> masques 1, 2 et 4 (tout ce qu'on peut voir)
    //   findAllDemandeMmsisEncours -> masque 2 seul (les dossiers en cours)

    @GetMapping("/findAllDemandeMmsis")
    public ResponseEntity<Page<DemandeMmsiDTO>> findAllDemandeMmsis(
            DemandeMmsiCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeMmsiQueryService.findByCriteriaAcl(
                criteria, pageable, size, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeMmsis/count")
    public ResponseEntity<Long> countAllDemandeMmsis(
            DemandeMmsiCriteria criteria,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeMmsiQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeMmsisEncours")
    public ResponseEntity<Page<DemandeMmsiDTO>> findAllDemandeMmsisEncours(
            DemandeMmsiCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeMmsiQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEnCours()));
    }

    @GetMapping("/findAllDemandeMmsisEncours/count")
    public ResponseEntity<Long> countAllDemandeMmsisEncours(
            DemandeMmsiCriteria criteria,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeMmsiQueryService.countByCriteriaAcl(
                criteria, sidsDe(uuid), masquesEnCours()));
    }

    /**
     * Change l'etape du dossier et note qui le traite.
     *
     * En GET, comme chez homologation, bien que la methode ecrive. La forme est
     * heritee ; elle est conservee pour que le front n'ait pas deux conventions
     * a suivre selon le module.
     */
    @GetMapping("/updateStepDemandeMmsi")
    public ResponseEntity<DemandeMmsiDTO> updateStep(
            @RequestParam(value = "idDossier") Long idDossier,
            @RequestParam(value = "step") Long step,
            @RequestParam(value = "username") String username,
            @RequestParam(value = "sid", required = false) String sid) {
        return ResponseEntity.ok(demandeMmsiService.updateStep(idDossier, step, username, sid));
    }

    // ------------------------------------------------------------- internes

    /**
     * `search` est lu a la main (appliquerRecherche) : on l'ote du binding pour
     * que `?search=foo` ne tente pas de construire un StringFilter depuis une
     * chaine. Meme garde que HomologationController.initBinder.
     */
    @InitBinder
    public void initBinder(WebDataBinder binder) {
        if (binder.getTarget() instanceof DemandeMmsiCriteria) {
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

    private void appliquerRecherche(DemandeMmsiCriteria criteria, String search) {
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

    @GetMapping("/demande-mmsis/{id}")
    public ResponseEntity<DemandeMmsiDTO> getOne(@PathVariable Long id) {
        return demandeMmsiService.findOne(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Les MMSI deja attribues hors du dossier {id} -- registre, puis autres dossiers :
     * l'Etude technique les confronte au MMSI qu'elle saisit.
     */
    @PreAuthorize("hasAuthority(@kernelService.mmsi_role_canReadMmsi())")
    @GetMapping("/demande-mmsis/{id}/attribues-ailleurs")
    public List<RessourceAttribueeDTO> attribuesAilleurs(@PathVariable Long id) {
        return demandeMmsiService.mmsiAttribuesAilleurs(id, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.mmsi_role_canReadMmsi())")
    @GetMapping("/demande-mmsi/{id}")
    public DemandeMmsiOutputDTO detail(@PathVariable Long id) {
        return demandeMmsiService.byId(id);
    }

    @PreAuthorize("hasAuthority(@kernelService.mmsi_role_canEditMmsi())")
    @DeleteMapping("/demande-mmsis/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        demandeMmsiService.delete(id, aclClass());
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------- workflow

    @PreAuthorize("hasAuthority(@kernelService.mmsi_role_canCreateMmsi())")
    @PatchMapping("/firstSubmitDemandeMmsi")
    public DemandeMmsiOutputDTO firstSubmit(@RequestBody @Valid DemandeMmsiInputDTO input) throws Exception {
        // Valide AVANT aclClass() : celui-ci est un appel Feign au kernel. Sans cet
        // ordre, un dossier incomplet exigerait un aller-retour reseau pour se voir
        // refuser, et une panne du kernel masquerait la vraie raison du refus.
        demandeMmsiService.exigerPourSoumission(input);
        return demandeMmsiService.initAndSubmit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.mmsi_role_canEditMmsi())")
    @PatchMapping("/submitDemandeMmsi")
    public DemandeMmsiOutputDTO submit(@RequestBody @Valid DemandeMmsiInputDTO input) throws Exception {
        // La validation de depot est faite par le service, et seulement a la saisie.
        return demandeMmsiService.submit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.mmsi_role_canEditMmsi())")
    @PatchMapping("/saveDemandeMmsiAsDraft")
    public DemandeMmsiOutputDTO saveAsDraft(@RequestBody @Valid DemandeMmsiInputDTO input) {
        return demandeMmsiService.saveAsDraft(input, aclClass());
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
     * Ne pose pas fw_process : le rattachement de la classe a processMmsi
     * reste un second geste, a faire dans l'administration du kernel.
     */
    @GetMapping("/initClassDemandeMmsi")
    public void initClassDemandeMmsi() {
        kernelService.initVaraible();
        kernelService.initSequences();
        kernelService.initClassDemandeMmsi();
    }
}
