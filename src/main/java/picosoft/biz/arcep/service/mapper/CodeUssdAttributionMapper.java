package picosoft.biz.arcep.service.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.NullValuePropertyMappingStrategy;
import picosoft.biz.arcep.domain.ussd.CodeUssdAttribution;
import picosoft.biz.arcep.service.dto.CodeUssdAttributionDTO;

/** Mapper de {@link CodeUssdAttribution} et de son DTO. */
@Mapper(componentModel = "spring", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public abstract class CodeUssdAttributionMapper implements EntityMapper<CodeUssdAttributionDTO, CodeUssdAttribution> {

    @Mapping(source = "demandeUssd.id", target = "demandeUssdId")
    public abstract CodeUssdAttributionDTO toDto(CodeUssdAttribution entite);

    @Mapping(target = "demandeUssd", ignore = true)
    public abstract CodeUssdAttribution toEntity(CodeUssdAttributionDTO dto);

    CodeUssdAttribution fromId(Long id) {
        if (id == null) {
            return null;
        }
        CodeUssdAttribution entite = new CodeUssdAttribution();
        entite.setId(id);
        return entite;
    }
}
