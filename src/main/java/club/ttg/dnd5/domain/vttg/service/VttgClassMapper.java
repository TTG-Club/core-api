package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.character_class.model.ArmorProficiency;
import club.ttg.dnd5.domain.character_class.model.CasterType;
import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.character_class.model.ClassFeature;
import club.ttg.dnd5.domain.common.model.SectionType;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureOption;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureOptionReplacement;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureOptionsChoice;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureScaling;
import club.ttg.dnd5.domain.character_class.model.ClassResourceRecovery;
import club.ttg.dnd5.domain.character_class.model.CounterTableColumns;
import club.ttg.dnd5.domain.character_class.model.ClassTableColumn;
import club.ttg.dnd5.domain.character_class.model.ClassTableItem;
import club.ttg.dnd5.domain.character_class.model.MulticlassProficiency;
import club.ttg.dnd5.domain.character_class.model.SkillProficiency;
import club.ttg.dnd5.domain.character_class.model.WeaponProficiency;
import club.ttg.dnd5.domain.character_class.model.WeaponPropertyFilter;
import club.ttg.dnd5.domain.character_class.model.ClassTableColumnPurpose;
import club.ttg.dnd5.domain.character_class.model.mechanics.ClassMechanics;
import club.ttg.dnd5.domain.common.dictionary.Ability;
import club.ttg.dnd5.domain.common.dictionary.ArmorCategory;
import club.ttg.dnd5.domain.common.dictionary.Delimiter;
import club.ttg.dnd5.domain.common.dictionary.Dice;
import club.ttg.dnd5.domain.common.dictionary.Skill;
import club.ttg.dnd5.domain.common.dictionary.WeaponCategory;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.model.mechanics.ChoiceScaling;
import club.ttg.dnd5.domain.common.model.mechanics.CounterScaling;
import club.ttg.dnd5.domain.common.model.mechanics.GrantedSpellRef;
import club.ttg.dnd5.domain.common.model.mechanics.ResourceCounter;
import club.ttg.dnd5.domain.common.model.mechanics.SpellGrant;
import club.ttg.dnd5.domain.common.rest.dto.Name;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgClass;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgFeatData;
import club.ttg.dnd5.util.SlugifyUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Маппер класса TTG Club в формат компендиума VTTG ({@code type = "class"}, эталон
 * {@code ClassDefinition}).
 *
 * <p>Подклассы (дочерние классы) сворачиваются внутрь записи родителя как
 * {@link VttgClass.Subclass}. Ключ подкласса — его единственная идентичность на листе
 * персонажа, поэтому внутри класса ключи уникальны ({@link #keyedSubclasses}): два выпуска
 * одного подкласса (UA-версии «Арканного лучника») иначе приезжали бы с одним ключом.
 * Поуровневые улучшения умений ({@code scaling}) разворачиваются
 * в отдельные умения на своих уровнях — так их можно адресовать из {@code levelTable.featureKeys}.
 * Таблица прогрессии источника (колонки со значениями по уровням) транспонируется в строки
 * по уровням 1–20; бонус мастерства и состав умений уровня вычисляются здесь.</p>
 *
 * <p>Чего нет в модели TTG Club, берётся из канонических карт по ключу класса:
 * {@link #CASTING_ABILITY} (характеристика заклинателя) и {@link #SUBCLASS_LABEL} (подпись
 * группы подклассов). Стартовый уровень заклинателя и уровень выбора подкласса по правилам
 * PHB 2024 — {@code 1} и {@code 3} соответственно.</p>
 */
@Component
@RequiredArgsConstructor
public class VttgClassMapper {
    private static final String TYPE = "class";
    /** Слаг листа дерева разделов (совпадает с {@code SectionType.CLASS} = "classes"). */
    private static final String SECTION = "classes";
    /** Максимальный уровень персонажа D&D 5e — глубина таблицы прогрессии. */
    private static final int MAX_LEVEL = 20;
    /** Уровень выбора подкласса по умолчанию (PHB 2024). */
    private static final int DEFAULT_SUBCLASS_LEVEL = 3;
    /** Первый порядковый суффикс ключа подкласса, когда ключ не удалось развести источником. */
    private static final int FIRST_SUBCLASS_KEY_ORDINAL = 2;
    /** Стартовый уровень заклинательства базовых классов (PHB 2024). */
    private static final int SPELLCASTING_START_LEVEL = 1;
    /** Канонический ключ эпического дара: по нему потребитель узнаёт умение 19 уровня. */
    private static final String EPIC_BOON_KEY = "epic-boon";
    /** Уровень, раньше которого эпического дара по правилам PHB 2024 не бывает. */
    private static final int EPIC_BOON_LEVEL = 19;
    /** Названия эпического дара в источнике — своего признака у умения в модели нет. */
    private static final Set<String> EPIC_BOON_NAMES = Set.of("эпическая черта", "эпический дар");

    /** Заклинательная характеристика канонических классов (в модели не хранится). */
    private static final Map<String, String> CASTING_ABILITY = Map.of(
            "bard", "charisma",
            "cleric", "wisdom",
            "druid", "wisdom",
            "paladin", "charisma",
            "ranger", "wisdom",
            "sorcerer", "charisma",
            "warlock", "charisma",
            "wizard", "intelligence"
    );

    /** Подпись группы подклассов канонических классов (в модели не хранится). */
    private static final Map<String, String> SUBCLASS_LABEL = Map.ofEntries(
            Map.entry("barbarian", "Первобытный путь"),
            Map.entry("bard", "Бардовская коллегия"),
            Map.entry("cleric", "Божественный домен"),
            Map.entry("druid", "Друидический круг"),
            Map.entry("fighter", "Воинский архетип"),
            Map.entry("monk", "Монашеский орден"),
            Map.entry("paladin", "Священная клятва"),
            Map.entry("ranger", "Архетип следопыта"),
            Map.entry("rogue", "Архетип плута"),
            Map.entry("sorcerer", "Чародейское происхождение"),
            Map.entry("warlock", "Потусторонний покровитель"),
            Map.entry("wizard", "Магическая традиция")
    );

    private final VttgMarkupConverter markupConverter;
    private final VttgEquipmentMapper equipmentMapper;
    private final VttgFeatMechanicsMapper mechanicsMapper;

    public VttgClass toVttg(CharacterClass characterClass) {
        String key = classKey(characterClass);
        List<VttgClass.Feature> features = features(characterClass.getFeatures(), null);
        List<KeyedSubclass> keyedSubclasses = keyedSubclasses(characterClass);
        List<VttgClass.Subclass> subclasses = subclasses(keyedSubclasses);

        return VttgClass.builder()
                .type(TYPE)
                .id(key)
                .section(SECTION)
                .srcSection(SectionType.CLASS.getValue())
                .srcUrl(characterClass.getUrl())
                .key(key)
                .name(characterClass.getName())
                .nameEn(optional(characterClass.getEnglish()))
                .description(displayDescription(characterClass.getDescription()))
                .sourceKey(VttgSourceKeys.of(characterClass.getSource()))
                .isSRD(characterClass.getSrdVersion() != null)
                .hitDie(hitDie(characterClass.getHitDice()))
                .primaryAbilities(primaryAbilities(characterClass))
                .primaryAbilitiesDelimiter(primaryAbilitiesDelimiter(characterClass))
                .armorProficiencies(armor(characterClass.getArmorProficiency()))
                .armorProficienciesCustom(armorCustom(characterClass.getArmorProficiency()))
                .weaponProficiencies(weapon(characterClass.getWeaponProficiency()))
                .weaponProficienciesCustom(weaponCustom(characterClass.getWeaponProficiency()))
                .toolProficiencies(tools(characterClass.getToolProficiency()))
                .savingThrowProficiencies(abilities(characterClass.getSavingThrows()))
                .skillChoices(skillChoices(characterClass.getSkillProficiency()))
                .startingEquipment(startingEquipment(characterClass))
                .spellcasting(spellcasting(key, characterClass))
                .subclassLevel(subclassLevel(characterClass, subclasses))
                .subclassLabel(subclassLabel(key, characterClass))
                .subclasses(subclasses)
                .features(features)
                .levelTable(levelTable(table(characterClass), features))
                .tableColumns(tableColumns(table(characterClass)))
                .counters(counters(characterClass, keyedSubclasses))
                .multiclassProficiencies(multiclass(characterClass.getMulticlassProficiency()))
                .activeEffects(effects(characterClass.getActiveEffects()))
                .featData(featData(characterClass.getMechanics()))
                .build();
    }

    /**
     * Дары записи блоком {@code featData} — тем же, каким уезжают дары черты и предыстории.
     *
     * <p>Требований у класса нет: их проверяет мультиклассирование по ключевым
     * характеристикам, а не список предусловий записи.</p>
     *
     * @param mechanics механика записи или её умения; {@code null} — выдавать нечего
     * @return блок даров либо {@code null}
     */
    private VttgFeatData featData(ClassMechanics mechanics) {
        if (mechanics == null) {
            return null;
        }

        // Ресурсы у класса уже выведены своими полями записи ({@code counters}); повтори
        // их блок даров — и потребитель выдал бы то же самое дважды
        ClassMechanics withoutDuplicates = new ClassMechanics();

        withoutDuplicates.setModifiers(mechanics.getModifiers());
        withoutDuplicates.setProficiencies(mechanics.getProficiencies());
        withoutDuplicates.setChoices(mechanics.getChoices());
        withoutDuplicates.setSpellList(mechanics.getSpellList());
        withoutDuplicates.setFeats(mechanics.getFeats());
        withoutDuplicates.setSpells(spellsWithoutClassLists(mechanics.getSpells()));

        return mechanicsMapper.featData(withoutDuplicates, null);
    }

    /**
     * Выдача заклинаний для блока даров умения — без списков классов целиком.
     *
     * <p>Перечень остаётся: только в нём едут отметка «Подготавливать не нужно» и
     * характеристика — у записи ({@code grantedSpellsAlwaysPrepared}) и у отдельной
     * ссылки. Без них лист считал заклинания домена обычными, и их приходилось
     * готовить. Потребитель выдаёт перечень по {@code Feature.grantedSpells}, а повтор
     * здесь отсеивает по названию.</p>
     *
     * <p>Списки классов уезжают полем умения ({@code Feature.grantedClassSpells}): в блоке
     * даров их прочёл бы и лист, который не умеет спросить «весь список или выбрать», — и
     * положил бы чародею все заклинания класса разом.</p>
     *
     * @param grant выдача из механики; {@code null} — выдавать нечего
     * @return копия выдачи без списков классов либо {@code null}
     */
    private SpellGrant spellsWithoutClassLists(SpellGrant grant) {
        if (grant == null || CollectionUtils.isEmpty(grant.getSpells())) {
            return null;
        }
        SpellGrant result = new SpellGrant();
        result.setSpells(grant.getSpells());
        result.setSpellcastingAbility(grant.getSpellcastingAbility());
        result.setAlwaysPrepared(grant.getAlwaysPrepared());
        return result;
    }

    // ── Счётчики ресурсов ────────────────────────────────────────

    /**
     * Счётчики класса и его подклассов: ресурсы механики записи и её умений, а к ним —
     * колонки таблицы с заданным восстановлением ({@code resourceRecovery}).
     *
     * <p>Колонка-ресурс — прежний способ записи, оставленный ради классов, которые ещё не
     * переписаны на механику: редактор такие колонки больше не заводит. Колонка без
     * восстановления — это обычная колонка прогрессии (ячейки заклинаний, известные
     * заговоры), и счётчиком она не становится.</p>
     */
    private List<VttgClass.Counter> counters(CharacterClass characterClass,
                                             List<KeyedSubclass> subclasses) {
        List<VttgClass.Counter> result = new ArrayList<>(
                merged(mechanicsCounters(characterClass, null), counters(characterClass.getTable(), null)));

        // Ключ подкласса — тот же, под которым подкласс лёг в запись: по нему лист
        // отличает ресурс своего подкласса от ресурсов остальных
        for (KeyedSubclass subclass : subclasses) {
            result.addAll(merged(mechanicsCounters(subclass.record(), subclass.key()),
                    counters(subclass.record().getTable(), subclass.key())));
        }
        return result.isEmpty() ? null : result;
    }

    /**
     * Ресурсы механики и колонки-ресурсы одной записи вместе.
     *
     * <p>Колонка и механика — два способа записать один и тот же ресурс, и у класса,
     * который переписывают на механику, какое-то время есть оба. Побеждает механика: её
     * автор и заполняет, а колонка осталась от прежней записи и знает о ресурсе меньше —
     * ни нижней границы максимума, ни порции короткого отдыха у неё нет.</p>
     *
     * @param mechanics счётчики из механики записи и её умений.
     * @param columns счётчики из колонок таблицы прогрессии.
     * @return счётчики без повторов по ключу.
     */
    private List<VttgClass.Counter> merged(List<VttgClass.Counter> mechanics,
                                           List<VttgClass.Counter> columns) {
        Set<String> keys = mechanics.stream()
                .map(VttgClass.Counter::key)
                .collect(Collectors.toSet());

        List<VttgClass.Counter> result = new ArrayList<>(mechanics);
        columns.stream()
                .filter(counter -> !keys.contains(counter.key()))
                .forEach(result::add);
        return result;
    }

    /**
     * Счётчики из механики записи и её умений — основной способ записать ресурс класса:
     * максимум формулой или ступенями, нижняя граница максимума и порция короткого
     * отдыха есть только здесь.
     */
    private List<VttgClass.Counter> mechanicsCounters(CharacterClass characterClass, String subclassKey) {
        List<OwnedCounter> counters = new ArrayList<>();
        collectCounters(characterClass.getMechanics(), null, 1, counters);
        for (ClassFeature feature : Optional.ofNullable(characterClass.getFeatures()).orElse(List.of())) {
            if (feature != null) {
                collectCounters(feature.getMechanics(), featureKey(feature), feature.getLevel(), counters);
            }
        }

        List<VttgClass.Counter> result = new ArrayList<>();
        for (OwnedCounter owned : counters) {
            ResourceCounter counter = owned.counter();
            Map<String, Integer> progression = mechanicsMapper.counterProgression(counter);
            boolean hasMax = StringUtils.hasText(counter.getMax());
            if (!StringUtils.hasText(counter.getKey()) || (!hasMax && progression == null)) {
                continue;
            }
            result.add(new VttgClass.Counter(counter.getKey(), counterName(counter),
                    optional(counter.getShortName()), counterStartLevel(counter, owned.ownerLevel()),
                    VttgDictionaries.recovery(counter.resolveRecovery()),
                    progression, hasMax ? counter.getMax() : null, counter.resolveMin(), subclassKey,
                    owned.featureKey(), VttgDictionaries.restRule(counter.resolveShortRest()),
                    VttgDictionaries.restRule(counter.resolveLongRest()),
                    flag(counter.resolveStartsEmpty())));
        }
        return result;
    }

    /**
     * Ресурс вместе с умением, механикой которого он заведён.
     *
     * <p>Ресурс умения выгружается счётчиком класса — только там известен уровень класса,
     * от которого идут ступени и уровень появления. Но без ключа умения потребитель не
     * может вернуть ресурс в его умение: в мастерской «Бардовское вдохновение» становилось
     * ресурсом класса, а само умение выглядело пустым.</p>
     *
     * @param counter    ресурс из механики.
     * @param featureKey ключ умения; {@code null} — ресурс самой записи.
     * @param ownerLevel уровень умения, раньше которого ресурса нет; у ресурса записи — 1.
     */
    private record OwnedCounter(ResourceCounter counter, String featureKey, int ownerLevel) {
    }

    /**
     * Уровень, с которого счётчик появляется: первая ступень с зарядами, но не раньше
     * умения, механикой которого ресурс заведён.
     *
     * <p>Ресурс со ступенями до первой из них не существует вовсе: кости превосходства
     * появляются на третьем уровне вместе с подклассом, и счётчик «0 из 0» на первых двух
     * уровнях листа только мешал бы. Ступень с нулём зарядов ресурс тоже не открывает.</p>
     *
     * <p>Ресурс умения без ступеней появляется вместе с умением: иначе у варвара шестого
     * уровня на листе уже висела «Непреклонная ярость» одиннадцатого.</p>
     *
     * @param counter    ресурс из механики.
     * @param ownerLevel уровень умения; у ресурса самой записи — 1.
     * @return уровень появления счётчика.
     */
    private int counterStartLevel(ResourceCounter counter, int ownerLevel) {
        int floor = Math.max(ownerLevel, 1);
        if (CollectionUtils.isEmpty(counter.getScaling())) {
            return floor;
        }
        int firstStep = counter.getScaling().stream()
                .filter(step -> step != null && step.getLevel() != null
                        && step.getMax() != null && step.getMax() > 0)
                .mapToInt(CounterScaling::getLevel)
                .min()
                .orElse(1);
        return Math.max(firstStep, floor);
    }

    private void collectCounters(ClassMechanics mechanics, String featureKey, int ownerLevel,
                                 List<OwnedCounter> target) {
        if (mechanics == null || CollectionUtils.isEmpty(mechanics.getCounters())) {
            return;
        }
        for (ResourceCounter counter : mechanics.getCounters()) {
            if (counter != null) {
                target.add(new OwnedCounter(counter, featureKey, ownerLevel));
            }
        }
    }

    /** Подпись счётчика: своя, иначе ключ — иначе плитка на листе осталась бы безымянной. */
    private String counterName(ResourceCounter counter) {
        return StringUtils.hasText(counter.getName()) ? counter.getName() : counter.getKey();
    }

    /**
     * Подклассы записи класса без скрытых — тот же отбор, что и у {@link #subclasses}:
     * собственные и привязанные дополнительной связью. Подкласс из WoW, доступный классу
     * из PHB, выгружается внутри записи каждого из них.
     */
    private List<CharacterClass> subclassSource(CharacterClass characterClass) {
        Collection<CharacterClass> own = characterClass.getSubclasses();
        Collection<CharacterClass> linked = characterClass.getLinkedSubclasses();
        return Stream.concat(
                        own == null ? Stream.empty() : own.stream(),
                        linked == null ? Stream.empty() : linked.stream())
                .filter(Objects::nonNull)
                .filter(child -> !child.isHiddenEntity())
                .distinct()
                .toList();
    }

    /** Счётчики одной таблицы прогрессии. */
    private List<VttgClass.Counter> counters(List<ClassTableColumn> columns, String subclassKey) {
        if (columns == null) {
            return List.of();
        }
        List<VttgClass.Counter> result = new ArrayList<>();
        for (ClassTableColumn column : columns) {
            VttgClass.Counter counter = counter(column, subclassKey);
            if (counter != null) {
                result.add(counter);
            }
        }
        return result;
    }

    /**
     * Счётчик из колонки таблицы. Прогрессия собирается только из числовых значений:
     * колонка ресурса может нести прочерк или «безлимит» — такие уровни в максимум не
     * переводятся, и на них счётчик просто не меняется.
     */
    private VttgClass.Counter counter(ClassTableColumn column, String subclassKey) {
        if (column == null || !StringUtils.hasText(column.getName())
                || column.getResourceRecovery() == null
                || column.getResourceRecovery() == ClassResourceRecovery.NONE
                || column.getScaling() == null) {
            return null;
        }

        Map<String, Integer> progression = new LinkedHashMap<>();
        int startLevel = Integer.MAX_VALUE;

        for (ClassTableItem item : column.getScaling()) {
            if (item == null || !StringUtils.hasText(item.getValue())) {
                continue;
            }
            Integer value = numeric(item.getValue());
            if (value == null) {
                continue;
            }
            progression.put(String.valueOf(item.getLevel()), value);
            startLevel = Math.min(startLevel, item.getLevel());
        }

        if (progression.isEmpty()) {
            return null;
        }

        return new VttgClass.Counter(columnKey(column), column.getName(),
                optional(column.getShortName()), startLevel, recovery(column.getResourceRecovery()),
                progression, null, null, subclassKey, null, null, null, null);
    }

    /** Способ восстановления в словаре потребителя. */
    private String recovery(ClassResourceRecovery recovery) {
        return recovery == ClassResourceRecovery.SHORT_REST ? "short" : "long";
    }

    /** Целое из значения ячейки; нечисловое («—», «∞») даёт {@code null}. */
    private Integer numeric(String value) {
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    // ── Подклассы ────────────────────────────────────────────────

    /**
     * Дочерний класс вместе с ключом, под которым он уходит в запись.
     *
     * @param record дочерний класс источника.
     * @param key    уникальный внутри родителя ключ подкласса.
     */
    private record KeyedSubclass(CharacterClass record, String key) {
    }

    /**
     * Видимые подклассы в порядке имени с уникальными ключами.
     *
     * <p>Ключ выводится из английского названия, и у двух выпусков одного подкласса он
     * совпадает. Правило одно с листом ({@code uniqueSubclassKeys} в модуле dnd5e-2024),
     * чтобы ключ у персонажа пережил переустановку пака: ключ, встречающийся у нескольких
     * подклассов, у каждого из них дополняется ключом источника ({@code arcane-archer-uaau});
     * остающийся повтор (тот же источник дважды) получает порядковый номер. Подкласс с
     * уникальным ключом не переименовывается никогда.</p>
     */
    private List<KeyedSubclass> keyedSubclasses(CharacterClass characterClass) {
        List<CharacterClass> children = subclassSource(characterClass).stream()
                .sorted(Comparator.comparing(CharacterClass::getName,
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();

        Map<String, Long> occurrences = children.stream()
                .collect(Collectors.groupingBy(this::subclassKey, Collectors.counting()));

        Set<String> used = new HashSet<>();
        List<KeyedSubclass> result = new ArrayList<>();
        for (CharacterClass child : children) {
            String base = subclassKey(child);
            String bySource = occurrences.get(base) > 1
                    ? base + "-" + VttgSourceKeys.of(child.getSource())
                    : base;
            String candidate = bySource;
            for (int ordinal = FIRST_SUBCLASS_KEY_ORDINAL; !used.add(candidate); ordinal++) {
                candidate = bySource + "-" + ordinal;
            }
            result.add(new KeyedSubclass(child, candidate));
        }
        return result;
    }

    private List<VttgClass.Subclass> subclasses(List<KeyedSubclass> subclasses) {
        return subclasses.stream()
                .map(keyed -> subclass(keyed.record(), keyed.key()))
                .toList();
    }

    private VttgClass.Subclass subclass(CharacterClass subclass, String key) {
        List<VttgClass.Feature> features = features(subclass.getFeatures(), key);
        return VttgClass.Subclass.builder()
                .key(key)
                .name(subclass.getName())
                .nameEn(optional(subclass.getEnglish()))
                .description(displayDescription(subclass.getDescription()))
                .unlockLevel(unlockLevel(features))
                .sourceKey(VttgSourceKeys.of(subclass.getSource()))
                .spellcasting(spellcasting(null, subclass))
                .features(features)
                .levelTable(hasTable(table(subclass)) ? levelTable(table(subclass), features) : null)
                .tableColumns(tableColumns(table(subclass)))
                .activeEffects(effects(subclass.getActiveEffects()))
                .featData(featData(subclass.getMechanics()))
                .build();
    }

    /** Уровень открытия подкласса — минимальный уровень его умений (иначе {@code 3}). */
    private Integer unlockLevel(List<VttgClass.Feature> features) {
        return features.stream()
                .map(VttgClass.Feature::level)
                .filter(Objects::nonNull)
                .min(Integer::compareTo)
                .orElse(DEFAULT_SUBCLASS_LEVEL);
    }

    // ── Умения ───────────────────────────────────────────────────

    /**
     * Умения класса/подкласса. Каждое умение источника даёт основную запись на своём уровне,
     * а каждый элемент {@code scaling} — отдельную запись на своём уровне (плоская модель эталона).
     * Порядок: по уровню, затем в порядке источника.
     */
    private List<VttgClass.Feature> features(List<ClassFeature> features, String subclassKey) {
        if (features == null) {
            return List.of();
        }
        List<VttgClass.Feature> result = new ArrayList<>();
        for (ClassFeature feature : features) {
            if (feature == null) {
                continue;
            }
            String key = featureKey(feature);
            result.add(new VttgClass.Feature(key, feature.getName(),
                    displayDescription(feature.getDescription()), feature.getLevel(),
                    subclassKey, choices(feature.getOptions()),
                    choiceConfig(feature.getOptionsChoice(), feature.getOptionsName()),
                    flag(feature.isAbilityImprovement()), flag(feature.isFightingStyleChoice()),
                    featureSkillChoice(feature.getSkillChoice()), flag(feature.isInformationalOnly()),
                    grantedSpells(feature.getMechanics(), feature.getLevel()),
                    grantedSpellsByLevel(feature.getMechanics(), feature.getLevel()),
                    grantedClassSpells(feature.getMechanics()), effects(feature.getActiveEffects()),
                    featData(feature.getMechanics())));
            appendScaling(result, feature, key, subclassKey);
        }
        result.sort(Comparator.comparing(feature -> feature.level() == null ? 0 : feature.level()));
        return result;
    }

    /** Разворачивает {@code scaling} умения в отдельные записи (ключ — {@code <feature>-<level>}). */
    private void appendScaling(List<VttgClass.Feature> target, ClassFeature feature,
                               String baseKey, String subclassKey) {
        if (feature.getScaling() == null) {
            return;
        }
        for (ClassFeatureScaling scaling : feature.getScaling()) {
            if (scaling == null) {
                continue;
            }
            String name = StringUtils.hasText(scaling.getName()) ? scaling.getName() : feature.getName();
            // Флаги умения повторяются на каждой его ступени: без них уровень читается
            // пустой строкой — бард на 8, 12 и 16 уровнях получал запись «Улучшение
            // характеристик» и ни прибавки к характеристикам, ни черты, а ступени
            // информационного умения уезжали на лист персонажа отдельными записями
            target.add(new VttgClass.Feature(baseKey + "-" + scaling.getLevel(), name,
                    displayDescription(scaling.getDescription()), scaling.getLevel(), subclassKey, null, null,
                    flag(feature.isAbilityImprovement()), null, null, flag(feature.isInformationalOnly()),
                    null, null, null, null, null));
        }
    }

    private List<VttgClass.Choice> choices(List<ClassFeatureOption> options) {
        if (options == null || options.isEmpty()) {
            return null;
        }
        List<VttgClass.Choice> result = new ArrayList<>();
        for (ClassFeatureOption option : options) {
            if (option == null) {
                continue;
            }
            result.add(new VttgClass.Choice(optionKey(option), optionName(option.getName()),
                    optionNameEn(option.getName()), displayDescription(option.getDescription()),
                    optional(option.getAdditional()), description(option.getPrerequisite()),
                    option.getRequiredClassLevel(), flag(option.isHideInSubclasses()),
                    flag(option.isRepeatable()), effects(option.getActiveEffects()),
                    optionFeatData(option.getMechanics())));
        }
        return result.isEmpty() ? null : result;
    }

    /**
     * Дары варианта умения — блоком {@code featData} целиком, вместе с ресурсами и
     * заклинаниями.
     *
     * <p>Тем и отличается от {@link #featData(ClassMechanics)}: у умения ресурсы и
     * заклинания выведены полями записи ({@code Feature.grantedSpells}, счётчики класса),
     * и повтор в блоке даров выдал бы то же самое дважды. У варианта таких полей нет и
     * быть не может — его дары действуют, только пока он выбран, — поэтому здесь блок
     * отдаётся как есть.</p>
     *
     * @param mechanics механика варианта; {@code null} — выдавать нечего
     * @return блок даров либо {@code null}
     */
    private VttgFeatData optionFeatData(ClassMechanics mechanics) {
        if (mechanics == null) {
            return null;
        }
        return mechanicsMapper.featData(mechanics, null);
    }

    /**
     * Настройка выбора из вариантов умения. Отдаётся, только когда список выбираемый:
     * у справочного списка настройки нет, и потребитель показывает варианты текстом.
     *
     * @param choice      настройка выбора из источника
     * @param optionsName название списка вариантов умения — подпись выбора по умолчанию
     */
    private VttgClass.ChoiceConfig choiceConfig(ClassFeatureOptionsChoice choice, String optionsName) {
        if (choice == null) {
            return null;
        }
        String label = StringUtils.hasText(choice.getLabel()) ? choice.getLabel() : optionsName;
        return new VttgClass.ChoiceConfig(optional(label), choice.getCount(),
                choiceProgression(choice.getScaling()), choiceReplacement(choice.getReplacement()));
    }

    /**
     * Правило замены выбранного варианта в словаре VTTG: {@code every-level} либо
     * {@code choice-levels}; {@code null} — замены нет, и поля в выгрузке нет.
     */
    private String choiceReplacement(ClassFeatureOptionReplacement replacement) {
        if (replacement == null) {
            return null;
        }
        return switch (replacement) {
            case EVERY_LEVEL -> "every-level";
            case CHOICE_LEVELS -> "choice-levels";
        };
    }

    /** Ступени количества по уровням: {@code уровень строкой → сколько выбрано всего}. */
    private Map<String, Integer> choiceProgression(List<ChoiceScaling> scaling) {
        if (CollectionUtils.isEmpty(scaling)) {
            return null;
        }
        Map<String, Integer> progression = new LinkedHashMap<>();
        scaling.stream()
                .filter(step -> step != null && step.getLevel() != null && step.getCount() != null)
                .sorted(Comparator.comparingInt(ChoiceScaling::getLevel))
                .forEach(step -> progression.put(String.valueOf(step.getLevel()), step.getCount()));
        return progression.isEmpty() ? null : progression;
    }

    // ── Таблица прогрессии ───────────────────────────────────────

    /**
     * Таблица прогрессии по уровням 1–20: {@code level}, бонус мастерства, ключи умений уровня
     * ({@code featureKeys}) и динамические колонки источника (значение соответствующего уровня).
     */
    private List<Map<String, Object>> levelTable(List<ClassTableColumn> columns, List<VttgClass.Feature> features) {
        Map<Integer, List<String>> keysByLevel = featureKeysByLevel(features);
        Map<String, Map<Integer, String>> columnValues = columnValues(columns);
        Map<Integer, Integer> newCantrips = newByLevel(columns, ClassTableColumnPurpose.CANTRIPS_KNOWN);
        Map<Integer, Integer> newSpells = newByLevel(columns, ClassTableColumnPurpose.SPELLS_KNOWN,
                ClassTableColumnPurpose.PREPARED_SPELLS);

        List<Map<String, Object>> table = new ArrayList<>();
        for (int level = 1; level <= MAX_LEVEL; level++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("level", level);
            row.put("proficiencyBonus", proficiencyBonus(level));
            row.put("featureKeys", keysByLevel.getOrDefault(level, List.of()));
            putIfPresent(row, "newCantrips", newCantrips.get(level));
            putIfPresent(row, "newSpells", newSpells.get(level));
            for (Map.Entry<String, Map<Integer, String>> column : columnValues.entrySet()) {
                String value = column.getValue().get(level);
                if (value != null) {
                    row.put(column.getKey(), value);
                }
            }
            table.add(row);
        }
        return table;
    }

    private void putIfPresent(Map<String, Object> row, String key, Integer value) {
        if (value != null && value > 0) {
            row.put(key, value);
        }
    }

    /**
     * Сколько НОВЫХ заговоров или заклинаний игрок выбирает на каждом уровне.
     *
     * <p>В таблице класса такая колонка хранит итог («известно заговоров: 3, 3, 3, 4…»), а
     * мастер повышения уровня спрашивает прирост. Прирост и считается — разностью с
     * предыдущим заполненным уровнем; убыль (её не бывает у канонических классов, но
     * бывает у самописных) в вопрос не превращается.</p>
     *
     * <p>Колонки без назначения ({@link ClassTableColumnPurpose#NONE}) в расчёт не идут:
     * подпись угадывать нельзя — на переведённом классе она любая.</p>
     */
    private Map<Integer, Integer> newByLevel(List<ClassTableColumn> columns,
                                             ClassTableColumnPurpose... purposes) {
        Map<Integer, Integer> result = new LinkedHashMap<>();
        if (columns == null) {
            return result;
        }
        Set<ClassTableColumnPurpose> wanted = Set.of(purposes);
        for (ClassTableColumn column : columns) {
            if (column == null || column.getScaling() == null
                    || column.getPurpose() == null || !wanted.contains(column.getPurpose())) {
                continue;
            }
            int previous = 0;
            for (ClassTableItem item : sortedByLevel(column.getScaling())) {
                Integer total = item.getValue() == null ? null : numeric(item.getValue());
                if (total == null) {
                    continue;
                }
                int gain = total - previous;
                previous = total;
                if (gain > 0) {
                    result.merge(item.getLevel(), gain, Integer::sum);
                }
            }
        }
        return result;
    }

    /** Значения колонки по возрастанию уровня: в источнике порядок строк не гарантирован. */
    private List<ClassTableItem> sortedByLevel(List<ClassTableItem> scaling) {
        return scaling.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(ClassTableItem::getLevel))
                .toList();
    }

    /** Ключи умений (включая развёрнутый scaling), сгруппированные по уровню получения. */
    private Map<Integer, List<String>> featureKeysByLevel(List<VttgClass.Feature> features) {
        Map<Integer, List<String>> result = new LinkedHashMap<>();
        for (VttgClass.Feature feature : features) {
            if (feature.level() == null) {
                continue;
            }
            result.computeIfAbsent(feature.level(), level -> new ArrayList<>()).add(feature.key());
        }
        return result;
    }

    /** Значения колонок источника по ключу колонки → (уровень → значение). */
    private Map<String, Map<Integer, String>> columnValues(List<ClassTableColumn> columns) {
        Map<String, Map<Integer, String>> result = new LinkedHashMap<>();
        if (columns == null) {
            return result;
        }
        for (ClassTableColumn column : columns) {
            if (column == null || column.getScaling() == null) {
                continue;
            }
            Map<Integer, String> byLevel = new LinkedHashMap<>();
            for (ClassTableItem item : column.getScaling()) {
                if (item != null && StringUtils.hasText(item.getValue())) {
                    byLevel.put(item.getLevel(), item.getValue());
                }
            }
            if (!byLevel.isEmpty()) {
                result.put(columnKey(column), byLevel);
            }
        }
        return result;
    }

    /** Описание дополнительных колонок таблицы (ключ значения + подпись). */
    private List<VttgClass.TableColumn> tableColumns(List<ClassTableColumn> columns) {
        if (columns == null) {
            return null;
        }
        List<VttgClass.TableColumn> result = new ArrayList<>();
        for (ClassTableColumn column : columns) {
            if (column == null || !hasTableValues(column) || !StringUtils.hasText(column.getName())) {
                continue;
            }
            result.add(new VttgClass.TableColumn(columnKey(column), column.getName(), null));
        }
        return result.isEmpty() ? null : result;
    }

    /**
     * Таблица прогрессии записи вместе с колонками её ресурсов: ресурс, отмеченный
     * «показывать в таблице», едет к потребителю и счётчиком, и колонкой — счётчик тратят
     * на листе, а колонка нужна книге.
     *
     * @param characterClass класс или подкласс.
     * @return колонки таблицы.
     */
    private List<ClassTableColumn> table(CharacterClass characterClass) {
        List<CounterTableColumns.Source> sources = new ArrayList<>();
        if (characterClass.getMechanics() != null) {
            sources.add(new CounterTableColumns.Source(characterClass.getMechanics().getCounters(),
                    characterClass.getMechanics().getChoices(), 1));
        }
        for (ClassFeature feature : Optional.ofNullable(characterClass.getFeatures()).orElse(List.of())) {
            if (feature != null && feature.getMechanics() != null) {
                sources.add(new CounterTableColumns.Source(feature.getMechanics().getCounters(),
                        feature.getMechanics().getChoices(), Math.max(1, feature.getLevel())));
            }
        }
        return CounterTableColumns.extend(characterClass.getTable(), sources);
    }

    private boolean hasTable(List<ClassTableColumn> columns) {
        return columns != null && columns.stream().anyMatch(this::hasTableValues);
    }

    private boolean hasTableValues(ClassTableColumn column) {
        return column != null && column.getScaling() != null && column.getScaling().stream()
                .anyMatch(item -> item != null && StringUtils.hasText(item.getValue()));
    }

    /** Бонус мастерства по уровню: 2 (1–4), 3 (5–8), 4 (9–12), 5 (13–16), 6 (17–20). */
    private int proficiencyBonus(int level) {
        return 2 + (level - 1) / 4;
    }

    // ── Владения ─────────────────────────────────────────────────

    private List<String> armor(ArmorProficiency proficiency) {
        if (proficiency == null || proficiency.getCategory() == null) {
            return List.of();
        }
        return proficiency.getCategory().stream()
                .filter(Objects::nonNull)
                .map(ArmorCategory::name)
                .map(value -> value.toLowerCase(Locale.ROOT))
                .distinct()
                .toList();
    }

    /**
     * Приписка к владению доспехами. Пустая строка опускается: поле в записи должно
     * появляться, только когда автор его действительно заполнил.
     */
    private String armorCustom(ArmorProficiency proficiency) {
        return proficiency == null ? null : custom(proficiency.getCustom());
    }

    /** Приписка к владению оружием; см. {@link #armorCustom(ArmorProficiency)}. */
    private String weaponCustom(WeaponProficiency proficiency) {
        return proficiency == null ? null : custom(proficiency.getCustom());
    }

    private String custom(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /**
     * Владения оружием: сначала категории ({@code simple}/{@code martial}/…), за ними
     * владения по свойству ключом {@code <группа>:<свойство>} — {@code martial:finesse}.
     * Свойство без ключа VTTG (см. {@link VttgDictionaries#weaponProperty}) опускается.
     */
    private List<String> weapon(WeaponProficiency proficiency) {
        if (proficiency == null) {
            return List.of();
        }
        Stream<String> categories = proficiency.getCategory() == null ? Stream.empty()
                : proficiency.getCategory().stream()
                        .filter(Objects::nonNull)
                        .map(this::weaponCategory);
        Stream<String> filters = proficiency.getPropertyFilters() == null ? Stream.empty()
                : proficiency.getPropertyFilters().stream()
                        .filter(Objects::nonNull)
                        .map(this::weaponPropertyFilter)
                        .filter(Objects::nonNull);
        return Stream.concat(categories, filters)
                .distinct()
                .toList();
    }

    /** Владение по свойству: {@code MARTIAL + FINESSE → "martial:finesse"}; {@code null}, если ключа нет. */
    private String weaponPropertyFilter(WeaponPropertyFilter filter) {
        String group = VttgDictionaries.weaponGroup(filter.group());
        String property = VttgDictionaries.weaponProperty(filter.property());
        return group == null || property == null ? null : group + ":" + property;
    }

    /** Категория оружия эталона: рукопашное/дальнобойное сворачивается в simple/martial. */
    private String weaponCategory(WeaponCategory category) {
        return switch (category) {
            case SIMPLE_MELEE, SIMPLE_RANGED -> "simple";
            case MATERIAL_MELEE, MATERIAL_RANGED -> "martial";
            case FIREARM -> "firearm";
            case FUTURISTIC -> "futuristic";
        };
    }

    /** Инструменты источника — свободный текст одной строкой; пустой список при отсутствии. */
    private List<String> tools(String toolProficiency) {
        return StringUtils.hasText(toolProficiency) ? List.of(toolProficiency.trim()) : List.of();
    }

    private List<String> abilities(Set<Ability> abilities) {
        if (abilities == null) {
            return List.of();
        }
        return abilities.stream()
                .filter(Objects::nonNull)
                .map(ability -> ability.name().toLowerCase(Locale.ROOT))
                .toList();
    }

    /**
     * Взведённый флаг умения; снятый опускается ({@code null}).
     *
     * <p>Флаги — это подсказки мастеру повышения уровня, а не свойства записи: «здесь
     * спроси про характеристики». Ложь в выгрузке несла бы ровно ноль сведений и
     * висела бы у каждого умения каждого класса.</p>
     */
    private Boolean flag(boolean value) {
        return value ? Boolean.TRUE : null;
    }

    /**
     * Активные эффекты как есть: {@link ActiveEffect} заполняется в мастерской сразу в
     * вокабуляре VTTG — так же, как у черты и предмета. Пустой список опускается.
     */
    private List<ActiveEffect> effects(List<ActiveEffect> effects) {
        return CollectionUtils.isEmpty(effects) ? null : effects;
    }

    /**
     * Заклинания, которые умение выдаёт без выбора на уровне самого умения, — списком id
     * (они же url записей справочника), как их ждёт {@code ClassFeature.grantedSpells}
     * эталона.
     *
     * <p>Ссылка, открывающаяся позже умения, сюда не идёт — она в
     * {@link #grantedSpellsByLevel}. Иначе жрец домена получал бы на 3 уровне все десять
     * заклинаний домена, вплоть до 5 круга.</p>
     *
     * @param mechanics    механика умения
     * @param featureLevel уровень класса, на котором умение получают
     */
    private List<String> grantedSpells(ClassMechanics mechanics, Integer featureLevel) {
        List<String> result = grantedSpellRefs(mechanics).stream()
                .filter(ref -> opensLater(ref, featureLevel) == null)
                .map(ref -> ref.getUrl().trim())
                .distinct()
                .toList();
        return result.isEmpty() ? null : result;
    }

    /**
     * Заклинания умения, открывающиеся позже него: {@code уровень класса строкой → id}.
     *
     * @param mechanics    механика умения
     * @param featureLevel уровень класса, на котором умение получают
     * @return поуровневая выдача либо {@code null}, если всё открывается сразу
     */
    private Map<String, List<String>> grantedSpellsByLevel(ClassMechanics mechanics, Integer featureLevel) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        grantedSpellRefs(mechanics).stream()
                .filter(ref -> opensLater(ref, featureLevel) != null)
                .sorted(Comparator.comparing(GrantedSpellRef::getRequiredLevel))
                .forEach(ref -> {
                    List<String> spells = result.computeIfAbsent(
                            String.valueOf(ref.getRequiredLevel()), level -> new ArrayList<>());
                    String url = ref.getUrl().trim();
                    if (!spells.contains(url)) {
                        spells.add(url);
                    }
                });
        return result.isEmpty() ? null : result;
    }

    /**
     * Списки классов, которые умение выдаёт целиком, — полем умения (см.
     * {@link #spellsWithoutClassLists}).
     *
     * @param mechanics механика умения
     * @return группы списков либо {@code null}
     */
    private List<VttgFeatData.GrantedClassSpells> grantedClassSpells(ClassMechanics mechanics) {
        return mechanics == null ? null : mechanicsMapper.grantedClassSpells(mechanics.getSpells());
    }

    /** Ссылки выдачи умения с непустым url. */
    private List<GrantedSpellRef> grantedSpellRefs(ClassMechanics mechanics) {
        SpellGrant grant = mechanics == null ? null : mechanics.getSpells();
        if (grant == null || CollectionUtils.isEmpty(grant.getSpells())) {
            return List.of();
        }
        return grant.getSpells().stream()
                .filter(Objects::nonNull)
                .filter(ref -> StringUtils.hasText(ref.getUrl()))
                .toList();
    }

    /**
     * Уровень класса, на котором ссылка открывается позже умения.
     *
     * @return уровень ссылки либо {@code null}, если она открывается вместе с умением
     */
    private Integer opensLater(GrantedSpellRef ref, Integer featureLevel) {
        Integer required = ref.getRequiredLevel();
        int gained = featureLevel == null ? 1 : featureLevel;
        return required != null && required > gained ? required : null;
    }

    /**
     * Выбор навыков у САМОГО умения. В отличие от {@link #skillChoices(SkillProficiency)}
     * пустое значение здесь опускается: у класса блок выбора есть всегда (пусть и с
     * нулём), а у умения его отсутствие и означает «умение навыков не даёт».
     */
    private VttgClass.SkillChoices featureSkillChoice(SkillProficiency proficiency) {
        if (proficiency == null || proficiency.getCount() <= 0) {
            return null;
        }
        return skillChoices(proficiency);
    }

    private VttgClass.SkillChoices skillChoices(SkillProficiency proficiency) {
        if (proficiency == null) {
            return new VttgClass.SkillChoices(0, List.of());
        }
        List<String> from = proficiency.getSkills() == null ? List.of()
                : proficiency.getSkills().stream()
                        .filter(Objects::nonNull)
                        .map(this::skillKey)
                        .toList();
        return new VttgClass.SkillChoices(proficiency.getCount(), from);
    }

    private VttgClass.MulticlassProficiencies multiclass(MulticlassProficiency multiclass) {
        if (multiclass == null) {
            return null;
        }
        return new VttgClass.MulticlassProficiencies(
                armor(multiclass.getArmor()),
                armorCustom(multiclass.getArmor()),
                weapon(multiclass.getWeapon()),
                weaponCustom(multiclass.getWeapon()),
                tools(multiclass.getToolProficiency()),
                multiclass.getSkills());
    }

    // ── Прочее ───────────────────────────────────────────────────

    /**
     * Стартовое снаряжение. Основной источник — структурированное {@code startingEquipment}
     * (варианты «А», «Б», … с предметами и монетами): именно его показывает сайт, и только из
     * него получаются ссылки на карточки предметов. Свободный текст {@code equipment} —
     * легаси-запас для записей, которые на структуру ещё не перевели; он выгружается одним
     * вариантом. Нет ни того, ни другого — {@code null} (поле опускается).
     */
    private List<VttgClass.StartingEquipment> startingEquipment(CharacterClass characterClass) {
        List<VttgEquipmentMapper.RenderedOption> rendered =
                equipmentMapper.render(characterClass.getStartingEquipment());
        if (!rendered.isEmpty()) {
            List<VttgClass.StartingEquipment> options = new ArrayList<>(rendered.size());
            for (int index = 0; index < rendered.size(); index++) {
                VttgEquipmentMapper.RenderedOption option = rendered.get(index);
                options.add(new VttgClass.StartingEquipment(equipmentMapper.label(index),
                        option.description(), option.items(), option.coins(), option.coin()));
            }
            return options;
        }

        String text = description(characterClass.getEquipment());
        return StringUtils.hasText(text)
                ? List.of(new VttgClass.StartingEquipment(equipmentMapper.label(0), text))
                : null;
    }

    /** Заклинательство: {@code null}, если класс не заклинатель или неизвестна характеристика. */
    private VttgClass.Spellcasting spellcasting(String classKey, CharacterClass characterClass) {
        String type = casterTypeKey(characterClass.getCasterType());
        if (type == null) {
            return null;
        }
        String ability = castingAbility(classKey, characterClass);
        if (ability == null) {
            return null;
        }
        Integer startLevel = characterClass.getSpellcastingStartLevel();
        return new VttgClass.Spellcasting(type, ability,
                startLevel == null ? SPELLCASTING_START_LEVEL : startLevel);
    }

    /**
     * Заклинательная характеристика: своя у записи, иначе каноническая по ключу класса.
     *
     * <p>Карта осталась запасным вариантом ради записей, сохранённых до появления поля:
     * у переведённого или самописного класса её в карте нет, и до появления поля вся
     * заклинательная конфигурация у него молча пропадала.</p>
     */
    private String castingAbility(String classKey, CharacterClass characterClass) {
        Ability ability = characterClass.getSpellcastingAbility();
        if (ability != null) {
            return ability.name().toLowerCase(Locale.ROOT);
        }
        return classKey == null ? null : CASTING_ABILITY.get(classKey);
    }

    private String casterTypeKey(CasterType casterType) {
        if (casterType == null) {
            return null;
        }
        return switch (casterType) {
            case FULL -> "full";
            case HALF -> "half";
            case THIRD -> "third";
            case PACT -> "pact";
            case MULTICLASS, NONE -> null;
        };
    }

    private Integer subclassLevel(CharacterClass characterClass, List<VttgClass.Subclass> subclasses) {
        if (characterClass.getSubclassLevel() != null) {
            return characterClass.getSubclassLevel();
        }
        return subclasses.stream()
                .map(VttgClass.Subclass::getUnlockLevel)
                .filter(Objects::nonNull)
                .min(Integer::compareTo)
                .orElse(DEFAULT_SUBCLASS_LEVEL);
    }

    private String subclassLabel(String classKey, CharacterClass characterClass) {
        if (StringUtils.hasText(characterClass.getSubclassLabel())) {
            return characterClass.getSubclassLabel();
        }
        return classKey == null ? null : SUBCLASS_LABEL.getOrDefault(classKey, "Подкласс");
    }

    private Integer hitDie(Dice hitDice) {
        return hitDice == null ? null : hitDice.getMaxValue();
    }

    /**
     * Основные характеристики класса. Пустой список опускаем: у записи, где их не
     * заполнили, поле не должно появляться пустым — потребитель отличает «не задано»
     * от «задан пустой набор».
     */
    private List<String> primaryAbilities(CharacterClass characterClass) {
        List<String> result = abilities(characterClass.getPrimaryCharacteristics());
        return result.isEmpty() ? null : result;
    }

    /**
     * Разделитель основных характеристик — только у списка из двух и более: у одной
     * характеристики он ничего не разделяет, и «и» в записи читалось бы как обрезанный
     * список.
     */
    private String primaryAbilitiesDelimiter(CharacterClass characterClass) {
        Delimiter delimiter = characterClass.getDelimiterPrimary();
        Set<Ability> primary = characterClass.getPrimaryCharacteristics();
        if (delimiter == null || primary == null || primary.size() < 2) {
            return null;
        }
        return delimiter.name().toLowerCase(Locale.ROOT);
    }

    private String description(String markup) {
        String text = markupConverter.toText(markup);
        return StringUtils.hasText(text) ? text : null;
    }

    /**
     * Описание для показа игроку: броски остаются кнопками {@code {@roll ...}}. Требования и
     * стартовое снаряжение идут через {@link #description(String)} — там кнопка не нужна.
     */
    private String displayDescription(String markup) {
        String text = markupConverter.toTextKeepingRolls(markup);
        return StringUtils.hasText(text) ? text : null;
    }


    /** Ключ класса: как в {@code spell.classKeys} — транслит/slug английского имени, иначе из url. */
    private String classKey(CharacterClass characterClass) {
        String english = characterClass.getEnglish();
        if (StringUtils.hasText(english)) {
            return SlugifyUtil.getSlug(english);
        }
        return slug(characterClass.getUrl());
    }

    private String subclassKey(CharacterClass subclass) {
        String english = subclass.getEnglish();
        if (StringUtils.hasText(english)) {
            return SlugifyUtil.getSlug(english);
        }
        return slug(subclass.getUrl());
    }

    private String featureKey(ClassFeature feature) {
        if (isEpicBoon(feature)) {
            return EPIC_BOON_KEY;
        }
        if (StringUtils.hasText(feature.getKey())) {
            return feature.getKey();
        }
        return StringUtils.hasText(feature.getName()) ? SlugifyUtil.getSlug(feature.getName()) : "feature";
    }

    /**
     * Эпический дар ли это умение последних уровней.
     *
     * <p>Своего признака у него в модели нет, а ключ приходит слагом русского названия
     * ({@code epiceskaa-certa}) — потребитель по такому ключу эпический дар не узнаёт и не
     * предлагает игроку выбор на 19 уровне. Отсюда и отбор по названию: он ограничен
     * уровнем, ниже которого эпического дара по правилам не бывает.</p>
     *
     * @param feature умение источника.
     * @return {@code true} — умение выгружается каноническим ключом {@link #EPIC_BOON_KEY}.
     */
    private boolean isEpicBoon(ClassFeature feature) {
        return feature.getLevel() >= EPIC_BOON_LEVEL
                && StringUtils.hasText(feature.getName())
                && EPIC_BOON_NAMES.contains(feature.getName().trim().toLowerCase(Locale.ROOT));
    }

    private String optionKey(ClassFeatureOption option) {
        if (StringUtils.hasText(option.getKey())) {
            return option.getKey();
        }
        String name = optionName(option.getName());
        return StringUtils.hasText(name) ? SlugifyUtil.getSlug(name) : "option";
    }

    private String optionName(Name name) {
        if (name == null) {
            return null;
        }
        return StringUtils.hasText(name.getName()) ? name.getName() : name.getEnglish();
    }

    /**
     * Английское название варианта. Отдаётся только рядом с русским: когда русского нет,
     * английское уже стоит в {@code name} ({@link #optionName(Name)}), и вторым полем оно
     * было бы тем же текстом.
     */
    private String optionNameEn(Name name) {
        if (name == null || !StringUtils.hasText(name.getName())) {
            return null;
        }
        return optional(name.getEnglish());
    }

    /**
     * Ключ колонки таблицы: заданный в источнике, иначе выведенный из подписи
     * (транслит-slug, чтобы кириллица не схлопывалась в пустоту).
     *
     * <p>Явный ключ нужен ресурсам: по нему лист хранит потраченный остаток, и перевод
     * подписи не должен обнулять счётчики на уже сохранённых листах.</p>
     */
    private String columnKey(ClassTableColumn column) {
        return CounterTableColumns.columnKey(column);
    }

    /** SNAKE_CASE имя навыка ({@code ANIMAL_HANDLING}) → camelCase slug эталона ({@code animalHandling}). */
    private String skillKey(Skill skill) {
        String[] parts = skill.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder builder = new StringBuilder(parts[0]);
        for (int i = 1; i < parts.length; i++) {
            if (!parts[i].isEmpty()) {
                builder.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
            }
        }
        return builder.toString();
    }

    private String slug(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
    }

    private String optional(String value) {
        return StringUtils.hasText(value) ? value : null;
    }
}
