package picosoft.biz.arcep.service.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.NullValuePropertyMappingStrategy;
import picosoft.biz.arcep.domain.installateur.VehiculeAffecte;
import picosoft.biz.arcep.service.dto.VehiculeAffecteDTO;

/** Mapper de {@link VehiculeAffecte} et de son DTO. */
@Mapper(componentModel = "spring", nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public abstract class VehiculeAffecteMapper implements EntityMapper<VehiculeAffecteDTO, VehiculeAffecte> {

    @Mapping(source = "demandeInstallateur.id", target = "demandeInstallateurId")
    public abstract VehiculeAffecteDTO toDto(VehiculeAffecte entite);

    @Mapping(target = "demandeInstallateur", ignore = true)
    public abstract VehiculeAffecte toEntity(VehiculeAffecteDTO dto);

    VehiculeAffecte fromId(Long id) {
        if (id == null) {
            return null;
        }
        VehiculeAffecte entite = new VehiculeAffecte();
        entite.setId(id);
        return entite;
    }
}
