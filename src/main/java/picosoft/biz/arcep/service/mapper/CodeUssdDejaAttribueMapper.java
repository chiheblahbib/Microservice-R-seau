package picosoft.biz.arcep.service.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.NullValuePropertyMappingStrategy;
import picosoft.biz.arcep.domain.ussd.CodeUssdDejaAttribue;
import picosoft.biz.arcep.service.dto.CodeUssdDejaAttribueDTO;

/** Mapper de {@link CodeUssdDejaAttribue} et de son DTO. */
@Mapper(componentModel = "spring", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public abstract class CodeUssdDejaAttribueMapper implements EntityMapper<CodeUssdDejaAttribueDTO, CodeUssdDejaAttribue> {

    @Mapping(source = "demandeUssd.id", target = "demandeUssdId")
    public abstract CodeUssdDejaAttribueDTO toDto(CodeUssdDejaAttribue entite);

    @Mapping(target = "demandeUssd", ignore = true)
    public abstract CodeUssdDejaAttribue toEntity(CodeUssdDejaAttribueDTO dto);

    CodeUssdDejaAttribue fromId(Long id) {
        if (id == null) {
            return null;
        }
        CodeUssdDejaAttribue entite = new CodeUssdDejaAttribue();
        entite.setId(id);
        return entite;
    }
}
