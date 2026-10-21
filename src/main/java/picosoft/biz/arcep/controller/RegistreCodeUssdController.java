package picosoft.biz.arcep.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import picosoft.biz.arcep.domain.ussd.enumeration.StatutCodeUssd;
import picosoft.biz.arcep.service.RegistreCodeUssdService;
import picosoft.biz.arcep.service.dto.ChangementStatutCodeUssdDTO;
import picosoft.biz.arcep.service.dto.RegistreCodeUssdDTO;

import java.util.List;

/**
 * Le registre des codes USSD attribues : la consultation, et le changement de statut
 * que le service reserve au Chef Centre. Les codes y entrent seuls, a la cloture
 * d'un dossier USSD : il n'y a pas d'ajout ni de suppression a la main.
 */
@RestController
@RequestMapping("/api")
public class RegistreCodeUssdController {

    private final RegistreCodeUssdService registreCodeUssdService;

    public RegistreCodeUssdController(RegistreCodeUssdService registreCodeUssdService) {
        this.registreCodeUssdService = registreCodeUssdService;
    }

    @PreAuthorize("hasAuthority(@kernelService.ussd_role_canReadUssd())")
    @GetMapping("/registre-codes-ussd")
    public List<RegistreCodeUssdDTO> lister(@RequestParam(value = "operateur", required = false) String operateur,
                                            @RequestParam(value = "statut", required = false) StatutCodeUssd statut,
                                            @RequestParam(value = "code", required = false) String code) {
        return registreCodeUssdService.lister(operateur, statut, code);
    }

    @PreAuthorize("hasAuthority(@kernelService.ussd_role_canReadUssd())")
    @PutMapping("/registre-codes-ussd/{id}/statut")
    public RegistreCodeUssdDTO changerStatut(@PathVariable Long id, @RequestBody ChangementStatutCodeUssdDTO corps) {
        return registreCodeUssdService.changerStatut(id, corps.getStatut(), corps.getMotif());
    }
}
