package club.ttg.dnd5.domain.character_class.rest.mapper;

import club.ttg.dnd5.domain.character_class.model.ArmorProficiency;
import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.character_class.model.SkillProficiency;
import club.ttg.dnd5.domain.character_class.model.WeaponProficiency;
import club.ttg.dnd5.domain.character_class.rest.dto.MulticlassResponse;
import club.ttg.dnd5.domain.common.dictionary.Ability;
import club.ttg.dnd5.domain.common.dictionary.WeaponCategory;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR, componentModel = "spring")
public interface MulticlassMapper
{
    @Mapping(target = "features", ignore = true)
    @Mapping(target = "proficiency.armor", source = "armorProficiency", qualifiedByName = "armorProficiencyToString")
    @Mapping(target = "proficiency.weapon", source = "weaponProficiency", qualifiedByName = "weaponProficiencyToString")
    @Mapping(target = "proficiency.tool", source = "toolProficiency")
    @Mapping(target = "proficiency.skill", source = "skillProficiency", qualifiedByName = "skillProficiencyToString")
    @Mapping(target = "savingThrows", source = "savingThrows", qualifiedByName = "toSavingThrowsString")
    @Mapping(target = "primaryCharacteristics", source = ".", qualifiedByName = "toPrimaryCharacteristics")
    @Mapping(target = "characterLevel", ignore = true)
    @Mapping(target = "spellcastingLevel", ignore = true)
    @Mapping(target = "multiclass", ignore = true)
    @Mapping(target = "requirements", ignore = true)
    MulticlassResponse toMulticlassResponse(CharacterClass characterClass);

    @Named("toPrimaryCharacteristics")
    default String toPrimaryCharacteristics(CharacterClass characterClass)
    {
        Set<Ability> abilities = characterClass.getPrimaryCharacteristics();
        if (abilities == null || abilities.isEmpty())
        {
            return "";
        }

        var list = abilities.stream().toList();
        String delimiter = " " + characterClass.resolvePrimaryDelimiter().getName() + " ";

        if (list.size() == 1)
        {
            return list.getFirst().getName();
        }
        if (list.size() == 2)
        {
            return list.getFirst().getName() + delimiter + list.get(1).getName();
        }

        String prefix = list.stream()
                .limit(list.size() - 1)
                .map(Ability::getName)
                .collect(Collectors.joining(", "));

        return prefix + delimiter + list.getLast().getName();
    }

    @Named("toSavingThrowsString")
    default String toSavingThrowsString(Collection<Ability> savingThrows)
    {
        if (savingThrows == null || savingThrows.isEmpty())
        {
            return "";
        }

        return savingThrows.stream()
                .map(Ability::getName)
                .collect(Collectors.joining(", "));
    }

    @Named("armorProficiencyToString")
    default String armorProficiencyToString(ArmorProficiency proficiency)
    {
        return proficiency == null ? "" : proficiency.toString();
    }

    @Named("weaponProficiencyToString")
    default String weaponProficiencyToString(WeaponProficiency proficiency)
    {
        if (proficiency == null)
        {
            return "";
        }

        return Stream.of(formatWeaponCategories(proficiency.getCategory()),
                        proficiency.propertyFiltersText(),
                        proficiency.getCustom())
                .filter(StringUtils::hasText)
                .collect(Collectors.joining(", "));
    }

    private String formatWeaponCategories(Set<WeaponCategory> categories)
    {
        Set<WeaponCategory> safeCategories = categories == null ? Collections.emptySet() : categories;
        boolean hasSimpleWeapons = safeCategories.contains(WeaponCategory.SIMPLE_MELEE)
                && safeCategories.contains(WeaponCategory.SIMPLE_RANGED);
        boolean hasMaterialWeapons = safeCategories.contains(WeaponCategory.MATERIAL_MELEE)
                && safeCategories.contains(WeaponCategory.MATERIAL_RANGED);

        List<String> names = new ArrayList<>();
        if (hasSimpleWeapons)
        {
            names.add("Простое оружие");
        }
        if (hasMaterialWeapons)
        {
            names.add("Воинское оружие");
        }

        safeCategories.stream()
                .filter(category -> !hasSimpleWeapons
                        || category != WeaponCategory.SIMPLE_MELEE && category != WeaponCategory.SIMPLE_RANGED)
                .filter(category -> !hasMaterialWeapons
                        || category != WeaponCategory.MATERIAL_MELEE && category != WeaponCategory.MATERIAL_RANGED)
                .map(WeaponCategory::getName)
                .forEach(names::add);

        return String.join(", ", names);
    }

    @Named("skillProficiencyToString")
    default String skillProficiencyToString(SkillProficiency proficiency)
    {
        return proficiency == null ? "" : proficiency.toString();
    }
}
