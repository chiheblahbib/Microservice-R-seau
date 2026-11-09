package picosoft.biz.arcep.controller;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import picosoft.biz.arcep.client.kernel.intercomm.KernelInterface;
import picosoft.biz.arcep.client.kernel.model.acl.AclClass;
import picosoft.biz.arcep.controller.errors.BadRequestAlertException;
import picosoft.biz.arcep.domain.shared.DemandeComplement;
import picosoft.biz.arcep.domain.shared.ReponseDemandeComplement;
import picosoft.biz.arcep.service.DemandeComplementService;
import picosoft.biz.arcep.service.ReponseDemandeComplementService;
import picosoft.biz.arcep.service.dto.ReponseDemandeComplementDTO;
import picosoft.biz.arcep.service.dto.ReponseDemandeComplementInputDTO;
import picosoft.biz.arcep.service.dto.ReponseDemandeComplementResultDTO;

import java.util.Optional;

@RestController
@RequestMapping("/api")
public class ReponseDemandeComplementController {

    private final ReponseDemandeComplementService reponseDemandeComplementService;
    private final KernelInterface kernelInterface;
    private final DemandeComplementService demandeComplementService;

    public ReponseDemandeComplementController(ReponseDemandeComplementService reponseDemandeComplementService,
                                              KernelInterface kernelInterface,
                                              DemandeComplementService demandeComplementService) {
        this.reponseDemandeComplementService = reponseDemandeComplementService;
        this.kernelInterface = kernelInterface;
        this.demandeComplementService = demandeComplementService;
    }

    /**
     * Une reponse suit sa demande de complement (09/11/2026) : qui ne peut pas lire la demande -- le
     * kernel en decide, voir DemandeComplementService.findOneWithPermission -- ne lit ni n'ecrit sa
     * reponse. Le demandeur en ligne repond ainsi a la sienne, et a elle seule.
     */
    private void exigerLaDemande(Long demandeComplementId) {
        if (demandeComplementId == null) {
            throw new BadRequestAlertException("La demande de complement de la reponse est obligatoire",
                    "reponseDemandeComplement", "demandecomplementnull");
        }
        demandeComplementService.findOneWithPermission(demandeComplementId);
    }

    @PostMapping("/reponse-demande-complements")
    public ResponseEntity<ReponseDemandeComplementResultDTO> createReponseDemandeComplement(@RequestBody ReponseDemandeComplementInputDTO inputDTO) throws Exception {
        exigerLaDemande(inputDTO.getDemandeComplementId());
        AclClass aclClass = kernelInterface.getaclClassByClassName(ReponseDemandeComplement.class.getName());
        ReponseDemandeComplementResultDTO result = reponseDemandeComplementService.createReponseWithAttachements(inputDTO, aclClass);
        return ResponseEntity.ok(result);
    }

    @PutMapping("/reponse-demande-complements/{id}")
    public ResponseEntity<ReponseDemandeComplementDTO> updateReponseDemandeComplement(@PathVariable Long id, @RequestBody ReponseDemandeComplementDTO reponseDemandeComplementDTO) {
        ReponseDemandeComplementDTO existante = reponseDemandeComplementService.findOne(id)
                .orElseThrow(() -> new BadRequestAlertException("Reponse introuvable",
                        "reponseDemandeComplement", "idnotfound"));
        exigerLaDemande(existante.getDemandeComplementId());
        // Une reponse reste attachee a sa demande.
        reponseDemandeComplementDTO.setDemandeComplementId(existante.getDemandeComplementId());
        ReponseDemandeComplementDTO result = reponseDemandeComplementService.update(id, reponseDemandeComplementDTO);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/reponse-demande-complements")
    public ResponseEntity<Page<ReponseDemandeComplementDTO>> getAllReponseDemandeComplements(Pageable pageable) {
        Page<ReponseDemandeComplementDTO> page = reponseDemandeComplementService.findAll(pageable);
        return ResponseEntity.ok(page);
    }

    @GetMapping("/reponse-demande-complements/{id}")
    public ResponseEntity<ReponseDemandeComplementDTO> getReponseDemandeComplement(@PathVariable Long id) {
        Optional<ReponseDemandeComplementDTO> dto = reponseDemandeComplementService.findOne(id);
        dto.ifPresent(r -> exigerLaDemande(r.getDemandeComplementId()));
        return dto.map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/reponse-demande-complements/by-demande-complement/{demandeComplementId}")
    public ResponseEntity<ReponseDemandeComplementDTO> getReponseDemandeComplementByDemandeComplementId(@PathVariable Long demandeComplementId) {
        exigerLaDemande(demandeComplementId);
        Optional<ReponseDemandeComplementDTO> dto = reponseDemandeComplementService.findByDemandeComplementId(demandeComplementId);
        return dto.map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/reponse-demande-complements/{id}")
    public ResponseEntity<Void> deleteReponseDemandeComplement(@PathVariable Long id) {
        reponseDemandeComplementService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
