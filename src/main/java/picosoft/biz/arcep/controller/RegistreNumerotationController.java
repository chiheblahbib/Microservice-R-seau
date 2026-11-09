package picosoft.biz.arcep.controller;

import org.springframework.web.bind.annotation.*;
import picosoft.biz.arcep.domain.shared.enumeration.StatutRessourceNumerotation;
import picosoft.biz.arcep.domain.shared.enumeration.TypeRessourceNumerotation;
import picosoft.biz.arcep.service.RegistreNumerotationService;
import picosoft.biz.arcep.service.dto.ChangementStatutRessourceDTO;
import picosoft.biz.arcep.service.dto.ImportRegistreDTO;
import picosoft.biz.arcep.service.dto.RegistreNumerotationDTO;
import picosoft.biz.arcep.service.dto.RessourceRegistreDTO;

import java.util.List;

/**
 * Le registre des ressources de numerotation attribuees : la consultation, et les ecritures
 * que le service reserve au Directeur DRRRS (changement de statut, ajout et import des
 * ressources d'avant la plateforme). Les autres ressources y entrent seules, a la cloture
 * d'un dossier de Numerotation.
 *
 * Pas de @PreAuthorize, comme le point d'entree des delais (WorkflowRessource) : le
 * registre est commun aux six types, et un role de type (ussd_can_read_ussd...) en
 * fermerait l'acces a qui n'instruit pas ce type. L'ecriture est gardee par le service
 * (role_directeur_drrrs). La lecture aussi, depuis le 09/11/2026 : le registre ne se consulte
 * qu'a l'Etude, par ses agents et par le Directeur DRRRS (RegistreNumerotationService.ROLES_ETUDE).
 */
@RestController
@RequestMapping("/api")
public class RegistreNumerotationController {

    private final RegistreNumerotationService registreNumerotationService;

    public RegistreNumerotationController(RegistreNumerotationService registreNumerotationService) {
        this.registreNumerotationService = registreNumerotationService;
    }

    @GetMapping("/registre-numerotation")
    public List<RegistreNumerotationDTO> lister(
            @RequestParam(value = "type", required = false) TypeRessourceNumerotation type,
            @RequestParam(value = "operateur", required = false) String operateur,
            @RequestParam(value = "statut", required = false) StatutRessourceNumerotation statut,
            @RequestParam(value = "code", required = false) String code) {
        return registreNumerotationService.lister(type, operateur, statut, code);
    }

    /** Une ressource attribuee avant la plateforme (Directeur DRRRS, garde par le service). */
    @PostMapping("/registre-numerotation")
    public RegistreNumerotationDTO ajouter(@RequestBody RessourceRegistreDTO ressource) {
        return registreNumerotationService.ajouter(ressource);
    }

    /** Import de ces ressources : compte rendu par ligne, puis tout ou rien (Directeur DRRRS). */
    @PostMapping("/registre-numerotation/import")
    public ImportRegistreDTO importer(@RequestBody List<RessourceRegistreDTO> lignes,
                                      @RequestParam(value = "simulation", defaultValue = "true") boolean simulation) {
        return registreNumerotationService.importer(lignes, simulation);
    }

    @PutMapping("/registre-numerotation/{id}/statut")
    public RegistreNumerotationDTO changerStatut(@PathVariable Long id, @RequestBody ChangementStatutRessourceDTO corps) {
        return registreNumerotationService.changerStatut(id, corps.getStatut(), corps.getMotif());
    }
}
