package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.spell.model.AreaOfEffect;
import club.ttg.dnd5.domain.spell.model.enums.AreaOfEffectType;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgSpellAreaOfEffect;

/**
 * Перевод области воздействия в словарь VTTG.
 *
 * <p>Общий для заклинания и записи существа: модель области у них одна, и правила размеров
 * не должны расходиться по копиям.</p>
 */
final class VttgAreaOfEffects {
    private static final String UNIT = "ft";

    private VttgAreaOfEffects() {
    }

    /**
     * Область воздействия в единицах компендиума.
     *
     * <p>Размер фигуры на столе берётся из первого значения у любой фигуры, включая
     * цилиндр: первое значение — всегда «радиус или длина», так поле подписано в форме
     * справочника, и так заполнены данные. Второе значение у линии уходит шириной, у
     * цилиндра — высотой.</p>
     *
     * @param area область с заданной формой.
     * @return область в формате компендиума.
     */
    static VttgSpellAreaOfEffect toVttg(AreaOfEffect area) {
        AreaOfEffectType type = area.getType();
        return VttgSpellAreaOfEffect.builder()
                .shape(shape(type))
                .size(area.getValue1())
                .width(type == AreaOfEffectType.LINE ? area.getValue2() : null)
                .height(height(area))
                .unit(UNIT)
                .figure(figure(type))
                .build();
    }

    private static String shape(AreaOfEffectType type) {
        return switch (type) {
            case CONE -> "cone";
            case CUBE -> "rect";
            case LINE -> "ray";
            case CYLINDER, EMANATION, SPHERE -> "circle";
        };
    }

    /**
     * Высота области. Ноль — значение («только по земле»), а не пропуск, поэтому уезжает;
     * отрицательной высоты не бывает, и лучше её не отдать вовсе, чем отдать неверной.
     */
    private static Integer height(AreaOfEffect area) {
        Integer height = switch (area.getType()) {
            case CYLINDER -> area.getValue2();
            case CUBE, LINE -> area.getHeight();
            case CONE, EMANATION, SPHERE -> null;
        };
        return height == null || height < 0 ? null : height;
    }

    /**
     * Фигура, которая ушла кругом. Отдельным полем, а не новым значением {@code shape}:
     * старый VTTG других форм шаблона не знает и область не нарисовал бы.
     */
    private static String figure(AreaOfEffectType type) {
        return switch (type) {
            case CYLINDER -> "cylinder";
            case EMANATION -> "emanation";
            case SPHERE -> "sphere";
            case CONE, CUBE, LINE -> null;
        };
    }
}
