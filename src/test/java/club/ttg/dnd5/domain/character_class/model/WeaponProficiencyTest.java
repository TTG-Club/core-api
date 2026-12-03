package club.ttg.dnd5.domain.character_class.model;

import club.ttg.dnd5.domain.common.dictionary.WeaponCategory;
import club.ttg.dnd5.domain.common.dictionary.WeaponGroup;
import club.ttg.dnd5.domain.item.model.weapon.Property;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeaponProficiencyTest {

    /** Категорий нет (null) — раньше здесь был NPE. */
    @Test
    void toStringWithoutCategories() {
        assertEquals("", new WeaponProficiency(null, null).toString());
        assertEquals("кинжалы", new WeaponProficiency(null, "кинжалы").toString());
    }

    /** Фильтры одной группы склеиваются через «или», после категорий и перед припиской. */
    @Test
    void toStringWithPropertyFilters() {
        WeaponProficiency rogue = new WeaponProficiency(
                new LinkedHashSet<>(List.of(WeaponCategory.SIMPLE_MELEE)),
                List.of(new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.FINESSE),
                        new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.LIGHT)),
                "сети");

        assertEquals("Простое рукопашное, воинское оружие со свойством Фехтовальное или Лёгкое, сети",
                rogue.toString());
    }

    @Test
    void propertyFiltersTextGroupsByWeaponGroup() {
        WeaponProficiency proficiency = new WeaponProficiency(null,
                List.of(new WeaponPropertyFilter(WeaponGroup.SIMPLE, Property.THROWN),
                        new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.LIGHT),
                        new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.LIGHT)),
                null);

        assertEquals("простое оружие со свойством Метательное, воинское оружие со свойством Лёгкое",
                proficiency.propertyFiltersText());
    }

    @Test
    void hasNoStructuredDataCountsPropertyFilters() {
        assertTrue(new WeaponProficiency(null, "текст").hasNoStructuredData());
        assertFalse(new WeaponProficiency(null,
                List.of(new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.FINESSE)), null)
                .hasNoStructuredData());
    }
}
