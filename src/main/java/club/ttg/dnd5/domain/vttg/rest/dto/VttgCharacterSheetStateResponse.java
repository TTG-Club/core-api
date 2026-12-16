package club.ttg.dnd5.domain.vttg.rest.dto;

import java.time.Instant;

/**
 * Итог записи состояния персонажа на лист.
 *
 * @param version   версия листа после записи — модуль запоминает её, чтобы актёр не считался отставшим
 * @param updatedAt когда лист сохранён
 */
public record VttgCharacterSheetStateResponse(long version, Instant updatedAt) {
}
