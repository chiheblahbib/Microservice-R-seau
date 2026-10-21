package picosoft.biz.arcep.service.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.NullValuePropertyMappingStrategy;
import picosoft.biz.arcep.domain.shared.RegistreNumerotation;
import picosoft.biz.arcep.service.dto.RegistreNumerotationDTO;

/** Mapper de {@link RegistreNumerotation} et de son DTO. */
@Mapper(componentModel = "spring", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public abstract class RegistreNumerotationMapper implements EntityMapper<RegistreNumerotationDTO, RegistreNumerotation> {
}
