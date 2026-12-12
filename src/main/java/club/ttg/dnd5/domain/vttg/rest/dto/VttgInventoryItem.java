package club.ttg.dnd5.domain.vttg.rest.dto;

/**
 * Предмет листа персонажа в форме VTTG — часть ответа {@code GET /api/v2/vttg/character-sheets/{id}}.
 *
 * <p>Обёртка нужна потому, что у сайта два справочника предметов со своими ссылками, а
 * {@code id} записи VTTG не всегда совпадает со ссылкой сайта (к нему дописывается
 * источник). Лист персонажа знает предмет именно ссылкой и разделом — по ним потребитель и
 * сопоставляет запись.</p>
 *
 * @param origin раздел сайта: {@code item} или {@code magic-item}
 * @param url    ссылка предмета на сайте, как её прислал запрос
 * @param item   запись предмета в той же форме, что у компендиума VTTG
 */
public record VttgInventoryItem(String origin, String url, Object item) {
    /** Раздел обычных предметов. */
    public static final String ITEM_ORIGIN = "item";
    /** Раздел магических предметов. */
    public static final String MAGIC_ITEM_ORIGIN = "magic-item";
}
