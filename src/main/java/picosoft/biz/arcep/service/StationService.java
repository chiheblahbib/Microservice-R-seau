package picosoft.biz.arcep.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import picosoft.biz.arcep.controller.errors.BadRequestAlertException;
import picosoft.biz.arcep.controller.errors.StationErrors;
import picosoft.biz.arcep.domain.implantation.Frequence;
import picosoft.biz.arcep.domain.implantation.Station;
import picosoft.biz.arcep.domain.shared.Attestation;
import picosoft.biz.arcep.repository.StationRepository;
import picosoft.biz.arcep.service.criteria.StationCriteria;
import picosoft.biz.arcep.service.dto.StationDTO;
import picosoft.biz.arcep.service.dto.StationOutputDTO;
import picosoft.biz.arcep.service.mapper.StationMapper;
import picosoft.biz.arcep.service.mapper.StationOutputMapper;

import javax.transaction.Transactional;
import java.util.List;
import java.util.Optional;

/**
 * Service metier de la station d'un dossier d'implantation.
 *
 * Depuis la refonte de processImplantation sur processReseau (21/10/2026), la station
 * n'a plus de circuit a elle : le dossier porte le circuit, et l'autorisation
 * d'implantation est rangee sur sa station (AttestationService.createAttestationForImplantation).
 * L'ancien circuit enfant (processStation), que plus rien n'appelait, est retire le
 * 08/11/2026.
 */
@Service
@Transactional
public class StationService {

    private final Logger log = LoggerFactory.getLogger(StationService.class);

    private final StationRepository stationRepository;
    private final StationQueryService stationQueryService;
    private final StationMapper stationMapper;
    private final StationOutputMapper stationOutputMapper;

    public StationService(StationRepository stationRepository,
                          StationQueryService stationQueryService,
                          StationMapper stationMapper,
                          StationOutputMapper stationOutputMapper) {
        this.stationRepository = stationRepository;
        this.stationQueryService = stationQueryService;
        this.stationMapper = stationMapper;
        this.stationOutputMapper = stationOutputMapper;
    }

    // ------------------------------------------------------------------ CRUD

    /** Meme regle que le dossier : si l'id existe, on charge l'instance geree. */
    public StationDTO save(StationDTO dto) {
        if (dto.getId() != null) {
            Optional<Station> existant = stationRepository.findById(dto.getId());
            if (existant.isPresent()) {
                Station gere = existant.get();
                stationMapper.partialUpdate(gere, dto);
                rattacherEnfants(gere);
                return stationMapper.toDto(stationRepository.save(gere));
            }
        }
        Station entity = stationMapper.toEntity(dto);
        rattacherEnfants(entity);
        return stationMapper.toDto(stationRepository.save(entity));
    }

    public StationDTO update(Long id, StationDTO dto) {
        Station entity = stationRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(StationErrors.OBJECT_NOT_FOUND,
                        StationErrors.CLASS, StationErrors.OBJECT_NOT_FOUND));
        stationMapper.partialUpdate(entity, dto);
        rattacherEnfants(entity);
        return stationMapper.toDto(stationRepository.save(entity));
    }

    public Page<StationDTO> findAll(StationCriteria criteria, Pageable pageable, Integer size) {
        return stationQueryService.findByCriteria(criteria, pageable, size);
    }

    public Optional<StationDTO> findOne(Long id) {
        return stationRepository.findById(id).map(stationMapper::toDto);
    }

    public List<StationDTO> findByDemandeImplantation(Long demandeImplantationId) {
        return stationMapper.toDto(stationRepository.findByDemandeImplantationId(demandeImplantationId));
    }

    public StationOutputDTO byId(Long id) {
        Station entity = stationRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(StationErrors.OBJECT_NOT_FOUND,
                        StationErrors.CLASS, StationErrors.OBJECT_NOT_FOUND));
        return stationOutputMapper.toDto(entity);
    }

    /** Meme regle que le dossier : refus si un circuit a demarre ou si l'autorisation est delivree. */
    public void delete(Long id) {
        Station entity = stationRepository.findById(id)
                .orElseThrow(() -> new BadRequestAlertException(StationErrors.OBJECT_NOT_FOUND,
                        StationErrors.CLASS, StationErrors.OBJECT_NOT_FOUND));

        if (entity.getWfProcessID() != null
                || (entity.getAttestations() != null && !entity.getAttestations().isEmpty())) {
            throw new BadRequestAlertException(StationErrors.OBJECT_ENGAGED,
                    StationErrors.CLASS, StationErrors.OBJECT_ENGAGED);
        }
        stationRepository.delete(entity);
    }

    // ------------------------------------------------------------- internes

    /** Meme raison que cote dossier : c'est l'enfant qui porte la FK. */
    private void rattacherEnfants(Station entity) {
        if (entity.getSiteImplantation() != null) {
            entity.getSiteImplantation().setStation(entity);
        }
        if (entity.getFrequences() != null) {
            for (Frequence frequence : entity.getFrequences()) {
                frequence.setStation(entity);
            }
        }
        if (entity.getAttestations() != null) {
            for (Attestation attestation : entity.getAttestations()) {
                attestation.setStation(entity);
            }
        }
    }
}
