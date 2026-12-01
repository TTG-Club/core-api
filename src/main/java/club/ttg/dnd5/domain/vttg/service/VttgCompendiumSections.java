package club.ttg.dnd5.domain.vttg.service;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Описания секций компендиума VTTG (формат «папка на секцию», см. CONTENT_AUTHORING.md, раздел 4.1).
 *
 * <p>Единый источник истины для двух потребителей:
 * <ul>
 *   <li>{@link VttgModuleService} — пишет {@code compendium/&lt;секция&gt;/section.json} в ZIP-модуль;</li>
 *   <li>эндпоинт {@code /api/v2/vttg/manifest} (контракт {@code VTT_TTG_MANIFEST_PATH}) — отдаёт
 *       {@code CompendiumManifest { tree: [...] }} с узлами по {@code dataKind} и их {@code view},
 *       чтобы скачиваемые паки брали отображение/фильтры с сайта.</li>
 * </ul>
 *
 * <p>Иконки — только из коллекций {@code tabler}/{@code ttg} в формате {@code tabler:&lt;name&gt;}.</p>
 */
@Component
public class VttgCompendiumSections {

    /**
     * Метаданные секции (узел {@code CompendiumTreeNode} без {@code children}/{@code dataFile}).
     *
     * @param id       имя папки секции (= {@code dataFile} при сборке дерева)
     * @param name     человекочитаемое имя
     * @param icon     иконка (tabler/ttg)
     * @param dataKind канонический тип записей секции (spell/creature/equipment/…)
     * @param view     декларативная конфигурация отображения
     */
    public record Section(String id, String name, String icon, String dataKind, Map<String, Object> view) {
    }

    public Section spells() {
        return new Section("spells", "Заклинания", "tabler:sparkles", "spell", spellView());
    }

    public Section creatures() {
        return new Section("creatures", "Существа", "tabler:paw", "creature", creatureView());
    }

    public Section magicItems() {
        return new Section("magic-items", "Магические предметы", "tabler:wand", "equipment", magicItemView());
    }

    /** Все известные секции — для эндпоинта {@code /manifest}. */
    public List<Section> all() {
        return List.of(spells(), creatures(), magicItems());
    }

    /**
     * Дерево разделов («манифест» отображения) для ответа {@code /changes}.
     *
     * <p>Рекурсивные узлы: ЛИСТ ({@code section}/{@code dataKind}/{@code view}) несёт данные,
     * ГРУППА ({@code group}/{@code children}) — только отображение. Слаги {@code section}
     * совпадают с {@code data.section} записей; пустые листы VTTG отбрасывает.</p>
     */
    public List<Map<String, Object>> changesTree() {
        return List.of(
                leaf("spells", "Заклинания", "tabler:sparkles", "spell", spellView()),
                leaf("creatures", "Существа", "tabler:paw", "creature", creatureView()),
                leaf("classes", "Классы", "tabler:users-group", "class", sourceOnlyView()),
                leaf("species", "Виды", "tabler:users", "species", sourceOnlyView()),
                leaf("backgrounds", "Предыстории", "tabler:book", "background", sourceOnlyView()),
                leaf("feats", "Черты", "tabler:star", "feat", featView()),
                leaf("glossary", "Глоссарий", "tabler:book-2", "glossary", glossaryView()),
                group(List.of(
                        leaf("weapons", "Оружие", "tabler:sword", "weapon", armamentView()),
                        leaf("armor", "Доспехи", "tabler:shield", "equipment", armamentView()),
                        leaf("tools", "Инструменты", "tabler:tools", "tool", sourceOnlyView()),
                        leaf("gear", "Снаряжение приключенца", "tabler:backpack", "equipment", sourceOnlyView()),
                        leaf("trinkets", "Безделушки", "tabler:crystal-ball", "equipment", sourceOnlyView()),
                        leaf("rings", "Кольца", "tabler:circle", "equipment", rarityView()),
                        leaf("wands", "Жезлы", "tabler:wand", "equipment", rarityView()),
                        leaf("wondrous", "Чудесные предметы", "tabler:diamond", "equipment", rarityView()),
                        leaf(VttgItemMapper.POTIONS_SECTION, "Зелья", "tabler:flask", "equipment", rarityView())
                ))
        );
    }

    private Map<String, Object> leaf(String section, String name, String icon, String dataKind, Map<String, Object> view) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("section", section);
        node.put("name", name);
        node.put("icon", icon);
        node.put("dataKind", dataKind);
        if (view != null) {
            node.put("view", view);
        }
        return node;
    }

    private Map<String, Object> group(List<Map<String, Object>> children) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("group", "equipment");
        node.put("name", "Снаряжение");
        node.put("icon", "tabler:briefcase");
        node.put("children", children);
        return node;
    }

    /**
     * Панель с одним фильтром по источнику — для разделов, где других полей, которые VTTG
     * умеет подписать по-русски, нет (классы, виды, предыстории, инструменты, снаряжение,
     * безделушки).
     */
    private Map<String, Object> sourceOnlyView() {
        Map<String, Object> view = filtered();
        view.put("filters", List.of(sourceFilter()));
        return view;
    }

    /** Оружие и доспехи: редкость списком и переключатель «Магический» — обычные и «+1» лежат вместе. */
    private Map<String, Object> armamentView() {
        Map<String, Object> view = filtered();
        view.put("filters", List.of(
                enumFilter("rarity", "Редкость", "rarity", "itemRarity", "list"),
                togglesFilter(List.of(
                        toggle("Магический", "path", "isMagical", "tabler:sparkles", "primary")
                )),
                sourceFilter()
        ));
        return view;
    }

    /** Кольца, жезлы, чудесные предметы, зелья — редкость бейджами. */
    private Map<String, Object> rarityView() {
        Map<String, Object> view = filtered();
        view.put("filters", List.of(
                enumFilter("rarity", "Редкость", "rarity", "itemRarity", "badges"),
                sourceFilter()
        ));
        return view;
    }

    private Map<String, Object> spellView() {
        Map<String, Object> view = filtered();
        view.put("groupBy", groupBy("level", "spellLevel"));
        view.put("filters", List.of(
                enumFilter("level", "Круг", "level", "spellLevel", "badges"),
                togglesFilter(List.of(
                        toggle("Лечение", "predicate", "spellHealing", "tabler:heart-filled", "success"),
                        toggle("Концентрация", "path", "concentration", "tabler:eye", "warning"),
                        toggle("Ритуал", "path", "ritual", "tabler:book", "info")
                )),
                enumFilter("class", "Класс", "classKeys", "spellClass", "list"),
                collapsed(enumFilter("school", "Школа магии", "school", "spellSchool", "list")),
                sourceFilter()
        ));
        return view;
    }

    private Map<String, Object> creatureView() {
        Map<String, Object> view = filtered();
        view.put("groupBy", groupBy("system.challengeRating", "challengeRating"));
        view.put("filters", List.of(
                enumFilter("cr", "ПО", "system.challengeRating", "challengeRating", "badges"),
                enumFilter("type", "Тип", "system.type", "creatureType", "list"),
                collapsed(enumFilter("size", "Размер", "system.size", "creatureSize", "list")),
                sourceFilter()
        ));
        return view;
    }

    /**
     * Все магические предметы одним разделом (модуль и {@code /manifest}). Фильтра по
     * {@code equipmentCategory} нет: системного формата для категорий пока нет, и панель
     * показала бы сырые ключи.
     */
    private Map<String, Object> magicItemView() {
        return rarityView();
    }

    /**
     * Черты — с панелью фильтров по категории («Боевой стиль», «Черта происхождения»,
     * «Эпическая черта»): их больше сотни, и без отбора по категории нужную не найти.
     * Группировка по той же категории остаётся — она задаёт разделители списка.
     */
    private Map<String, Object> featView() {
        Map<String, Object> view = filtered();
        view.put("groupBy", groupBy("category", "string"));
        view.put("filters", List.of(
                enumFilter("category", "Категория", "category", "string", "list"),
                sourceFilter()
        ));
        return view;
    }

    /**
     * Глоссарий — длинный плоский справочник, поэтому список с фильтром и группировкой
     * по категории тега («Действие», «Состояние», …), которую отдаёт {@link VttgGlossaryMapper}.
     */
    private Map<String, Object> glossaryView() {
        Map<String, Object> view = filtered();
        view.put("groupBy", groupBy("category", "string"));
        view.put("filters", List.of(
                enumFilter("category", "Категория", "category", "string", "list"),
                sourceFilter()
        ));
        return view;
    }

    private Map<String, Object> filtered() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("layout", "filtered");
        return view;
    }

    private Map<String, Object> groupBy(String path, String format) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("path", path);
        result.put("format", format);
        return result;
    }

    private Map<String, Object> enumFilter(String id, String label, String path, String format, String style) {
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("id", id);
        filter.put("label", label);
        filter.put("type", "enum");
        filter.put("path", path);
        filter.put("format", format);
        filter.put("style", style);
        return filter;
    }

    /**
     * Фильтр по источнику — последний в каждом разделе. {@code id} ровно {@code source}: по нему
     * VTTG подписывает значения сокращением книги из словаря источников, поэтому {@code format}
     * не кладём. Свёрнут, чтобы не заслонять фильтры по правилам.
     */
    private Map<String, Object> sourceFilter() {
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("id", "source");
        filter.put("label", "Источник");
        filter.put("type", "enum");
        filter.put("path", "sourceKey");
        filter.put("style", "list");
        filter.put("collapsed", true);
        return filter;
    }

    /** Блок фильтра свёрнут, пока его не раскрыли (VTTG 0.9.967+; старое приложение поле не заметит). */
    private Map<String, Object> collapsed(Map<String, Object> filter) {
        filter.put("collapsed", true);
        return filter;
    }

    private Map<String, Object> togglesFilter(List<Map<String, Object>> toggles) {
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("id", "props");
        filter.put("label", "Свойства");
        filter.put("type", "toggles");
        filter.put("toggles", toggles);
        return filter;
    }

    /** Один переключатель фильтра {@code toggles}: источник — либо {@code path}, либо {@code predicate}. */
    private Map<String, Object> toggle(String label, String sourceKey, String sourceValue, String icon, String color) {
        Map<String, Object> toggle = new LinkedHashMap<>();
        toggle.put("label", label);
        toggle.put(sourceKey, sourceValue);
        toggle.put("icon", icon);
        toggle.put("color", color);
        return toggle;
    }
}
