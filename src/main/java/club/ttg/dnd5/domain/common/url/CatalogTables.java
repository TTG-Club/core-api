package club.ttg.dnd5.domain.common.url;

import club.ttg.dnd5.domain.common.model.SectionType;
import jakarta.persistence.Table;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Таблицы разделов каталога, у записей которых адрес ({@code url}) — первичный ключ, и
 * разделы сайта, которым они соответствуют.
 */
public final class CatalogTables {
    /** Таблица → раздел (значение {@link SectionType}, оно же первый сегмент пути API), в постоянном порядке. */
    public static final Map<String, String> SECTIONS;

    static {
        Map<String, String> sections = new LinkedHashMap<>();
        sections.put("spell", SectionType.SPELL.getValue());
        sections.put("bestiary", SectionType.BESTIARY.getValue());
        sections.put("class", SectionType.CLASS.getValue());
        sections.put("species", SectionType.SPECIES.getValue());
        sections.put("feat", SectionType.FEAT.getValue());
        sections.put("background", SectionType.BACKGROUND.getValue());
        sections.put("item", SectionType.ITEM.getValue());
        sections.put("magic_item", SectionType.MAGIC_ITEM.getValue());
        sections.put("glossary", SectionType.GLOSSARY.getValue());
        sections.put("bastion_facility", SectionType.BASTION.getValue());
        SECTIONS = Collections.unmodifiableMap(sections);
    }

    private CatalogTables() {
    }

    /** Раздел таблицы каталога; пусто, если таблица не из каталога. */
    public static Optional<String> section(String table) {
        return Optional.ofNullable(SECTIONS.get(table));
    }

    /** Таблица каталога раздела ({@link SectionType#getValue()}); пусто, если раздел не из каталога. */
    public static Optional<String> table(String section) {
        return SECTIONS.entrySet().stream()
                .filter(entry -> entry.getValue().equals(section))
                .map(Map.Entry::getKey)
                .findFirst();
    }

    /**
     * Таблица сущности: своя или унаследованная от предка ({@code @Table} висит на
     * конкретном классе записи, а не на общем {@code NamedEntity}).
     *
     * @param type класс сущности
     * @return имя таблицы; пусто, если у класса и предков нет {@code @Table}
     */
    public static Optional<String> tableOf(Class<?> type) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            Table table = current.getAnnotation(Table.class);
            if (table != null) {
                return Optional.of(table.name());
            }
        }
        return Optional.empty();
    }
}
