package club.ttg.dnd5.domain.spell.model;

import club.ttg.dnd5.domain.spell.model.enums.AreaOfEffectType;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.Setter;

/**
 * Область воздействия заклинания или записи существа, размеры — в футах.
 *
 * <p>Лежит внутри JSONB, поэтому у записей, сохранённых до появления поля, его просто нет.</p>
 */
@Getter
@Setter
public class AreaOfEffect {
    private AreaOfEffectType type;
    /** Радиус, длина или сторона — см. подписи в {@link AreaOfEffectType}. */
    private int value1;
    /** Высота цилиндра или ширина линии; у остальных форм не используется. */
    private Integer value2;
    /**
     * Высота линии или куба: второе значение у линии занято шириной, а у куба высота
     * обычно равна стороне и отдельно не нужна.
     *
     * <p>У линии это высота стены, {@code null} — высота неизвестна. У куба — высота,
     * отличная от стороны: {@code 0} — только по земле («квадрат на земле»), {@code null} —
     * обычный куб. У цилиндра высота по-прежнему в {@link #value2}, остальным формам
     * поле не нужно.</p>
     */
    @PositiveOrZero
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer height;
}
