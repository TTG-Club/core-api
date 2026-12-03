package club.ttg.dnd5.domain.common.dictionary;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * Группа оружия без деления на рукопашное и дальнобойное: «простое» или «воинское».
 * Нужна там, где правило говорит о группе целиком («воинское оружие со свойством
 * Фехтовальное»), а не о конкретной {@link WeaponCategory}.
 */
@Getter
@AllArgsConstructor
public enum WeaponGroup {
    SIMPLE("Простое"),
    MARTIAL("Воинское");

    private final String name;
}
