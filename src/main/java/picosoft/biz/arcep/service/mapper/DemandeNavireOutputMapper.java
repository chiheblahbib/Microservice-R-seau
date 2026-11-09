package picosoft.biz.arcep.service.mapper;

import org.mapstruct.AfterMapping;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.springframework.beans.factory.annotation.Autowired;
import picosoft.biz.arcep.domain.navire.DemandeNavire;
import picosoft.biz.arcep.service.dto.DemandeNavireOutputDTO;

/** Mapper de {@link DemandeNavire} et de son DTO {@link DemandeNavireOutputDTO}. */
@Mapper(componentModel = "spring",
        uses = {ClientMapper.class, ApplicantMapper.class, EquipementBordNavireMapper.class,
                AttestationMapper.class, RapportTechniqueMapper.class},
        nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
public abstract class DemandeNavireOutputMapper implements EntityMapper<DemandeNavireOutputDTO, DemandeNavire> {

    /**
     * agentDecision, codeNatureFraisDossier et lignesFacturation n'existent pas
     * sur l'entite : le service les pose avant chaque decision, comme
     * DemandeImplantationOutputMapper.
     */
    @Mapping(target = "agentDecision", ignore = true)
    @Mapping(target = "codeNatureFraisDossier", ignore = true)
    @Mapping(target = "signatureDirecteurDrrrs", ignore = true)
    @Mapping(target = "demandeurEnLigne", ignore = true)
    @Mapping(target = "lignesFacturation", ignore = true)
    public abstract DemandeNavireOutputDTO toDto(DemandeNavire demandeNavire);

    public abstract DemandeNavire toEntity(DemandeNavireOutputDTO dto);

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
    public abstract void partialUpdate(@MappingTarget DemandeNavire entity, DemandeNavireOutputDTO dto);

    @AfterMapping
    protected void fusionnerTitulaire(@MappingTarget DemandeNavire entity, DemandeNavireOutputDTO dto) {
        if (dto.getClient() == null) {
            return;
        }
        if (entity.getClient() == null) {
            entity.setClient(clientMapper.toEntity(dto.getClient()));
        } else {
            clientMapper.partialUpdate(entity.getClient(), dto.getClient());
        }
    }

    DemandeNavire fromId(Long id) {
        if (id == null) {
            return null;
        }
        DemandeNavire demande = new DemandeNavire();
        demande.setId(id);
        return demande;
    }
}
