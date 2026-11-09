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
import picosoft.biz.arcep.domain.numerocourt.DemandeNumeroCourt;
import picosoft.biz.arcep.service.DemandeNumeroCourtQueryService;
import picosoft.biz.arcep.service.DemandeNumeroCourtService;
import picosoft.biz.arcep.service.criteria.DemandeNumeroCourtCriteria;
import picosoft.biz.arcep.service.dto.DemandeNumeroCourtDTO;
import picosoft.biz.arcep.service.dto.DemandeNumeroCourtInputDTO;
import picosoft.biz.arcep.service.dto.DemandeNumeroCourtOutputDTO;
import picosoft.biz.arcep.service.dto.RessourceAttribueeDTO;

import io.github.jhipster.service.filter.StringFilter;

import java.util.ArrayList;
import java.util.List;

/**
 * Dossier de demande d'attribution d'un numero court. Mince par construction :
 * il resout l'AclClass et delegue au service, comme les controleurs
 * d'homologation. Memes adresses, a leur nom pres, que DemandeUssdController et
 * DemandeReseauController.
 */
@RestController
@RequestMapping("/api")
public class DemandeNumeroCourtController {

    private final DemandeNumeroCourtService demandeNumeroCourtService;
    private final DemandeNumeroCourtQueryService demandeNumeroCourtQueryService;
    private final KernelInterface kernelInterface;
    private final KernelService kernelService;
    private final CurrentUser currentUser;

    public DemandeNumeroCourtController(DemandeNumeroCourtService demandeNumeroCourtService,
                                         DemandeNumeroCourtQueryService demandeNumeroCourtQueryService,
                                         KernelInterface kernelInterface,
                                         KernelService kernelService,
                                         CurrentUser currentUser) {
        this.demandeNumeroCourtService = demandeNumeroCourtService;
        this.demandeNumeroCourtQueryService = demandeNumeroCourtQueryService;
        this.kernelInterface = kernelInterface;
        this.kernelService = kernelService;
        this.currentUser = currentUser;
    }

    private AclClass aclClass() {
        return kernelInterface.getaclClassByClassName(DemandeNumeroCourt.class.getName());
    }

    // ------------------------------------------------------------------ CRUD

    @PostMapping("/demande-numerocourts")
    public ResponseEntity<DemandeNumeroCourtDTO> create(@RequestBody @Valid DemandeNumeroCourtDTO dto) {
        return ResponseEntity.ok(demandeNumeroCourtService.save(dto));
    }

    @PutMapping("/demande-numerocourts/{id}")
    public ResponseEntity<DemandeNumeroCourtDTO> update(@PathVariable Long id,
                                                         @RequestBody @Valid DemandeNumeroCourtDTO dto) {
        return ResponseEntity.ok(demandeNumeroCourtService.update(id, dto));
    }

    /**
     * `search` est un RACCOURCI, pas une capacite nouvelle.
     *
     * Le filtre existe deja : `DemandeNumeroCourtCriteria` porte un `StringFilter
     * search` que le QueryService traduit en OU sur les colonnes principales.
     * Un appelant peut donc deja ecrire `?search.contains=foo`. Ce parametre
     * plat accepte `?search=foo` en plus -- c'est la forme qu'emploie
     * homologation, et celle que le front connait.
     */
    @GetMapping("/demande-numerocourts")
    public ResponseEntity<Page<DemandeNumeroCourtDTO>> getAll(DemandeNumeroCourtCriteria criteria,
                                                               Pageable pageable,
                                                               @RequestParam(value = "size", required = false) Integer size,
                                                               @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtService.findAll(criteria, pageable, size));
    }

    /**
     * Le total, sans la page. Homologation en expose un par liste ; le front
     * s'en sert pour afficher un compteur sans rapatrier de lignes.
     */
    @GetMapping("/demande-numerocourts/count")
    public ResponseEntity<Long> countAll(DemandeNumeroCourtCriteria criteria,
                                         @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtQueryService.countByCriteria(criteria));
    }

    /**
     * Meme requete, restreinte aux dossiers que l'utilisateur courant a le droit de voir
     * (ou, avec `uuid`, un autre employe : « Suivi de performance »).
     */
    @GetMapping("/demande-numerocourts/mine")
    public ResponseEntity<Page<DemandeNumeroCourtDTO>> getMine(DemandeNumeroCourtCriteria criteria,
                                                                Pageable pageable,
                                                                @RequestParam(value = "size", required = false) Integer size,
                                                                @RequestParam(value = "masks", required = false) List<Integer> masks,
                                                                @RequestParam(value = "search", required = false) String search,
                                                                @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeNumeroCourtQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEffectifs));
    }

    @GetMapping("/demande-numerocourts/mine/count")
    public ResponseEntity<Long> countMine(DemandeNumeroCourtCriteria criteria,
                                          @RequestParam(value = "masks", required = false) List<Integer> masks,
                                          @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        List<Integer> masquesEffectifs = (masks == null || masks.isEmpty()) ? List.of(1, 2, 4) : masks;
        return ResponseEntity.ok(demandeNumeroCourtQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesEffectifs));
    }

    // ------------------------------------------- les listes nommees d'ASI
    //
    // Elles n'ajoutent AUCUNE capacite : `/demande-numerocourts/mine?masks=...`
    // fait deja exactement cela. Ce sont les NOMS qu'emploie homologation, et
    // que le front d'ASI connait -- d'ou leur presence, pour que les ecrans se
    // transposent sans reecrire leurs appels.
    //
    //   findAllDemandeNumeroCourts        -> masques 1, 2 et 4 (tout ce qu'on peut voir)
    //   findAllDemandeNumeroCourtsEncours -> masque 2 seul (les dossiers en cours)

    @GetMapping("/findAllDemandeNumeroCourts")
    public ResponseEntity<Page<DemandeNumeroCourtDTO>> findAllDemandeNumeroCourts(
            DemandeNumeroCourtCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtQueryService.findByCriteriaAcl(
                criteria, pageable, size, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeNumeroCourts/count")
    public ResponseEntity<Long> countAllDemandeNumeroCourts(
            DemandeNumeroCourtCriteria criteria,
            @RequestParam(value = "search", required = false) String search) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtQueryService.countByCriteriaAcl(
                criteria, currentUser.getSid(), masquesTous()));
    }

    @GetMapping("/findAllDemandeNumeroCourtsEncours")
    public ResponseEntity<Page<DemandeNumeroCourtDTO>> findAllDemandeNumeroCourtsEncours(
            DemandeNumeroCourtCriteria criteria, Pageable pageable,
            @RequestParam(value = "size", required = false) Integer size,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtQueryService.findByCriteriaAcl(
                criteria, pageable, size, sidsDe(uuid), masquesEnCours()));
    }

    @GetMapping("/findAllDemandeNumeroCourtsEncours/count")
    public ResponseEntity<Long> countAllDemandeNumeroCourtsEncours(
            DemandeNumeroCourtCriteria criteria,
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "uuid", required = false) String uuid) {
        appliquerRecherche(criteria, search);
        return ResponseEntity.ok(demandeNumeroCourtQueryService.countByCriteriaAcl(
                criteria, sidsDe(uuid), masquesEnCours()));
    }

    /**
     * Change l'etape du dossier et note qui le traite.
     *
     * En GET, comme chez homologation, bien que la methode ecrive. La forme est
     * heritee ; elle est conservee pour que le front n'ait pas deux conventions
     * a suivre selon le module.
     */
    @GetMapping("/updateStepDemandeNumeroCourt")
    public ResponseEntity<DemandeNumeroCourtDTO> updateStep(
            @RequestParam(value = "idDossier") Long idDossier,
            @RequestParam(value = "step") Long step,
            @RequestParam(value = "username") String username,
            @RequestParam(value = "sid", required = false) String sid) {
        return ResponseEntity.ok(demandeNumeroCourtService.updateStep(idDossier, step, username, sid));
    }

    // ------------------------------------------------------------- internes

    /**
     * `search` est lu a la main (appliquerRecherche) : on l'ote du binding pour
     * que `?search=foo` ne tente pas de construire un StringFilter depuis une
     * chaine. Meme garde que HomologationController.initBinder.
     */
    @InitBinder
    public void initBinder(WebDataBinder binder) {
        if (binder.getTarget() instanceof DemandeNumeroCourtCriteria) {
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

    private void appliquerRecherche(DemandeNumeroCourtCriteria criteria, String search) {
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

    @GetMapping("/demande-numerocourts/{id}")
    public ResponseEntity<DemandeNumeroCourtDTO> getOne(@PathVariable Long id) {
        return demandeNumeroCourtService.findOne(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Les numeros courts -- et numeros d'urgence -- deja attribues hors du dossier {id} :
     * la Numerotation les confronte au numero souhaite, l'Etude au numero qu'elle saisit.
     */
    @PreAuthorize("hasAuthority(@kernelService.numerocourt_role_canReadNumeroCourt())")
    @GetMapping("/demande-numerocourts/{id}/attribues-ailleurs")
    public List<RessourceAttribueeDTO> attribuesAilleurs(@PathVariable Long id) {
        return demandeNumeroCourtService.numerosAttribuesAilleurs(id, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.numerocourt_role_canReadNumeroCourt())")
    @GetMapping("/demande-numerocourt/{id}")
    public DemandeNumeroCourtOutputDTO detail(@PathVariable Long id) {
        return demandeNumeroCourtService.byId(id);
    }

    @PreAuthorize("hasAuthority(@kernelService.numerocourt_role_canEditNumeroCourt())")
    @DeleteMapping("/demande-numerocourts/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        demandeNumeroCourtService.delete(id, aclClass());
        return ResponseEntity.noContent().build();
    }

    // -------------------------------------------------------------- workflow

    @PreAuthorize("hasAuthority(@kernelService.numerocourt_role_canCreateNumeroCourt())")
    @PatchMapping("/firstSubmitDemandeNumeroCourt")
    public DemandeNumeroCourtOutputDTO firstSubmit(@RequestBody @Valid DemandeNumeroCourtInputDTO input) throws Exception {
        // Valide AVANT aclClass() : celui-ci est un appel Feign au kernel. Sans cet
        // ordre, un dossier incomplet exigerait un aller-retour reseau pour se voir
        // refuser, et une panne du kernel masquerait la vraie raison du refus.
        demandeNumeroCourtService.exigerPourSoumission(input);
        return demandeNumeroCourtService.initAndSubmit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.numerocourt_role_canEditNumeroCourt())")
    @PatchMapping("/submitDemandeNumeroCourt")
    public DemandeNumeroCourtOutputDTO submit(@RequestBody @Valid DemandeNumeroCourtInputDTO input) throws Exception {
        // La validation de depot est faite par le service, et seulement a la saisie.
        return demandeNumeroCourtService.submit(input, aclClass());
    }

    @PreAuthorize("hasAuthority(@kernelService.numerocourt_role_canEditNumeroCourt())")
    @PatchMapping("/saveDemandeNumeroCourtAsDraft")
    public DemandeNumeroCourtOutputDTO saveAsDraft(@RequestBody @Valid DemandeNumeroCourtInputDTO input) {
        return demandeNumeroCourtService.saveAsDraft(input, aclClass());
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
     * Ne pose pas fw_process : le rattachement de la classe a processNumeroCourt
     * reste un second geste, a faire dans l'administration du kernel.
     */
    @GetMapping("/initClassDemandeNumeroCourt")
    public void initClassDemandeNumeroCourt() {
        kernelService.initVaraible();
        kernelService.initSequences();
        kernelService.initClassDemandeNumeroCourt();
    }
}
