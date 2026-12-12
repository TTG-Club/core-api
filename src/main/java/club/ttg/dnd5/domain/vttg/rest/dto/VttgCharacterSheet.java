package club.ttg.dnd5.domain.vttg.rest.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Лист персонажа для импорта в VTTG: документ листа и каталожный контент, на который он
 * ссылается, в форме компендиума VTTG.
 *
 * <p>Без действующей подписки у контента вне SRD механика и активные эффекты вырезаны — и в
 * {@code spells}/{@code items}, и в самом документе (эффекты и бонусы каталожных предметов
 * инвентаря); {@code automation} тогда {@code false}.</p>
 *
 * @param id         id листа
 * @param name       название листа
 * @param version    версия листа
 * @param updatedAt  когда лист сохраняли последний раз
 * @param automation отдана ли механика контента вне SRD (есть подписка)
 * @param sheet      документ листа — та же форма, что у экспорта листа в JSON
 * @param spells     каталожные заклинания листа в форме VTTG
 * @param items      каталожные предметы инвентаря в форме VTTG со ссылками листа
 */
public record VttgCharacterSheet(UUID id, String name, long version, Instant updatedAt,
                                 @JsonProperty("automation") boolean automation, JsonNode sheet,
                                 List<Object> spells, List<VttgInventoryItem> items) {
}
