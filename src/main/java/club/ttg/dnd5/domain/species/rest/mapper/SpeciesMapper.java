package club.ttg.dnd5.domain.species.rest.mapper;

import club.ttg.dnd5.domain.common.version.EntityBaseUrlMapping;
import club.ttg.dnd5.domain.species.model.Species;
import club.ttg.dnd5.domain.species.rest.dto.SpeciesDetailResponse;
import club.ttg.dnd5.domain.species.rest.dto.SpeciesRequest;
import club.ttg.dnd5.domain.species.rest.dto.SpeciesShortResponse;
import club.ttg.dnd5.domain.species.rest.dto.MovementAttributes;
import club.ttg.dnd5.domain.species.rest.dto.SpeciesSizeDto;
import club.ttg.dnd5.dto.base.mapping.BaseMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;
import org.springframework.util.CollectionUtils;

import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Objects;
import java.util.stream.Collectors;

import org.mapstruct.ReportingPolicy;

@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE, componentModel = "spring", uses = {SpeciesFeatureMapper.class, CreaturePropertiesMapper.class, BaseMapping.class, EntityBaseUrlMapping.class})
public interface SpeciesMapper {
    DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    @Mapping(source = "name", target = "name.name")
    @Mapping(source = "english", target = "name.english")
    @Mapping(source = "updatedAt", target = "updatedAt")
    @Mapping(source = "type.name", target = "properties.type")
    @Mapping(source = ".", target = "properties.speed", qualifiedByName = "toSpeed")
    @Mapping(source = "sizes", target = "properties.size", qualifiedByName = "collectSizes")
    // Те же размеры и скорости структурой рядом со строками: строки читает человек,
    // структуру применяет лист персонажа
    @Mapping(source = "sizes", target = "properties.sizes")
    @Mapping(source = ".", target = "properties.movement", qualifiedByName = "toMovement")
    @Mapping(source = "vision", target = "properties.vision")

    @BaseMapping.BaseSourceMapping
    @Mapping(source = "galleryUrl", target = "gallery")
    @Mapping(source = "lineages", target = "hasLineages", qualifiedByName = "hasLineages")
    SpeciesDetailResponse toDetail(Species species);

    @Mapping(source = "name", target = "name.name")
    @Mapping(source = "english", target = "name.english")
    @Mapping(source = "imageUrl", target = "image")

    @BaseMapping.BaseSourceMapping
    @Mapping(source = "updatedAt", target = "updatedAt")
    @Mapping(source = "lineages", target = "hasLineages", qualifiedByName = "hasLineages")
    SpeciesShortResponse toShort(Species species);

    @Mapping(source = "name.name", target = "name")
    @Mapping(source = "name.english", target = "english")
    @Mapping(target = "parent", ignore = true)
    @Mapping(source = "properties.sizes", target = "sizes")
    @Mapping(source = "properties.type", target = "type")
    @Mapping(source = "properties.movementAttributes.base", target = "speed")
    @Mapping(source = "properties.movementAttributes.fly", target = "fly")
    @Mapping(source = "properties.movementAttributes.climb", target = "climb")
    @Mapping(source = "properties.movementAttributes.swim", target = "swim")
    @Mapping(source = "properties.vision", target = "vision")
    @Mapping(source = "features", target = "features")
    @Mapping(source = "name.alternative", target = "alternative", qualifiedByName = "collectToString")
    @Mapping(source = "gallery", target = "galleryUrl")
    @Mapping(target = "sourcePage", source = "source.page")
    Species toEntity(SpeciesRequest request);

    @Mapping(target = "url", ignore = true)
    @Mapping(source = "name.name", target = "name")
    @Mapping(source = "name.english", target = "english")
    @Mapping(target = "parent", ignore = true)
    @Mapping(source = "properties.sizes", target = "sizes")
    @Mapping(source = "properties.type", target = "type")
    @Mapping(source = "properties.movementAttributes.base", target = "speed")
    @Mapping(source = "properties.movementAttributes.fly", target = "fly")
    @Mapping(source = "properties.movementAttributes.climb", target = "climb")
    @Mapping(source = "properties.movementAttributes.swim", target = "swim")
    @Mapping(source = "properties.vision", target = "vision")
    @Mapping(source = "features", target = "features")
    @Mapping(source = "name.alternative", target = "alternative", qualifiedByName = "collectToString")
    @Mapping(source = "gallery", target = "galleryUrl")
    @Mapping(target = "sourcePage", source = "source.page")
    void updateEntity(SpeciesRequest request, @MappingTarget Species species);

    @BaseMapping.BaseRequestNameMapping
    @BaseMapping.BaseSourceRequestMapping
    @Mapping(source = "parent.url", target = "parent")
    @Mapping(source = ".", target = "properties")
    @Mapping(source = "galleryUrl", target = "gallery")
    SpeciesRequest toRequest(Species species);

    @Named("hasLineages")
    default boolean hasLineages(Collection<Species> lineages) {
        return !CollectionUtils.isEmpty(lineages);
    }

    @Named("collectSizes")
    default String toSizeString(Collection<SpeciesSizeDto> sizes) {
        var sizeString = sizes.stream()
                .map(s -> String.format("%s (около %s футов в высоту)", s.getType().getName(), toHeightRange(s)))
                .collect(Collectors.joining(" или "));
        if (sizes.size() > 1) {
            sizeString += ", выбирается при выборе этого вида";
        }
        return sizeString;
    }

    /** «7» при совпадении границ, иначе «4-7». */
    private static String toHeightRange(SpeciesSizeDto size) {
        if (Objects.equals(size.getFrom(), size.getTo())) {
            return String.valueOf(size.getFrom());
        }
        return size.getFrom() + "-" + size.getTo();
    }

    @Named("toSpeed")
    default String toSpeed(Species species) {
        return species.getSpeed() + " футов";
    }

    /**
     * Скорости записи числами: те же значения, что уходят в строку {@link #toSpeed},
     * плюс полёт, лазание и плавание — их строка не несёт вовсе.
     */
    @Named("toMovement")
    default MovementAttributes toMovement(Species species) {
        var movement = new MovementAttributes();

        movement.setBase(species.getSpeed());
        movement.setFly(species.getFly());
        movement.setClimb(species.getClimb());
        movement.setSwim(species.getSwim());

        return movement;
    }
}
