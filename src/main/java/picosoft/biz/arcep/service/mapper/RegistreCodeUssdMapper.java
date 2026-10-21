package picosoft.biz.arcep.service.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.NullValuePropertyMappingStrategy;
import picosoft.biz.arcep.domain.ussd.RegistreCodeUssd;
import picosoft.biz.arcep.service.dto.RegistreCodeUssdDTO;

/** Mapper de {@link RegistreCodeUssd} et de son DTO. */
@Mapper(componentModel = "spring", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public abstract class RegistreCodeUssdMapper implements EntityMapper<RegistreCodeUssdDTO, RegistreCodeUssd> {
}
