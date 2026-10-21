package picosoft.biz.arcep.service.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.NullValuePropertyMappingStrategy;
import picosoft.biz.arcep.domain.pq.BlocAttribution;
import picosoft.biz.arcep.service.dto.BlocAttributionDTO;

/** Mapper de {@link BlocAttribution} et de son DTO. */
@Mapper(componentModel = "spring", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public abstract class BlocAttributionMapper implements EntityMapper<BlocAttributionDTO, BlocAttribution> {

    @Mapping(source = "demandePq.id", target = "demandePqId")
    public abstract BlocAttributionDTO toDto(BlocAttribution entite);

    @Mapping(target = "demandePq", ignore = true)
    public abstract BlocAttribution toEntity(BlocAttributionDTO dto);

    BlocAttribution fromId(Long id) {
        if (id == null) {
            return null;
        }
        BlocAttribution entite = new BlocAttribution();
        entite.setId(id);
        return entite;
    }
}
