package club.ttg.dnd5.domain.vttg.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VttgCompendiumSectionsTest {
    private final VttgCompendiumSections sections = new VttgCompendiumSections();

    /**
     * Черты — с фильтром по категории: их больше сотни, и без отбора «Боевой стиль» или
     * «Черта происхождения» нужную в списке не найти. Группировка по той же категории
     * остаётся разделителями списка.
     */
    @Test
    void groupsAndFiltersFeatsByExportedCategory() {
        Map<String, Object> feats = sections.changesTree().stream()
                .filter(node -> "feats".equals(node.get("section")))
                .findFirst()
                .orElseThrow();

        @SuppressWarnings("unchecked")
        Map<String, Object> view = (Map<String, Object>) feats.get("view");
        @SuppressWarnings("unchecked")
        Map<String, Object> groupBy = (Map<String, Object>) view.get("groupBy");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> filters = (List<Map<String, Object>>) view.get("filters");

        assertEquals("filtered", view.get("layout"));
        assertEquals(Map.of("path", "category", "format", "string"), groupBy);
        assertEquals("category", filters.getFirst().get("path"));
        assertEquals("Категория", filters.getFirst().get("label"));
    }

    /**
     * Инструменты — лист внутри группы «Снаряжение». Без него папка {@code tools} остаётся вне
     * дерева, и VTTG рисует её generic-фоллбэком: «Tools» с иконкой {@code tabler:cards}.
     */
    @Test
    void exposesToolsLeafInsideEquipmentGroup() {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> equipment = (List<Map<String, Object>>) sections.changesTree().stream()
                .filter(node -> "equipment".equals(node.get("group")))
                .findFirst()
                .orElseThrow()
                .get("children");

        Map<String, Object> tools = equipment.stream()
                .filter(node -> "tools".equals(node.get("section")))
                .findFirst()
                .orElseThrow();

        assertEquals("Инструменты", tools.get("name"));
        assertEquals("tabler:tools", tools.get("icon"));
        assertEquals("tool", tools.get("dataKind"));
    }

    /**
     * Снаряжение приключенца — свой лист рядом с «Безделушками»: слаги совпадают с
     * {@code section}, который {@link VttgItemMapper} пишет прочему снаряжению.
     */
    @Test
    void exposesGearLeafNextToTrinkets() {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> equipment = (List<Map<String, Object>>) sections.changesTree().stream()
                .filter(node -> "equipment".equals(node.get("group")))
                .findFirst()
                .orElseThrow()
                .get("children");

        Map<String, Object> gear = equipment.stream()
                .filter(node -> VttgItemMapper.GEAR_SECTION.equals(node.get("section")))
                .findFirst()
                .orElseThrow();
        Map<String, Object> trinkets = equipment.stream()
                .filter(node -> "trinkets".equals(node.get("section")))
                .findFirst()
                .orElseThrow();

        assertEquals("Снаряжение приключенца", gear.get("name"));
        assertEquals("equipment", gear.get("dataKind"));
        assertEquals("Безделушки", trinkets.get("name"));
    }

    /** «Зелья» — свой лист в группе «Снаряжение»: слаг совпадает с {@code section} зелий в мапперах. */
    @Test
    void exposesPotionsLeafInEquipmentGroup() {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> equipment = (List<Map<String, Object>>) sections.changesTree().stream()
                .filter(node -> "equipment".equals(node.get("group")))
                .findFirst()
                .orElseThrow()
                .get("children");

        Map<String, Object> potions = equipment.stream()
                .filter(node -> "potions".equals(node.get("section")))
                .findFirst()
                .orElseThrow();

        assertEquals("Зелья", potions.get("name"));
        assertEquals("equipment", potions.get("dataKind"));
    }

    /**
     * Форматы значений, которые принимает схема VTTG ({@code valueFormatSchema} в
     * {@code compendiumUpdate.ts}). Незнакомый {@code format} валит разбор всего ответа
     * {@code /changes}, и компендиум перестаёт обновляться.
     */
    private static final Set<String> KNOWN_FORMATS = Set.of(
            "string", "spellLevel", "challengeRating", "creatureType", "spellClass");

    /** Все листы дерева {@code /changes} плюс разделы {@code /manifest} — оба пути доставки вида. */
    private List<Map<String, Object>> allViews() {
        List<Map<String, Object>> views = new ArrayList<>();
        collectLeafViews(sections.changesTree(), views);
        sections.all().forEach(section -> views.add(section.view()));
        return views;
    }

    @SuppressWarnings("unchecked")
    private void collectLeafViews(List<Map<String, Object>> nodes, List<Map<String, Object>> views) {
        for (Map<String, Object> node : nodes) {
            if (node.containsKey("children")) {
                collectLeafViews((List<Map<String, Object>>) node.get("children"), views);
            } else {
                assertNotNull(node.get("view"), () -> "у листа нет view: " + node.get("section"));
                views.add((Map<String, Object>) node.get("view"));
            }
        }
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> filters(Map<String, Object> view) {
        return (List<Map<String, Object>>) view.get("filters");
    }

    /** Ни одного раздела без панели фильтров: у каждого листа вид {@code filtered}. */
    @Test
    void everyLeafHasFilteredView() {
        for (Map<String, Object> view : allViews()) {
            assertEquals("filtered", view.get("layout"));
            assertFalse(filters(view).isEmpty());
        }
    }

    /**
     * Последний фильтр каждого раздела — «Источник»: {@code id=source} (по нему окно подписывает
     * значения сокращением книги), без {@code format}, свёрнут.
     */
    @Test
    void everyLeafEndsWithCollapsedSourceFilter() {
        for (Map<String, Object> view : allViews()) {
            Map<String, Object> last = filters(view).getLast();
            assertEquals("source", last.get("id"));
            assertEquals("enum", last.get("type"));
            assertEquals("sourceKey", last.get("path"));
            assertEquals(true, last.get("collapsed"));
            assertFalse(last.containsKey("format"));
        }
    }

    /** У enum-фильтров (кроме источника) формат из тех, что система умеет подписать — сырых ключей нет. */
    @Test
    void enumFiltersUseKnownFormats() {
        for (Map<String, Object> view : allViews()) {
            for (Map<String, Object> filter : filters(view)) {
                if ("enum".equals(filter.get("type")) && !"source".equals(filter.get("id"))) {
                    assertTrue(KNOWN_FORMATS.contains(filter.get("format")),
                            () -> "неизвестный формат у фильтра " + filter.get("id") + ": " + filter.get("format"));
                }
            }
        }
    }

    /** Глоссарий — отдельный лист дерева: слаг совпадает с {@code section} записей, есть фильтр категорий. */
    @Test
    void exposesGlossaryLeaf() {
        Map<String, Object> glossary = sections.changesTree().stream()
                .filter(node -> "glossary".equals(node.get("section")))
                .findFirst()
                .orElseThrow();

        assertEquals("glossary", glossary.get("dataKind"));

        @SuppressWarnings("unchecked")
        Map<String, Object> view = (Map<String, Object>) glossary.get("view");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> filters = (List<Map<String, Object>>) view.get("filters");

        assertEquals("filtered", view.get("layout"));
        assertEquals(Map.of("path", "category", "format", "string"), view.get("groupBy"));
        assertEquals("category", filters.getFirst().get("path"));
    }
}
