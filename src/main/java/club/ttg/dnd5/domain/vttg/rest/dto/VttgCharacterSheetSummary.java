package club.ttg.dnd5.domain.vttg.rest.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Лист персонажа в списке для выбора в VTTG: только то, что нужно, чтобы узнать персонажа, —
 * без документа листа.
 *
 * @param id        id листа
 * @param name      название листа
 * @param level     уровень персонажа; null — в документе не задан
 * @param species   название вида; null — вид не выбран
 * @param classes   классы с уровнями, основной первым
 * @param avatarUrl адрес портрета; null — портрета нет или он встроен в документ
 * @param version   версия листа — растёт с каждым сохранением; по ней модуль видит, что лист
 *                  изменился после импорта
 * @param updatedAt когда лист сохраняли последний раз
 * @param access    почему лист в списке: свой, с правом редактирования или присланный ссылкой
 */
public record VttgCharacterSheetSummary(UUID id, String name, Integer level, String species,
                                        List<ClassLevel> classes, String avatarUrl, long version,
                                        Instant updatedAt,
                                        Access access) {

    /**
     * Почему лист доступен пользователю. Мастеру игроки присылают листы ссылкой «поделиться» — он
     * сохраняет их у себя на сайте и импортирует в мир сам.
     */
    public enum Access {
        /** Свой лист. */
        @JsonProperty("owner") OWNER,
        /** Чужой лист, на который владелец дал право редактирования. */
        @JsonProperty("editor") EDITOR,
        /** Чужой лист, сохранённый по живой ссылке «поделиться», — только чтение. */
        @JsonProperty("shared") SHARED
    }

    /**
     * Класс персонажа с уровнем.
     *
     * @param name     название класса
     * @param subclass название подкласса; null — не выбран
     * @param level    уровень в классе
     */
    public record ClassLevel(String name, String subclass, int level) {
    }
}
