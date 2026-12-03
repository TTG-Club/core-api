package club.ttg.dnd5.domain.character_class.model;

import club.ttg.dnd5.domain.common.dictionary.WeaponGroup;
import club.ttg.dnd5.domain.item.model.weapon.Property;

/**
 * Владение оружием «по свойству»: всё оружие группы {@code group}, у которого есть
 * свойство {@code property} (например, воинское оружие со свойством Фехтовальное).
 */
public record WeaponPropertyFilter(WeaponGroup group, Property property) {
}
