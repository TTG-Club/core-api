package club.ttg.dnd5.domain.beastiary.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * За что существо даёт дополнительный опыт. У существ, заведённых до появления
 * выбора, тип не задан — это опыт в логове.
 */
@Getter
@AllArgsConstructor
public enum ExtraExperienceType {
    LAIR("в логове"),
    MYTHIC("как мифическое столкновение");

    /** Подпись после числа в строке показателя опасности. */
    private final String label;

    /**
     * Опыт в логове: мифический опыт за него не считается.
     *
     * @param experience дополнительный опыт существа.
     * @param type тип дополнительного опыта.
     * @return опыт в логове или {@code null}, если дополнительный опыт не за логово.
     */
    public static Long lairExperience(Long experience, ExtraExperienceType type) {
        return type == MYTHIC ? null : experience;
    }

    /**
     * Опыт за мифическое столкновение.
     *
     * @param experience дополнительный опыт существа.
     * @param type тип дополнительного опыта.
     * @return мифический опыт или {@code null}, если дополнительный опыт за логово.
     */
    public static Long mythicExperience(Long experience, ExtraExperienceType type) {
        return type == MYTHIC ? experience : null;
    }
}
