package club.ttg.dnd5.domain.item.rest.mapper;

import club.ttg.dnd5.domain.common.version.EntityBaseUrlMapping;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.item.model.*;
import club.ttg.dnd5.domain.item.rest.dto.ItemDetailResponse;
import club.ttg.dnd5.domain.item.rest.dto.ItemRequest;
import club.ttg.dnd5.domain.item.rest.dto.ItemShortResponse;
import club.ttg.dnd5.dto.base.mapping.BaseMapping;
import org.mapstruct.AfterMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;

import java.util.Comparator;
import java.util.Set;
import java.util.stream.Collectors;

import org.mapstruct.ReportingPolicy;

@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE, componentModel = "spring", uses = {BaseMapping.class, EntityBaseUrlMapping.class})
public interface ItemMapper {
    @BaseMapping.BaseShortResponseNameMapping
    @BaseMapping.BaseSourceMapping
    @Mapping(source = ".", target = "cost", qualifiedByName = "getCost")
    @Mapping(source = "weight", target = "weight", qualifiedByName = "getWeight")
    @BaseItem
    ItemDetailResponse toDetailResponse(final Item item);

    @BaseMapping.BaseShortResponseNameMapping
    @BaseMapping.BaseSourceMapping
    @Mapping(source = ".", target = "cost", qualifiedByName = "getCost")
    ItemShortResponse toShortResponse(Item item);

    @BaseMapping.BaseRequestNameMapping
    @BaseMapping.BaseSourceRequestMapping
    ItemRequest toRequest(Item item);

    @BaseMapping.BaseEntityNameMapping
    @Mapping(source = "request.url", target = "url")
    @Mapping(source = "request.description", target = "description")
    @Mapping(source = "request.original", target = "original")
    @Mapping(source = "request.imageFrame", target = "imageFrame")
    @Mapping(source = "request.source.page", target = "sourcePage")
    @Mapping(source = "request.srdVersion", target = "srdVersion")
    @Mapping(source = "request.category", target = "category", defaultValue = "ITEM")
    @Mapping(source = "request.activeEffects", target = "activeEffects")
    @Mapping(target = "source", source = "source")
    Item toEntity(ItemRequest request, Source source);

    @BaseMapping.BaseEntityNameMapping
    @Mapping(target = "url", ignore = true)
    @Mapping(source = "request.description", target = "description")
    @Mapping(source = "request.original", target = "original")
    @Mapping(source = "request.imageFrame", target = "imageFrame")
    @Mapping(source = "request.source.page", target = "sourcePage")
    @Mapping(source = "request.srdVersion", target = "srdVersion")
    @Mapping(source = "request.category", target = "category", defaultValue = "ITEM")
    @Mapping(source = "request.activeEffects", target = "activeEffects")
    @Mapping(target = "container", ignore = true)
    @Mapping(target = "contents", ignore = true)
    @Mapping(target = "uses", ignore = true)
    @Mapping(target = "source", source = "source")
    void updateEntity(ItemRequest request, Source source, @MappingTarget Item item);

    /**
     * Хранилище меняется, только если запрос прислал поле: мастерская, которая о нём ещё не
     * знает, не стирает разметку, проставленную миграцией.
     */
    @AfterMapping
    default void applyContainer(ItemRequest request, @MappingTarget Item item) {
        if (request.isContainerSet()) {
            item.setContainer(request.getContainer());
        }
    }

    /**
     * Содержимое набора и число использований — по тому же правилу, что хранилище:
     * поле, которого нет в запросе, остаётся как было. Пустой список хранится как
     * {@code null}, чтобы «не набор» было записано одним способом; ноль и меньше
     * использований — то же, что их нет.
     */
    @AfterMapping
    default void applyKitFields(ItemRequest request, @MappingTarget Item item) {
        if (request.isContentsSet()) {
            var contents = request.getContents();
            item.setContents(contents == null || contents.isEmpty() ? null : contents);
        }
        if (request.isUsesSet()) {
            Integer uses = request.getUses();
            item.setUses(uses == null || uses < 1 ? null : uses);
        }
    }

    @Named("typeToSting")
    default String typeToSting(Set<ItemType> types) {
        return types.stream()
                .sorted(Comparator.comparing(ItemType::ordinal))
                .map(ItemType::getName)
                .collect(Collectors.joining(", "));
    }

    @Named("getCost")
    default String getCost(Item item) {
        if (item.getCost() == null) {
            return "варьируется";
        }
        return item.getCost() + " " + item.getCoin().getShortName();
    }

    /**
     * Вес для показа: фунты с подписью «фнт.» (единица в D&D 5e всегда одна), дробная
     * часть через запятую без лишних нулей — 0.25 → «0,25 фнт.». Пусто — «—».
     */
    @Named("getWeight")
    default String getWeight(Double weight) {
        if (weight == null) {
            return "—";
        }
        String number = java.math.BigDecimal.valueOf(weight)
                .stripTrailingZeros()
                .toPlainString()
                .replace('.', ',');
        return number + " фнт.";
    }

    @Mapping(source = "types", target = "types", qualifiedByName = "typeToSting")
    @interface BaseItem {}
}
