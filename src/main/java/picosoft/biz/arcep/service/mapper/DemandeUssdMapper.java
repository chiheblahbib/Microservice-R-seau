package picosoft.biz.arcep.service.mapper;

import org.mapstruct.AfterMapping;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.springframework.beans.factory.annotation.Autowired;
import picosoft.biz.arcep.domain.ussd.DemandeUssd;
import picosoft.biz.arcep.service.dto.DemandeUssdDTO;

/** Mapper de {@link DemandeUssd} et de son DTO {@link DemandeUssdDTO}. */
@Mapper(componentModel = "spring",
        uses = {ClientMapper.class, ApplicantMapper.class, CodeUssdMapper.class,
                CodeUssdDejaAttribueMapper.class, CodeUssdAttributionMapper.class,
                AttestationMapper.class, RapportTechniqueMapper.class},
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public abstract class DemandeUssdMapper implements EntityMapper<DemandeUssdDTO, DemandeUssd> {

    public abstract DemandeUssdDTO toDto(DemandeUssd demandeUssd);

    public abstract DemandeUssd toEntity(DemandeUssdDTO dto);

    @Autowired
    protected ClientMapper clientMapper;

    /**
     * Le titulaire est retire du partialUpdate genere.
     *
     * MapStruct le remplacerait par une instance neuve, ce qui viole la
     * contrainte unique portee par la cle etrangere de l'enfant. On le fusionne
     * ici, en place.
     */
    @Mapping(target = "client", ignore = true)
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    public abstract void partialUpdate(@MappingTarget DemandeUssd entity, DemandeUssdDTO dto);

    @AfterMapping
    protected void fusionnerTitulaire(@MappingTarget DemandeUssd entity, DemandeUssdDTO dto) {
        if (dto.getClient() == null) {
            return;
        }
        if (entity.getClient() == null) {
            entity.setClient(clientMapper.toEntity(dto.getClient()));
        } else {
            clientMapper.partialUpdate(entity.getClient(), dto.getClient());
        }
    }

    DemandeUssd fromId(Long id) {
        if (id == null) {
            return null;
        }
        DemandeUssd demande = new DemandeUssd();
        demande.setId(id);
        return demande;
    }
}
