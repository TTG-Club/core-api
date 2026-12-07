package club.ttg.dnd5.domain.spell.model.enums;

import club.ttg.dnd5.dto.base.NumberFormatted;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Map;

@RequiredArgsConstructor
@Getter
public enum CastingUnit implements NumberFormatted<CastingUnit> {
    BONUS("бонусное действие"),
    /**
     * Бонусное действие сразу после попадания — время накладывания кар паладина (PHB 2024).
     *
     * <p>Своей единицей, а не уточнением {@code custom} у {@link #BONUS}: по ней VTTG
     * предлагает наложить заклинание прямо после попадания
     * ({@code castingTimeUnit: "bonus-action-after-hit"}), а текст уточнения выгрузка не
     * разбирает. В отборе «бонусное действие» такие заклинания остаются вместе с
     * обычными (см. {@link #filterUnits(String)}). Подпись — полная фраза книги: с ней строка
     * времени накладывания читается так же, как прежде читалась пара «бонусное
     * действие» + уточнение.</p>
     */
    BONUS_AFTER_HIT("бонусное действие, которое вы совершаете сразу после попадания по существу "
            + "рукопашным оружием или безоружным ударом"),
    REACTION("реакция"),
    ACTION("действие"),
    ROUND("раунд"),
    MINUTE("минута"),
    RITUAL("ритуал"),
    HOUR("час"),
    SPECIAL("особое");

    private final String name;

    private static final Map<CastingUnit, Map<Long, String>> CONJUGATED_UNITS = Map.of(
            MINUTE, Map.of(BETWEEN_TWO_AND_FOUR, "минуты", GREATER_THAN_FOUR, "минут"),
            HOUR, Map.of(BETWEEN_TWO_AND_FOUR, "часа", GREATER_THAN_FOUR, "часов"),
            ROUND, Map.of(BETWEEN_TWO_AND_FOUR, "раунда", GREATER_THAN_FOUR, "раундов")
    );

    /** Единицы, которые отбор по ключу-единице находит вместе с ней самой. */
    private static final Map<String, List<String>> FILTER_UNITS = Map.of(
            BONUS.name(), List.of(BONUS.name(), BONUS_AFTER_HIT.name())
    );

    @Override
    public Map<CastingUnit, Map<Long, String>> getConjugated() {
        return CONJUGATED_UNITS;
    }

    /**
     * Единицы, которые находит отбор заклинаний по времени накладывания {@code unit}:
     * «бонусное действие» — и обычное, и сразу после попадания. Кара паладина остаётся
     * бонусным действием, и с переходом на {@link #BONUS_AFTER_HIT} из этого отбора она
     * пропадать не должна.
     *
     * @param unit имя единицы из значения фильтра ({@code "BONUS"})
     * @return сама единица и её разновидности; для единицы без разновидностей — она одна
     */
    public static List<String> filterUnits(String unit) {
        return FILTER_UNITS.getOrDefault(unit, List.of(unit));
    }
}
