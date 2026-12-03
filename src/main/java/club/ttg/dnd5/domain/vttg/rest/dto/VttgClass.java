package club.ttg.dnd5.domain.vttg.rest.dto;

import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgFeatData;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.Map;

/**
 * Класс (character class) в формате компендиума VTTG ({@code type = "class"}).
 *
 * <p>Соответствует целевому формату {@code ClassDefinition} проекта VTTG (см.
 * {@code shared/system/dnd/classTypes.ts} и образцы {@code srd/classes/*.json}):
 * самоописывающаяся запись с постоянным {@code type = "class"}, ключом {@code key},
 * базовой механикой (кость хитов, владения, заклинательство), поуровневой прогрессией
 * ({@link #levelTable}/{@link #tableColumns}), списком умений {@link #features} и
 * вложенными подклассами {@link #subclasses} (в модели TTG Club подклассы — это
 * дочерние классы, при экспорте они сворачиваются внутрь записи родителя).</p>
 *
 * <p>Часть полей эталона отсутствует в модели TTG Club и берётся из канонических карт по
 * ключу класса (см. {@code VttgClassMapper}): заклинательная характеристика и подпись
 * группы подклассов ({@link #subclassLabel}). Счётчики классовых ресурсов ({@code counters})
 * в источнике структурно не хранятся и не выгружаются.</p>
 *
 * <p>Родителя подкласса ({@code CharacterClass.parentUrl}) в записи нет: выгружаются только
 * верхнеуровневые классы, а подклассы уезжают свёрнутыми в {@link #subclasses}. Ссылку на
 * родителя ({@code parentClassKey}) потребитель заполняет сам у подклассов, заведённых в
 * мире.</p>
 */
@Builder
@Getter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class VttgClass {
    /** Канонический тип сущности для VTTG — всегда "class". */
    private String type;
    /**
     * Идентификатор записи для раскладки дельты: имя файла {@code <id>.json} (см. {@code routeEntity}
     * в VTTG {@code compendiumUpdate.ts}). Для классов совпадает с {@link #key} («по key, без суффикса»).
     */
    private String id;
    /** Слаг листа дерева разделов, в котором показывается запись — всегда "classes". */
    private String section;
    /**
     * Раздел сайта в адресе страницы-источника ({@code classes} в {@code /classes/druid-phb}).
     * По паре {@code srcSection}/{@code srcUrl} VTTG находит запись в компендиуме, когда в
     * описании кликают ссылку. {@code srcUrl} не равен {@code id}: тот собирается из
     * английского имени ({@code druid}), а слаг сайта несёт суффикс источника.
     */
    private String srcSection;
    /** Слаг страницы-источника на сайте; с {@code srcSection} составляет адрес ссылки. */
    private String srcUrl;
    /** Стабильный ключ класса (slug из английского имени, как в {@code spell.classKeys}). */
    private String key;
    private String name;
    private String nameEn;
    private String description;
    /** Ключ источника: "phb"/"dmg"/... (источник в VTTG резолвится из него). */
    private String sourceKey;
    /**
     * Признак принадлежности к SRD (по наличию {@code srdVersion}). Выводится всегда:
     * {@code isSRD === false} уводит запись в premium-пак, отсутствие/‌{@code true} — в SRD-пак.
     */
    private boolean isSRD;

    /** Кость хитов (6/8/10/12). */
    private Integer hitDie;
    /**
     * Основные характеристики класса (slug'и: "strength"/…): что он повышает в первую
     * очередь и по чему считаются требования мультиклассирования. Опускается, когда в
     * источнике не заполнено.
     */
    private List<String> primaryAbilities;
    /**
     * Как читать список {@link #primaryAbilities}: {@code "and"} («Сила И Телосложение»)
     * либо {@code "or"} («Сила ИЛИ Ловкость»). Выводится только у списка из двух и более
     * характеристик: у одной разделителю нечего разделять.
     */
    private String primaryAbilitiesDelimiter;
    /** Владения доспехами (slug'и: "light"/"medium"/"heavy"/"shield"); пустой список при отсутствии. */
    private List<String> armorProficiencies;
    /**
     * Уточнение владения доспехами свободным текстом («только щиты»): категориями
     * выразимо не всё, и в источнике у владения есть такая приписка. Опускается, когда
     * её не заполнили.
     */
    private String armorProficienciesCustom;
    /**
     * Владения оружием: категории ({@code "simple"}/{@code "martial"}/…) и владения по
     * свойству ключом {@code "<группа>:<свойство>"} — {@code "martial:finesse"} значит
     * «воинское оружие со свойством Фехтовальное». Группа — {@code simple}/{@code martial},
     * свойство — тот же ключ, что в свойствах оружия у предметов. Несколько ключей по
     * свойству объединяются через ИЛИ. Пустой список при отсутствии.
     */
    private List<String> weaponProficiencies;
    /** Уточнение владения оружием свободным текстом; см. {@link #armorProficienciesCustom}. */
    private String weaponProficienciesCustom;
    /** Владения инструментами (свободный текст источника одной строкой); пустой список при отсутствии. */
    private List<String> toolProficiencies;
    /** Спасброски (slug'и характеристик: "strength"/…); пустой список при отсутствии. */
    private List<String> savingThrowProficiencies;
    /** Выбор навыков класса. */
    private SkillChoices skillChoices;
    /** Стартовое снаряжение вариантами выбора; опускается, если в источнике пусто. */
    private List<StartingEquipment> startingEquipment;

    /**
     * Конфигурация заклинательства ({@code null} — не заклинатель). Поле выводится всегда
     * (в т.ч. {@code null}), как в эталонных {@code srd/classes/*.json}.
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    private Spellcasting spellcasting;

    /** Уровень выбора подкласса. */
    private Integer subclassLevel;
    /** Подпись группы подклассов («Воинский архетип», «Магическая традиция»). */
    private String subclassLabel;
    /** Подклассы (дочерние классы источника); пустой список при отсутствии. */
    private List<Subclass> subclasses;

    /** Умения класса (все уровни); пустой список при отсутствии. */
    private List<Feature> features;
    /**
     * Таблица прогрессии (уровни 1–20). Каждая запись — {@code Map} с фиксированными полями
     * {@code level}/{@code proficiencyBonus}/{@code featureKeys} и динамическими колонками из
     * {@link #tableColumns} ({@code columnKey → value}).
     */
    private List<Map<String, Object>> levelTable;
    /** Описание дополнительных колонок таблицы; опускается, если их нет. */
    private List<TableColumn> tableColumns;
    /** Владения при взятии класса мультиклассом; опускается, если в источнике не задано. */
    private MulticlassProficiencies multiclassProficiencies;

    /**
     * Активные эффекты класса в вокабуляре VTTG. Отдаются без преобразования — так же, как
     * у черты ({@code VttgFeat.activeEffects}). Опускаются, когда эффектов нет.
     */
    private List<ActiveEffect> activeEffects;

    /**
     * Дары самого класса тем же блоком, что у черты и предыстории.
     *
     * <p>Одна форма на всех, кто что-то выдаёт листу: у потребителя дары черты,
     * предыстории и класса применяет один и тот же код, и вторая форма для того же смысла
     * означала бы второй разбор. Опускается, когда выдавать нечего.</p>
     */
    private VttgFeatData featData;

    /**
     * Счётчики классовых ресурсов: ярость, очки чародейства, кости превосходства.
     *
     * <p>Основной источник — ресурсы механики записи и её умений
     * ({@code mechanics.counters}): там у ресурса есть и формула максимума, и ступени по
     * уровням, и нижняя граница максимума. К ним добавляются колонки таблицы прогрессии,
     * у которых задано восстановление ({@code ClassTableColumn.resourceRecovery}), — так
     * ресурсы записывали раньше, и классы, которые ещё не переписаны, ими и живут.
     * Колонки без восстановления остаются обычными колонками таблицы и в счётчики не
     * идут.</p>
     */
    private List<Counter> counters;

    /** Явный геттер: без него Jackson сериализует boolean-{@code isSRD} как ключ «SRD» (как в {@code VttgSpell}). */
    @JsonProperty("isSRD")
    public boolean isSRD() {
        return isSRD;
    }

    /** Выбор навыков: сколько ({@code count}) и из какого списка ({@code from}, slug'и навыков). */
    public record SkillChoices(int count, List<String> from) {
    }

    /**
     * Вариант стартового снаряжения: ключ («А»/«Б»/…), человекочитаемое описание и позиции.
     *
     * <p>Описание и позиции идут вместе: строка нужна для чтения (в ней живые ссылки на
     * карточки), позиции — чтобы мастер настройки положил предметы в инвентарь сам.
     * У вариантов, заданных в источнике свободным текстом, позиций нет.</p>
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StartingEquipment(String key, String description,
                                    List<VttgEquipmentItem> items, Integer coins, String coin) {

        /** Вариант из свободного текста: позиций и монет у него нет. */
        public StartingEquipment(String key, String description) {
            this(key, description, null, null, null);
        }
    }

    /** Заклинательство: тип ("full"/"half"/"third"/"pact"), характеристика и стартовый уровень. */
    public record Spellcasting(String type, String ability, Integer startLevel) {
    }

    /** Колонка таблицы прогрессии: ключ значения, подпись и (опционально) под-колонки. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TableColumn(String key, String label, List<TableColumn> children) {
    }

    /**
     * Умение класса/подкласса: стабильный {@code key}, {@code name}, текст {@code description},
     * уровень получения {@code level}, ключ подкласса {@code subclassKey} (для умений подкласса)
     * и варианты выбора {@code choices} (напр. боевые стили). Пустые поля опускаются.
     *
     * <p>Три флага описывают, что мастер повышения уровня должен спросить у игрока на
     * уровне этого умения: {@code abilityImprovement} — повышение характеристик,
     * {@code fightingStyleChoice} — выбор боевого стиля, {@code skillChoice} — выбор
     * владения навыками. Без них потребитель угадывает ASI по виду ключа
     * ({@code asi-4}), и на переведённых или самописных классах шаг молча пропадает.
     * Флаги выводятся только когда взведены — у обычного умения полей нет.</p>
     *
     * <p>Выданные заклинания разложены по уровню КЛАССА, на котором они открываются:
     * {@code grantedSpells} — с уровнем самого умения, {@code grantedSpellsByLevel} —
     * позже («Заклинания домена»: 3, 5, 7 и 9 уровни). Отметки подготовки и
     * характеристика лежат в {@code featData} ({@code grantedSpellsAlwaysPrepared} и
     * ссылки {@code grantedSpells}). Списки классов целиком ({@code grantedClassSpells})
     * выведены полем умения, а не блоком даров: потребитель, который про них не знает,
     * иначе положил бы на лист весь список класса без спроса.</p>
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Feature(String key, String name, String description, Integer level,
                          String subclassKey, List<Choice> choices, ChoiceConfig choiceConfig,
                          Boolean abilityImprovement, Boolean fightingStyleChoice,
                          SkillChoices skillChoice, Boolean isInformationalOnly,
                          List<String> grantedSpells, Map<String, List<String>> grantedSpellsByLevel,
                          List<VttgFeatData.GrantedClassSpells> grantedClassSpells,
                          List<ActiveEffect> activeEffects, VttgFeatData featData) {

        /**
         * Умение без собственных флагов: развороты {@code scaling} и записи, у которых в
         * источнике ничего не отмечено.
         */
        public Feature(String key, String name, String description, Integer level,
                       String subclassKey, List<Choice> choices) {
            this(key, name, description, level, subclassKey, choices, null,
                    null, null, null, null, null, null, null, null, null);
        }
    }

    /**
     * Вариант выбора в рамках умения (боевой стиль, манёвр): {@code key}, {@code name},
     * английское {@code nameEn}, {@code description} и уровень класса {@code requiredLevel},
     * с которого вариант доступен ({@code null} — доступен сразу).
     *
     * <p>{@code additional} — короткая подпись рядом с названием («1 круг»), а
     * {@code prerequisite} — требования к варианту живой фразой («7 уровень, заклинание
     * „Вызов страха“»). Требования отдаются текстом, а не разбором: у воззваний колдуна
     * они поминают заклинания, умения и уровень разом, и проверить их листом нечем —
     * игрок читает их глазами.</p>
     *
     * <p>{@code repeatable} — вариант берут повторно: на следующей ступени выбора он
     * снова в списке, хотя игрок его уже брал (у мастера боевых искусств так устроены
     * не все манёвры, а у изобретателя — часть инфузий). {@code hideInSubclasses} —
     * вариант не показывается на странице подкласса. Флаги выводятся, только когда
     * взведены: у обычного варианта полей нет, и потребитель, который их не читает,
     * ведёт себя как прежде — вариант выбирают один раз и показывают везде.</p>
     *
     * <p>{@code featData} и {@code activeEffects} — то, что вариант даёт листу, когда его
     * выбрали: владения, модификаторы, ресурсы, заклинания, выборы игрока. Той же моделью,
     * что у умения ({@link Feature#featData()}), но, в отличие от умения, ресурсы и
     * заклинания лежат ВНУТРИ блока: у умения они выведены полями записи
     * ({@link Feature#grantedSpells()}, {@link VttgClass#counters}), а дары варианта
     * действуют, только пока он выбран, и в общих полях класса им места нет.</p>
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Choice(String key, String name, String nameEn, String description,
                         String additional, String prerequisite, Integer requiredLevel,
                         Boolean hideInSubclasses, Boolean repeatable,
                         List<ActiveEffect> activeEffects, VttgFeatData featData) {

        /** Вариант без собственных даров: справочная строка списка. */
        public Choice(String key, String name, String nameEn, String description,
                      String additional, String prerequisite, Integer requiredLevel,
                      Boolean hideInSubclasses, Boolean repeatable) {
            this(key, name, nameEn, description, additional, prerequisite, requiredLevel,
                    hideInSubclasses, repeatable, null, null);
        }
    }

    /**
     * Настройка выбора из {@link Feature#choices()}: сколько вариантов берут и как это
     * число растёт по уровням класса.
     *
     * <p>Поле есть только у умения, список вариантов которого выбираемый. Без него
     * {@code choices} остаются справкой — так выгружались все варианты до появления
     * настройки, и потребитель, который её не читает, ведёт себя как прежде.</p>
     *
     * @param label       подпись выбора («Таинственные воззвания»)
     * @param count       сколько вариантов выбирают на уровне получения умения
     * @param progression сколько выбрано ВСЕГО к уровню: ключ — уровень класса строкой,
     *                    значение — итог, а не прибавка (как у {@link Counter#progression()})
     * @param replacement когда на новом уровне можно заменить ОДИН ранее выбранный вариант
     *                    на другой доступный: {@code every-level} — на любом уровне класса
     *                    (воззвания колдуна), {@code choice-levels} — только на уровнях, где у
     *                    выбора есть ступень: уровень получения умения или ключ
     *                    {@code progression} (манёвры 2014); {@code null} — замены нет
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ChoiceConfig(String label, Integer count, Map<String, Integer> progression,
                               String replacement) {
    }

    /**
     * Счётчик классового ресурса.
     *
     * @param key         стабильный ключ (он же ключ колонки таблицы)
     * @param name        подпись счётчика на листе
     * @param startLevel  уровень, с которого счётчик появляется
     * @param recovery    когда восстанавливается: {@code short}, {@code long} либо
     *                    {@code short-one} (один заряд коротким, все — продолжительным)
     * @param progression максимум по уровням: ключ — уровень строкой, значение — число
     * @param min         нижняя граница максимума: ниже неё формула не опускает; {@code null} — её нет
     * @param subclassKey ключ подкласса, если счётчик принадлежит ему; иначе {@code null}
     * @param shortRest   что возвращает короткий отдых; {@code null} — у ресурса из колонки
     *                    таблицы, он описан только {@code recovery}
     * @param longRest    что возвращает продолжительный отдых; {@code null} — как у {@code shortRest}
     * @param featureKey  ключ умения, механикой которого заведён ресурс; {@code null} — ресурс
     *                    самой записи или колонки таблицы. Ресурс умения лежит в счётчиках класса
     *                    (только там известен уровень класса для ступеней), и без этого ключа
     *                    потребитель не может вернуть его в умение: в мастерской «Бардовское
     *                    вдохновение» оказывалось ресурсом класса, а само умение — пустым
     * @param startsEmpty ресурс появляется на листе пустым (0 из максимума): его набирают
     *                    действием, а не отдыхом; {@code null} — появляется полным, как и ресурс
     *                    из колонки таблицы
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Counter(String key, String name, String shortName, int startLevel, String recovery,
                          Map<String, Integer> progression, String formula, Integer min, String subclassKey,
                          String featureKey, VttgFeatData.RestRule shortRest, VttgFeatData.RestRule longRest,
                          Boolean startsEmpty) {
    }

    /**
     * Подкласс: собственные {@code key}/{@code name}/{@code nameEn}/{@code description},
     * уровень открытия {@code unlockLevel}, умения {@code features} (с проставленным
     * {@code subclassKey}) и, для подклассов с собственной магией/прогрессией,
     * {@code spellcasting}/{@code levelTable}/{@code tableColumns}.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Builder
    @Getter
    public static class Subclass {
        private String key;
        private String name;
        private String nameEn;
        private String description;
        private Integer unlockLevel;
        private String sourceKey;
        private Spellcasting spellcasting;
        private List<Feature> features;
        private List<Map<String, Object>> levelTable;
        private List<TableColumn> tableColumns;
        private List<ActiveEffect> activeEffects;
        private VttgFeatData featData;
    }

    /**
     * Владения мультикласса: доспехи, оружие, инструменты и число выбираемых навыков.
     * У доспехов и оружия — та же приписка свободным текстом, что и у стартовых владений.
     * {@code weapons} — в том же формате, что {@link VttgClass#weaponProficiencies} (включая
     * ключи {@code "martial:finesse"}).
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MulticlassProficiencies(List<String> armor, String armorCustom,
                                          List<String> weapons, String weaponsCustom,
                                          List<String> tools, int skillChoices) {
    }
}
