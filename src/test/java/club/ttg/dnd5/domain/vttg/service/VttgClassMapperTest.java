package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.feat.repository.FeatRepository;
import club.ttg.dnd5.domain.character_class.model.ArmorProficiency;
import club.ttg.dnd5.domain.character_class.model.CasterType;
import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.character_class.model.ClassFeature;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureOption;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureOptionReplacement;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureOptionsChoice;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureScaling;
import club.ttg.dnd5.domain.character_class.model.ClassTableColumn;
import club.ttg.dnd5.domain.character_class.model.ClassResourceRecovery;
import club.ttg.dnd5.domain.character_class.model.ClassTableColumnPurpose;
import club.ttg.dnd5.domain.character_class.model.ClassTableItem;
import club.ttg.dnd5.domain.character_class.model.MulticlassProficiency;
import club.ttg.dnd5.domain.character_class.model.mechanics.ClassMechanics;
import club.ttg.dnd5.domain.common.dictionary.Ability;
import club.ttg.dnd5.domain.common.dictionary.ArmorCategory;
import club.ttg.dnd5.domain.common.dictionary.Coin;
import club.ttg.dnd5.domain.common.dictionary.Delimiter;
import club.ttg.dnd5.domain.common.dictionary.Dice;
import club.ttg.dnd5.domain.common.dictionary.Skill;
import club.ttg.dnd5.domain.common.dictionary.WeaponCategory;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.model.EntityRef;
import club.ttg.dnd5.domain.common.model.EquipmentItem;
import club.ttg.dnd5.domain.common.model.EquipmentOption;
import club.ttg.dnd5.domain.common.dictionary.Language;
import club.ttg.dnd5.domain.common.model.mechanics.ChoiceOption;
import club.ttg.dnd5.domain.common.model.mechanics.ChoiceType;
import club.ttg.dnd5.domain.common.model.mechanics.ClassSpellListGrant;
import club.ttg.dnd5.domain.common.model.mechanics.GrantedSpellRef;
import club.ttg.dnd5.domain.common.model.mechanics.MechanicChoice;
import club.ttg.dnd5.domain.common.model.mechanics.SpellFilter;
import club.ttg.dnd5.domain.common.model.mechanics.ProficiencyGrant;
import club.ttg.dnd5.domain.common.model.mechanics.ChoiceScaling;
import club.ttg.dnd5.domain.common.model.mechanics.CounterRestMode;
import club.ttg.dnd5.domain.common.model.mechanics.CounterRestRule;
import club.ttg.dnd5.domain.common.model.mechanics.CounterScaling;
import club.ttg.dnd5.domain.common.model.mechanics.ResourceCounter;
import club.ttg.dnd5.domain.common.model.mechanics.ResourceRecovery;
import club.ttg.dnd5.domain.common.model.mechanics.SpellGrant;
import club.ttg.dnd5.domain.common.model.mechanics.SpellListExpansion;
import club.ttg.dnd5.domain.common.model.mechanics.SpellListGroup;
import club.ttg.dnd5.domain.common.rest.dto.Name;
import club.ttg.dnd5.domain.character_class.model.SkillProficiency;
import club.ttg.dnd5.domain.character_class.model.WeaponProficiency;
import club.ttg.dnd5.domain.character_class.model.WeaponPropertyFilter;
import club.ttg.dnd5.domain.common.dictionary.WeaponGroup;
import club.ttg.dnd5.domain.item.model.weapon.Property;
import club.ttg.dnd5.domain.source.model.Source;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import club.ttg.dnd5.domain.spell.repository.SpellRepository;
import club.ttg.dnd5.domain.item.repository.ItemNameRef;
import club.ttg.dnd5.domain.item.repository.ItemRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VttgClassMapperTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final VttgMarkupConverter markupConverter = new VttgMarkupConverter(objectMapper);
    private final VttgClassMapper mapper = new VttgClassMapper(markupConverter,
            new VttgEquipmentMapper(markupConverter, mock(ItemRepository.class)),
            new VttgFeatMechanicsMapper(markupConverter, mock(SpellRepository.class),
                    mock(FeatRepository.class)));

    /** «Воин» — базовая механика, владения, развёртка scaling в умения, таблица и вложенный подкласс. */
    @Test
    void mapsFighterToVttgFormat() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        fighter.setHitDice(Dice.d10);
        fighter.setArmorProficiency(new ArmorProficiency(Set.of(ArmorCategory.LIGHT, ArmorCategory.HEAVY), null));
        fighter.setWeaponProficiency(
                new WeaponProficiency(Set.of(WeaponCategory.SIMPLE_MELEE, WeaponCategory.MATERIAL_MELEE), null));
        fighter.setPrimaryCharacteristics(Set.of(Ability.STRENGTH));
        fighter.setDelimiterPrimary(Delimiter.OR);
        fighter.setSavingThrows(Set.of(Ability.STRENGTH, Ability.CONSTITUTION));
        fighter.setSkillProficiency(new SkillProficiency(2, List.of(Skill.ATHLETICS, Skill.ANIMAL_HANDLING)));
        fighter.setCasterType(CasterType.NONE);

        ClassFeature secondWind = feature("second-wind", 1, "Второе дыхание", "Восстановите хиты.");
        secondWind.setScaling(List.of(scaling(4, "Второе дыхание (3)", "Три использования.")));
        ClassFeature actionSurge = feature("action-surge", 2, "Всплеск действий", "Дополнительное действие.");
        fighter.setFeatures(List.of(secondWind, actionSurge));
        fighter.setTable(List.of(new ClassTableColumn("Второе дыхание",
                List.of(new ClassTableItem(1, "2"), new ClassTableItem(4, "3")))));

        CharacterClass champion = baseClass("champion", "Чемпион", "Champion");
        champion.setFeatures(List.of(feature("improved-critical", 3, "Улучшенный критический удар", "Крит на 19.")));
        fighter.setSubclasses(List.of(champion));

        JsonNode json = json(fighter);
        assertEquals("class", json.get("type").asText());
        assertEquals("classes", json.get("section").asText());
        // id обязателен для раскладки дельты (routeEntity: <id>.json) и равен key.
        assertEquals("fighter", json.get("id").asText());
        assertEquals("fighter", json.get("key").asText());
        assertEquals("Fighter", json.get("nameEn").asText());
        assertEquals("phb", json.get("sourceKey").asText());
        // isSRD выводится всегда, ключ именно "isSRD"; контент помечается SRD (→ SRD-пак).
        assertTrue(json.has("isSRD"));
        assertTrue(json.get("isSRD").asBoolean());
        assertEquals(10, json.get("hitDie").asInt());

        assertEquals("[\"strength\"]", json.get("primaryAbilities").toString());
        // Характеристика одна — разделителю нечего разделять, и в записи его нет.
        assertFalse(json.has("primaryAbilitiesDelimiter"));

        assertEquals("[\"constitution\",\"strength\"]", sortedInsensitive(json.get("savingThrowProficiencies")));
        assertEquals("[\"animalHandling\",\"athletics\"]", sortedInsensitive(json.get("skillChoices").get("from")));
        assertEquals(2, json.get("skillChoices").get("count").asInt());
        assertTrue(json.get("weaponProficiencies").toString().contains("simple"));
        assertTrue(json.get("weaponProficiencies").toString().contains("martial"));

        // Воин — не заклинатель: spellcasting выводится как null.
        assertTrue(json.get("spellcasting").isNull());
        assertEquals("Воинский архетип", json.get("subclassLabel").asText());
        assertEquals(3, json.get("subclassLevel").asInt());

        // scaling развернулся в отдельное умение «second-wind-4» на 4 уровне.
        List<String> featureKeys = json.get("features").findValuesAsText("key");
        assertTrue(featureKeys.contains("second-wind"));
        assertTrue(featureKeys.contains("second-wind-4"));
        assertTrue(featureKeys.contains("action-surge"));

        // Таблица: 20 строк, бонус мастерства и featureKeys уровня, динамическая колонка.
        JsonNode levelTable = json.get("levelTable");
        assertEquals(20, levelTable.size());
        JsonNode level1 = levelTable.get(0);
        assertEquals(1, level1.get("level").asInt());
        assertEquals(2, level1.get("proficiencyBonus").asInt());
        assertEquals(6, levelTable.get(19).get("proficiencyBonus").asInt());
        assertTrue(level1.get("featureKeys").toString().contains("second-wind"));
        assertEquals(3, levelTable.get(4).get("proficiencyBonus").asInt()); // уровень 5 → бонус мастерства 3
        assertEquals("2", level1.get(columnKey(json)).asText());

        // Подкласс вложен, умения несут subclassKey.
        assertEquals(1, json.get("subclasses").size());
        JsonNode champ = json.get("subclasses").get(0);
        assertEquals("champion", champ.get("key").asText());
        assertEquals(3, champ.get("unlockLevel").asInt());
        assertEquals("champion", champ.get("features").get(0).get("subclassKey").asText());
    }

    /** «Волшебник» — полный заклинатель: spellcasting = {full, intelligence, 1}; варианты умения → choices. */
    @Test
    void mapsCasterSpellcastingAndChoices() {
        CharacterClass wizard = baseClass("wizard", "Волшебник", "Wizard");
        wizard.setHitDice(Dice.d6);
        wizard.setCasterType(CasterType.FULL);

        ClassFeature style = feature("arcane-tradition", 3, "Магическая традиция", "Выберите традицию.");
        ClassFeatureOption option = new ClassFeatureOption();
        option.setKey("evocation");
        Name name = new Name();
        name.setName("Воплощение");
        option.setName(name);
        option.setDescription("Разрушительная магия.");
        style.setOptions(List.of(option));
        wizard.setFeatures(List.of(style));

        JsonNode json = json(wizard);
        assertEquals(6, json.get("hitDie").asInt());
        JsonNode spellcasting = json.get("spellcasting");
        assertFalse(spellcasting.isNull());
        assertEquals("full", spellcasting.get("type").asText());
        assertEquals("intelligence", spellcasting.get("ability").asText());
        assertEquals(1, spellcasting.get("startLevel").asInt());

        JsonNode choices = json.get("features").get(0).get("choices");
        assertEquals(1, choices.size());
        assertEquals("evocation", choices.get(0).get("key").asText());
        assertEquals("Воплощение", choices.get(0).get("name").asText());
    }

    /**
     * Выбираемый список вариантов: настройка выбора уходит в {@code choiceConfig}, а
     * описание самого варианта — английское название, подсказка, требования, уровень
     * доступа, повторяемость и скрытие в подклассе — в сам вариант. Справочный список
     * настройки не получает.
     */
    @Test
    void mapsSelectableFeatureOptions() {
        CharacterClass warlock = baseClass("warlock", "Колдун", "Warlock");
        warlock.setCasterType(CasterType.PACT);

        ClassFeature invocations = feature("eldritch-invocations", 1,
                "Таинственные воззвания", "Выберите воззвания.");
        invocations.setOptionsName("Таинственные воззвания");

        ClassFeatureOption blast = new ClassFeatureOption();
        blast.setKey("agonizing_blast");
        Name blastName = new Name();
        blastName.setName("Мучительная кара");
        blastName.setEnglish("Agonizing Blast");
        blast.setName(blastName);
        blast.setAdditional("Мистический взрыв");
        blast.setPrerequisite("Заклинание «Мистический взрыв»");
        blast.setRequiredClassLevel(5);
        blast.setHideInSubclasses(true);
        blast.setRepeatable(true);
        invocations.setOptions(List.of(blast));

        ClassFeatureOptionsChoice choice = new ClassFeatureOptionsChoice();
        choice.setCount(1);
        choice.setScaling(List.of(new ChoiceScaling(1, 1), new ChoiceScaling(2, 3)));
        invocations.setOptionsChoice(choice);
        warlock.setFeatures(List.of(invocations));

        JsonNode feature = json(warlock).get("features").get(0);
        JsonNode option = feature.get("choices").get(0);
        assertEquals("Agonizing Blast", option.get("nameEn").asText());
        assertEquals("Мистический взрыв", option.get("additional").asText());
        assertEquals("Заклинание «Мистический взрыв»", option.get("prerequisite").asText());
        assertEquals(5, option.get("requiredLevel").asInt());
        assertTrue(option.get("hideInSubclasses").asBoolean());
        assertTrue(option.get("repeatable").asBoolean());

        JsonNode config = feature.get("choiceConfig");
        assertEquals("Таинственные воззвания", config.get("label").asText());
        assertEquals(1, config.get("count").asInt());
        assertEquals(1, config.get("progression").get("1").asInt());
        assertEquals(3, config.get("progression").get("2").asInt());
        // Без правила замены поля нет: потребитель замену не предлагает
        assertNull(config.get("replacement"));
    }

    /** Правило замены выбранного варианта выгружается словарём VTTG в обоих значениях. */
    @Test
    void exportsChoiceReplacement() {
        assertEquals("every-level", exportedReplacement(ClassFeatureOptionReplacement.EVERY_LEVEL));
        assertEquals("choice-levels", exportedReplacement(ClassFeatureOptionReplacement.CHOICE_LEVELS));
    }

    private String exportedReplacement(ClassFeatureOptionReplacement replacement) {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        ClassFeature superiority = feature("combat-superiority", 3, "Превосходство в бою", "Выберите манёвры.");
        ClassFeatureOption option = new ClassFeatureOption();
        option.setKey("trip-attack");
        superiority.setOptions(List.of(option));
        ClassFeatureOptionsChoice choice = new ClassFeatureOptionsChoice();
        choice.setCount(3);
        choice.setReplacement(replacement);
        superiority.setOptionsChoice(choice);
        fighter.setFeatures(List.of(superiority));

        return json(fighter).get("features").get(0).get("choiceConfig").get("replacement").asText();
    }

    /** Справочный список вариантов остаётся справкой: настройки выбора у него нет. */
    @Test
    void skipsChoiceConfigForInformationalOptions() {
        CharacterClass wizard = baseClass("wizard", "Волшебник", "Wizard");

        ClassFeature tradition = feature("arcane-tradition", 3, "Магическая традиция", "Выберите традицию.");
        ClassFeatureOption option = new ClassFeatureOption();
        option.setKey("evocation");
        tradition.setOptions(List.of(option));
        wizard.setFeatures(List.of(tradition));

        JsonNode feature = json(wizard).get("features").get(0);
        assertNull(feature.get("choiceConfig"));
        assertNull(feature.get("choices").get(0).get("requiredLevel"));
        // Незаполненные поля варианта в выгрузке опускаются, а не приезжают пустыми
        assertNull(feature.get("choices").get(0).get("nameEn"));
        assertNull(feature.get("choices").get(0).get("additional"));
        assertNull(feature.get("choices").get(0).get("prerequisite"));
        // Обычный вариант берут один раз и показывают везде: флагов у него нет
        assertNull(feature.get("choices").get(0).get("hideInSubclasses"));
        assertNull(feature.get("choices").get(0).get("repeatable"));
    }

    /** isSRD выводится из srdVersion: свой (homebrew) класс без версии SRD → isSRD=false (→ premium-пак). */
    @Test
    void homebrewClassWithoutSrdVersionIsNotSrd() {
        CharacterClass homebrew = baseClass("blood-hunter", "Охотник на нечисть", "Blood Hunter");
        homebrew.setSrdVersion(null);

        assertFalse(json(homebrew).get("isSRD").asBoolean());
    }

    private String columnKey(JsonNode json) {
        // Ключ единственной динамической колонки таблицы (транслит «Второе дыхание»).
        JsonNode columns = json.get("tableColumns");
        return columns.get(0).get("key").asText();
    }

    /**
     * Идентичность страницы-источника: {@code id}/{@code key} собираются из английского имени,
     * поэтому адрес страницы из них не выводится — его отдаём отдельно.
     */
    @Test
    void exportsSourcePageIdentity() {
        JsonNode json = json(baseClass("druid-phb", "Друид", "Druid"));

        assertEquals("classes", json.get("srcSection").asText());
        assertEquals("druid-phb", json.get("srcUrl").asText());
        assertEquals("druid", json.get("id").asText());
        assertEquals("druid", json.get("key").asText());
    }

    private JsonNode json(CharacterClass characterClass) {
        return objectMapper.valueToTree(mapper.toVttg(characterClass));
    }

    /** Значения JSON-массива, отсортированные и обёрнутые в кавычки — для стабильного сравнения множеств. */
    private String sortedInsensitive(JsonNode array) {
        List<String> items = new java.util.ArrayList<>();
        array.forEach(node -> items.add(node.asText()));
        items.sort(String::compareTo);
        return items.stream().map(value -> "\"" + value + "\"")
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    /**
     * Структурированное снаряжение — основной источник: варианты получают метки «А», «Б»,
     * а предметы уезжают ссылками на карточки сайта.
     */
    @Test
    void mapsStructuredStartingEquipment() {
        CharacterClass characterClass = baseClass("fighter", "Воин", "Fighter");
        characterClass.setEquipment("Свободный текст, который не должен победить структуру");
        characterClass.setStartingEquipment(List.of(
                new EquipmentOption(List.of(
                        new EquipmentItem("chain-mail", "Кольчуга", null, null),
                        new EquipmentItem("javelin", "Метательное копьё", 8, null)
                ), 4, Coin.GC),
                new EquipmentOption(List.of(), 155, Coin.GC)
        ));

        JsonNode options = json(characterClass).get("startingEquipment");
        assertEquals(2, options.size());
        assertEquals("А", options.get(0).get("key").asText());
        assertEquals(
                "[Кольчуга](https://ttg.club/items/chain-mail), "
                        + "8 [Метательное копьё](https://ttg.club/items/javelin), 4 зм",
                options.get(0).get("description").asText()
        );
        assertEquals("Б", options.get(1).get("key").asText());
        assertEquals("155 зм", options.get(1).get("description").asText());
    }

    /**
     * Форма сайта пишет в снаряжение только ссылку на предмет, без снимка названия:
     * название подставляется из справочника, а позиция без карточки остаётся уточнением.
     * Раньше такие позиции выпадали из выгрузки и от варианта оставались одни монеты.
     */
    @Test
    void resolvesEquipmentNamesFromCatalogWhenSnapshotIsEmpty() {
        ItemRepository itemRepository = mock(ItemRepository.class);
        ItemNameRef chainMail = mock(ItemNameRef.class);
        when(chainMail.getUrl()).thenReturn("chain-mail");
        when(chainMail.getName()).thenReturn("Кольчуга");
        when(itemRepository.findNamesByUrls(Set.of("chain-mail"))).thenReturn(List.of(chainMail));
        VttgClassMapper resolvingMapper = new VttgClassMapper(markupConverter,
                new VttgEquipmentMapper(markupConverter, itemRepository),
                new VttgFeatMechanicsMapper(markupConverter, mock(SpellRepository.class),
                    mock(FeatRepository.class)));

        CharacterClass characterClass = baseClass("fighter", "Воин", "Fighter");
        characterClass.setStartingEquipment(List.of(
                new EquipmentOption(List.of(
                        new EquipmentItem("chain-mail", null, 1, null),
                        new EquipmentItem(null, null, 1, "музыкальный инструмент")
                ), 4, Coin.GC)
        ));

        JsonNode option = objectMapper.valueToTree(resolvingMapper.toVttg(characterClass))
                .get("startingEquipment").get(0);
        assertEquals(
                "[Кольчуга](https://ttg.club/items/chain-mail), музыкальный инструмент, 4 зм",
                option.get("description").asText()
        );
        JsonNode items = option.get("items");
        assertEquals(1, items.size());
        assertEquals("chain-mail", items.get(0).get("url").asText());
        assertEquals("Кольчуга", items.get(0).get("name").asText());
    }

    /** Без структуры остаётся легаси-текст одним вариантом — с разобранной разметкой. */
    @Test
    void fallsBackToLegacyEquipmentText() {
        CharacterClass characterClass = baseClass("fighter", "Воин", "Fighter");
        characterClass.setEquipment("{@item Кольчуга|url:chain-mail} и 4 зм");

        JsonNode options = json(characterClass).get("startingEquipment");
        assertEquals(1, options.size());
        assertEquals("А", options.get(0).get("key").asText());
        assertEquals(
                "[Кольчуга](https://ttg.club/items/chain-mail) и 4 зм",
                options.get(0).get("description").asText()
        );
    }


    /**
     * Заклинательная конфигурация берётся из записи, а не из карты канонических классов:
     * у самописного класса в карте его нет, и до появления полей вся конфигурация молча
     * пропадала.
     */
    @Test
    void takesSpellcastingFromRecord() {
        CharacterClass homebrew = baseClass("mystic", "Мистик", "Mystic");
        homebrew.setCasterType(CasterType.HALF);
        homebrew.setSpellcastingAbility(Ability.INTELLIGENCE);
        homebrew.setSpellcastingStartLevel(3);
        homebrew.setSubclassLabel("Мистический орден");
        homebrew.setSubclassLevel(2);

        JsonNode json = json(homebrew);
        assertEquals("half", json.get("spellcasting").get("type").asText());
        assertEquals("intelligence", json.get("spellcasting").get("ability").asText());
        assertEquals(3, json.get("spellcasting").get("startLevel").asInt());
        assertEquals("Мистический орден", json.get("subclassLabel").asText());
        assertEquals(2, json.get("subclassLevel").asInt());
    }

    /** У записи без своих полей остаётся прежнее поведение — каноническая карта по ключу. */
    @Test
    void fallsBackToCanonicalSpellcasting() {
        CharacterClass wizard = baseClass("wizard", "Волшебник", "Wizard");
        wizard.setCasterType(CasterType.FULL);

        JsonNode json = json(wizard);
        assertEquals("intelligence", json.get("spellcasting").get("ability").asText());
        assertEquals(1, json.get("spellcasting").get("startLevel").asInt());
        assertEquals("Магическая традиция", json.get("subclassLabel").asText());
    }

    /** Эффекты класса и его умений уезжают как есть — той же моделью, что у черты. */
    @Test
    void exportsActiveEffects() {
        CharacterClass barbarian = baseClass("barbarian", "Варвар", "Barbarian");
        barbarian.setActiveEffects(List.of(effect("unarmored-defense", "Защита без доспехов")));

        ClassFeature rage = feature("rage", 1, "Ярость", "Вы впадаете в ярость.");
        rage.setActiveEffects(List.of(effect("rage", "Ярость")));
        barbarian.setFeatures(List.of(rage));

        JsonNode json = json(barbarian);
        assertEquals(1, json.get("activeEffects").size());
        assertEquals("Защита без доспехов", json.get("activeEffects").get(0).get("name").asText());
        assertEquals("Ярость", json.get("features").get(0).get("activeEffects").get(0).get("name").asText());
    }

    /**
     * Скрытая атака: строки с ключами {@code sneakAttack.*} и условием из групп «||»
     * бэкенд не разбирает — сохранённые мастерской, они уезжают в выгрузку как есть.
     */
    @Test
    void exportsSneakAttackChangesAsIs() throws Exception {
        String changes = """
                [
                  {"key": "sneakAttack.damage", "mode": "add",
                   "value": "(1 + steps(@classLevel, 3, 5, 7, 9, 11, 13, 15, 17, 19))к6",
                   "condition": "weapon.property === \\"finesse\\" && roll.hasAdvantage === true || weapon.property === \\"finesse\\" && target.allyAdjacent && roll.hasDisadvantage === false || weapon.rangeType === \\"ranged\\" && roll.hasAdvantage === true || weapon.rangeType === \\"ranged\\" && target.allyAdjacent && roll.hasDisadvantage === false",
                   "priority": 20},
                  {"key": "sneakAttack.dice", "mode": "add", "value": "1", "priority": 20},
                  {"key": "damage.weapon", "mode": "add", "value": "1к6",
                   "condition": "attack.sneakAttack === true", "priority": 20}
                ]""";
        ActiveEffect sneakAttackEffect = objectMapper.readValue(
                "{\"id\": \"sneak-attack\", \"name\": \"Скрытая атака\", \"changes\": " + changes + "}",
                ActiveEffect.class);

        CharacterClass rogue = baseClass("rogue", "Плут", "Rogue");
        ClassFeature sneakAttack = feature("sneak-attack", 1, "Скрытая атака", "Раз в ход.");
        sneakAttack.setActiveEffects(List.of(sneakAttackEffect));
        rogue.setFeatures(List.of(sneakAttack));

        JsonNode exported = featureByKey(json(rogue).get("features"), "sneak-attack")
                .get("activeEffects").get(0).get("changes");
        assertEquals(objectMapper.readTree(changes), exported);
    }

    /**
     * «Хитрое действие»: флаг {@code hide.bonusAction} (засада бонусным действием)
     * бэкенд не сверяет со списком — уезжает в выгрузку как есть.
     */
    @Test
    void exportsHideAsBonusFlagAsIs() throws Exception {
        ActiveEffect cunning = objectMapper.readValue("""
                {"id": "effect-rogue-phb-cunning-action-hide", "name": "Засада бонусным действием",
                 "changes": [], "flags": ["hide.bonusAction"]}""", ActiveEffect.class);

        CharacterClass rogue = baseClass("rogue", "Плут", "Rogue");
        ClassFeature cunningAction = feature("cunning-action", 2, "Хитрое действие", "Бонусным действием.");
        cunningAction.setActiveEffects(List.of(cunning));
        rogue.setFeatures(List.of(cunningAction));

        JsonNode exported = featureByKey(json(rogue).get("features"), "cunning-action")
                .get("activeEffects").get(0).get("flags");
        assertEquals(objectMapper.readTree("[\"hide.bonusAction\"]"), exported);
    }

    /**
     * Монах: «Боевые искусства» (кость {@code upgrade}, характеристика списком,
     * составное условие, флаг {@code unarmed.bonusAction}) и «Усиленные удары»
     * (тип урона {@code "force, weapon"}) уезжают в выгрузку без единого отличия.
     */
    @Test
    void exportsUnarmedStrikeEffectsAsIs() throws Exception {
        String martialArtsEffects = """
                [{
                  "id": "monk-martial-arts",
                  "name": "Боевые искусства",
                  "description": "Безоружный удар: кость к6 → к12 по уровню монаха, лучшая из Силы и Ловкости — без доспеха и без щита. Безоружный удар бонусным действием в свой ход.",
                  "disabled": false,
                  "origin": "feature",
                  "transfer": false,
                  "duration": { "type": "permanent" },
                  "effectTarget": "self",
                  "changes": [
                    { "key": "weapon.damageDice", "mode": "upgrade",
                      "value": "1к(6 + 2 * steps(@classLevel, 5, 11, 17))",
                      "condition": "weapon.baseType === \\"unarmed-strike\\" && self.armor === \\"none\\" && self.armor === \\"noShield\\"",
                      "priority": 20 },
                    { "key": "weapon.attackAbility", "mode": "override",
                      "value": "strength, dexterity",
                      "condition": "weapon.baseType === \\"unarmed-strike\\" && self.armor === \\"none\\" && self.armor === \\"noShield\\"",
                      "priority": 20 }
                  ],
                  "flags": ["unarmed.bonusAction"]
                }]""";
        String empoweredStrikesEffects = """
                [{
                  "id": "monk-empowered-strikes",
                  "name": "Усиленные удары",
                  "description": "Безоружный удар наносит силовой урон или урон своего типа — на выбор.",
                  "disabled": false,
                  "origin": "feature",
                  "transfer": false,
                  "duration": { "type": "permanent" },
                  "effectTarget": "self",
                  "changes": [
                    { "key": "weapon.damageType", "mode": "override",
                      "value": "force, weapon",
                      "condition": "weapon.baseType === \\"unarmed-strike\\"",
                      "priority": 20 }
                  ],
                  "flags": []
                }]""";

        CharacterClass monk = baseClass("monk", "Монах", "Monk");
        ClassFeature martialArts = feature("martial-arts", 1, "Боевые искусства", "Безоружный удар.");
        martialArts.setActiveEffects(List.of(objectMapper.readValue(martialArtsEffects, ActiveEffect[].class)));
        ClassFeature empoweredStrikes = feature("empowered-strikes", 6, "Усиленные удары", "Силовой урон.");
        empoweredStrikes.setActiveEffects(
                List.of(objectMapper.readValue(empoweredStrikesEffects, ActiveEffect[].class)));
        monk.setFeatures(List.of(martialArts, empoweredStrikes));

        JsonNode features = json(monk).get("features");
        assertEquals(objectMapper.readTree(martialArtsEffects),
                featureByKey(features, "martial-arts").get("activeEffects"));
        assertEquals(objectMapper.readTree(empoweredStrikesEffects),
                featureByKey(features, "empowered-strikes").get("activeEffects"));
    }

    /**
     * Монах, этапы 5–6: «Боевые искусства» с условием эффекта о листе и оружием
     * монаха, «Шквал ударов» (применение с ценой хода и счётчиком, срок до конца
     * текущего хода, запас {@code unarmed.freeStrikes}), «Оглушающий удар»
     * (срабатывание с оплатой, спасброском {@code dcFormula} и состоянием со сроком),
     * приём «Открытой ладони» ({@code attack.flurry}) и «Рука вреда» (урон формулой)
     * у подклассов — всё уезжает в выгрузку без единого отличия.
     */
    @Test
    void exportsMonkStage56EffectsTriggersAndActivationAsIs() throws Exception {
        String martialArtsEffects = """
                [{
                  "id": "monk-martial-arts",
                  "name": "Боевые искусства",
                  "origin": "feature",
                  "effectTarget": "self",
                  "duration": { "type": "permanent" },
                  "rollCondition": "self.armor === \\"none\\" && self.armor === \\"noShield\\"",
                  "changes": [
                    { "key": "weapon.damageDice", "mode": "upgrade",
                      "value": "1к(6 + 2 * steps(@classLevel, 5, 11, 17))",
                      "condition": "weapon.baseType === \\"unarmed-strike\\" && self.armor === \\"none\\" && self.armor === \\"noShield\\"" },
                    { "key": "weapon.damageDice", "mode": "upgrade",
                      "value": "1к(6 + 2 * steps(@classLevel, 5, 11, 17))",
                      "condition": "weapon.category === \\"simple\\" && weapon.rangeType === \\"melee\\" && self.armor === \\"none\\" && self.armor === \\"noShield\\"" },
                    { "key": "weapon.attackAbility", "mode": "override",
                      "value": "strength, dexterity",
                      "condition": "weapon.category === \\"martial\\" && weapon.rangeType === \\"melee\\" && weapon.property === \\"light\\" && self.armor === \\"none\\" && self.armor === \\"noShield\\"" }
                  ],
                  "flags": ["unarmed.bonusAction"]
                }]""";
        String flurryEffects = """
                [{
                  "id": "monk-flurry-of-blows",
                  "name": "Шквал ударов",
                  "origin": "feature",
                  "effectTarget": "self",
                  "activation": { "mode": "use", "cost": "bonus", "counter": "focus" },
                  "duration": { "type": "turn", "turnAnchor": "carrier", "turnTiming": "end" },
                  "turnCurrent": true,
                  "changes": [
                    { "key": "unarmed.freeStrikes", "mode": "add", "value": "2 + steps(@classLevel, 10)" }
                  ]
                }]""";
        String stunningStrikeEffects = """
                [{
                  "id": "monk-stunning-strike",
                  "name": "Оглушающий удар",
                  "origin": "feature",
                  "triggers": [{
                    "id": "trigger_stunning_strike",
                    "event": "attackRoll",
                    "role": "attacker",
                    "recipient": "other",
                    "condition": "attack.landed === true && attack.kind === \\"melee\\"",
                    "limit": { "max": 1, "per": "turn" },
                    "pay": [{ "kind": "counter", "counter": "focus" }],
                    "save": { "ability": "constitution", "dc": 0, "dcFormula": "8 + @prof + @mod.wis" },
                    "actions": [
                      { "type": "applyCondition", "conditionKey": "stunned",
                        "duration": { "type": "turn", "value": 1 }, "on": "failed" }
                    ]
                  }]
                }]""";
        String openHandEffects = """
                [{
                  "id": "open-hand-topple",
                  "name": "Техника открытой ладони: сбить с ног",
                  "origin": "feature",
                  "triggers": [{
                    "id": "trigger_topple",
                    "event": "attackRoll",
                    "role": "attacker",
                    "recipient": "other",
                    "condition": "attack.landed === true && attack.flurry === true",
                    "save": { "ability": "dexterity", "dc": 0, "dcFormula": "8 + @prof + @mod.wis" },
                    "actions": [{ "type": "applyCondition", "conditionKey": "prone", "on": "failed" }]
                  }]
                }]""";
        String handOfHarmEffects = """
                [{
                  "id": "monk-hand-of-harm",
                  "name": "Рука вреда",
                  "origin": "feature",
                  "triggers": [{
                    "id": "trigger_hand_of_harm",
                    "event": "attackRoll",
                    "role": "attacker",
                    "recipient": "other",
                    "condition": "attack.landed === true && attack.kind === \\"unarmed\\"",
                    "limit": { "max": 1, "per": "turn" },
                    "pay": [{ "kind": "counter", "counter": "focus" }],
                    "actions": [{ "type": "damage",
                      "parts": [{ "formula": "1к(6 + 2 * steps(@classLevel, 5, 11, 17)) + @mod.wis", "type": "necrotic" }] }]
                  }]
                }]""";

        CharacterClass monk = baseClass("monk", "Монах", "Monk");
        ClassFeature martialArts = feature("martial-arts", 1, "Боевые искусства", "Безоружный удар.");
        martialArts.setActiveEffects(List.of(objectMapper.readValue(martialArtsEffects, ActiveEffect[].class)));
        ClassFeature flurry = feature("flurry-of-blows", 2, "Шквал ударов", "Два безоружных удара.");
        flurry.setActiveEffects(List.of(objectMapper.readValue(flurryEffects, ActiveEffect[].class)));
        ClassFeature stunningStrike = feature("stunning-strike", 5, "Оглушающий удар", "Ошеломить.");
        stunningStrike.setActiveEffects(
                List.of(objectMapper.readValue(stunningStrikeEffects, ActiveEffect[].class)));
        monk.setFeatures(List.of(martialArts, flurry, stunningStrike));

        CharacterClass openHand = baseClass("warrior-of-the-open-hand", "Воин открытой ладони",
                "Warrior of the Open Hand");
        ClassFeature technique = feature("open-hand-technique", 3, "Техника открытой ладони", "Приёмы.");
        technique.setActiveEffects(List.of(objectMapper.readValue(openHandEffects, ActiveEffect[].class)));
        openHand.setFeatures(List.of(technique));
        CharacterClass mercy = baseClass("warrior-of-mercy", "Воин милосердия", "Warrior of Mercy");
        ClassFeature handOfHarm = feature("hand-of-harm", 3, "Рука вреда", "Некротический урон.");
        handOfHarm.setActiveEffects(List.of(objectMapper.readValue(handOfHarmEffects, ActiveEffect[].class)));
        mercy.setFeatures(List.of(handOfHarm));
        monk.setSubclasses(List.of(openHand, mercy));

        JsonNode json = json(monk);
        JsonNode features = json.get("features");
        assertEquals(objectMapper.readTree(martialArtsEffects),
                featureByKey(features, "martial-arts").get("activeEffects"));
        assertEquals(objectMapper.readTree(flurryEffects),
                featureByKey(features, "flurry-of-blows").get("activeEffects"));
        assertEquals(objectMapper.readTree(stunningStrikeEffects),
                featureByKey(features, "stunning-strike").get("activeEffects"));
        assertEquals(objectMapper.readTree(openHandEffects),
                featureByKey(subclassByKey(json, "warrior-of-the-open-hand").get("features"),
                        "open-hand-technique").get("activeEffects"));
        assertEquals(objectMapper.readTree(handOfHarmEffects),
                featureByKey(subclassByKey(json, "warrior-of-mercy").get("features"), "hand-of-harm")
                        .get("activeEffects"));
    }

    /**
     * Божественная кара паладина: срабатывание с ценой хода {@code bonus}, оплатой
     * ячейкой {@code spellSlot} и уроном формулой {@code (1 + @paid.slotLevel)к8}
     * уезжает в выгрузку без единого отличия.
     */
    @Test
    void exportsDivineSmiteTriggerAsIs() throws Exception {
        String smiteEffects = """
                [{
                  "id": "paladin-divine-smite",
                  "name": "Божественная кара",
                  "origin": "feature",
                  "triggers": [{
                    "id": "trigger_smite",
                    "event": "attackRoll",
                    "role": "attacker",
                    "recipient": "other",
                    "cost": "bonus",
                    "condition": "attack.landed === true && attack.kind === \\"melee\\"",
                    "pay": [{ "kind": "spellSlot" }],
                    "actions": [
                      { "type": "damage", "parts": [{ "formula": "(1 + @paid.slotLevel)к8", "type": "radiant" }] }
                    ]
                  }]
                }]""";

        CharacterClass paladin = baseClass("paladin", "Паладин", "Paladin");
        ClassFeature smite = feature("divine-smite", 2, "Божественная кара", "Излучение.");
        smite.setActiveEffects(List.of(objectMapper.readValue(smiteEffects, ActiveEffect[].class)));
        paladin.setFeatures(List.of(smite));

        assertEquals(objectMapper.readTree(smiteEffects),
                featureByKey(json(paladin).get("features"), "divine-smite").get("activeEffects"));
    }

    /**
     * «Техника Открытой ладони» подкласса монаха: срабатывание с вариантами «на выбор»
     * ({@code variants} с подписью, спасброском и действиями), пустым {@code actions: []} и
     * флагами у отметки {@code applyTag} уезжает в выгрузку подкласса без единого отличия —
     * пустой массив остаётся массивом, {@code dc: 0} — нулём.
     */
    @Test
    void exportsOpenHandTechniqueVariantsAsIs() throws Exception {
        String openHandEffects = """
                [{
                  "name": "Техника Открытой ладони",
                  "origin": "feature",
                  "triggers": [{
                    "id": "trigger_open_hand",
                    "event": "attackRoll",
                    "role": "attacker",
                    "recipient": "other",
                    "condition": "attack.landed === true && attack.flurry === true",
                    "actions": [],
                    "variants": [
                      { "id": "addle", "label": "Спутать",
                        "actions": [{ "type": "applyTag", "tag": "open-hand-addle",
                                      "label": "Спутан: без провоцированных атак",
                                      "flags": ["actions.noOpportunityAttack"] }] },
                      { "id": "push", "label": "Оттолкнуть",
                        "save": { "ability": "strength", "dc": 0, "dcFormula": "8 + @prof + @mod.wis" },
                        "actions": [{ "type": "move", "kind": "push", "distance": 15, "upTo": true,
                                      "from": "subject", "on": "failed" }] },
                      { "id": "topple", "label": "Сбить с ног",
                        "save": { "ability": "dexterity", "dc": 0, "dcFormula": "8 + @prof + @mod.wis" },
                        "actions": [{ "type": "applyCondition", "conditionKey": "prone", "on": "failed" }] }
                    ]
                  }]
                }]""";

        CharacterClass monk = baseClass("monk", "Монах", "Monk");
        CharacterClass openHand = baseClass("warrior-of-the-open-hand-phb", "Воин Открытой ладони",
                "Warrior of the Open Hand");
        ClassFeature technique = feature("open-hand-technique", 3, "Техника Открытой ладони", "Приёмы.");
        technique.setActiveEffects(List.of(objectMapper.readValue(openHandEffects, ActiveEffect[].class)));
        openHand.setFeatures(List.of(technique));
        monk.setSubclasses(List.of(openHand));

        JsonNode exported = featureByKey(subclassByKey(json(monk), "warrior-of-the-open-hand").get("features"),
                "open-hand-technique").get("activeEffects");

        assertEquals(objectMapper.readTree(openHandEffects), exported);
        JsonNode trigger = exported.get(0).get("triggers").get(0);
        assertTrue(trigger.get("actions").isArray());
        assertEquals(0, trigger.get("actions").size());
        assertTrue(trigger.get("variants").get(2).get("save").get("dc").isInt());
        assertEquals(0, trigger.get("variants").get(2).get("save").get("dc").asInt());
    }

    /**
     * «Удар паладина»: «Божественная кара» выдана умением с {@code freeCastCounter} —
     * поле уезжает в {@code featData.grantedSpells} умения, а ресурс, на который оно
     * ссылается, — в счётчики класса с тем же ключом, без переименования.
     */
    @Test
    void exportsDivineSmiteFreeCastCounterWithSameCounterKey() {
        CharacterClass paladin = baseClass("paladin-phb", "Паладин", "Paladin");
        ClassFeature paladinsSmite = feature("paladins-smite", 2, "Удар паладина",
                "Раз в продолжительный отдых — «Божественная кара» без ячейки.");

        GrantedSpellRef divineSmite = new GrantedSpellRef("divine-smite-phb", "Божественная кара", null);
        divineSmite.setAlwaysPrepared(true);
        divineSmite.setFreeCastCounter("paladins-smite");
        SpellGrant grant = new SpellGrant();
        grant.setSpells(List.of(divineSmite));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setSpells(grant);
        mechanics.setCounters(List.of(counter("paladins-smite", "1", null)));
        paladinsSmite.setMechanics(mechanics);
        paladin.setFeatures(List.of(paladinsSmite));

        JsonNode json = json(paladin);
        JsonNode feature = featureByKey(json.get("features"), "paladins-smite");
        JsonNode granted = feature.get("featData").get("grantedSpells").get(0);

        assertEquals("[\"divine-smite-phb\"]", feature.get("grantedSpells").toString());
        assertEquals("Божественная кара", granted.get("name").asText());
        assertEquals("divine-smite-phb", granted.get("spellId").asText());
        assertTrue(granted.get("alwaysPrepared").asBoolean());
        assertEquals("paladins-smite", granted.get("freeCastCounter").asText());

        JsonNode counter = counterByKey(json.get("counters"), "paladins-smite");
        assertEquals("paladins-smite", counter.get("featureKey").asText());
        assertEquals(granted.get("freeCastCounter").asText(), counter.get("key").asText());
    }

    /** Без {@code freeCastCounter} заклинание накладывается только ячейками — поля нет вовсе. */
    @Test
    void omitsFreeCastCounterWhenNotSet() {
        CharacterClass paladin = baseClass("paladin-phb", "Паладин", "Paladin");
        ClassFeature feature = feature("paladins-smite", 2, "Удар паладина", "Кара.");
        SpellGrant grant = new SpellGrant();
        grant.setSpells(List.of(new GrantedSpellRef("divine-smite-phb", "Божественная кара", null)));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setSpells(grant);
        feature.setMechanics(mechanics);
        paladin.setFeatures(List.of(feature));

        JsonNode granted = featureByKey(json(paladin).get("features"), "paladins-smite")
                .get("featData").get("grantedSpells").get(0);
        assertFalse(granted.has("freeCastCounter"));
    }

    /** Подкласс выгрузки по ключу. */
    private JsonNode subclassByKey(JsonNode json, String key) {
        for (JsonNode subclass : json.get("subclasses")) {
            if (key.equals(subclass.get("key").asText())) {
                return subclass;
            }
        }
        throw new AssertionError("Подкласс не выгружен: " + key);
    }

    /**
     * «Ярость»: действие срабатывания {@code refreshDuration} («продлить срок», с
     * необязательным {@code on}) лежит сырым JSON внутри {@code triggers} и уезжает в
     * выгрузку как есть — бэкенд типы действий не сверяет.
     */
    @Test
    void exportsRefreshDurationTriggerActionAsIs() throws Exception {
        String triggers = """
                [
                  {"id": "trigger_rage_attack", "event": "attackRoll",
                   "actions": [{"type": "refreshDuration"}]},
                  {"id": "trigger_rage_hit", "event": "damageDealt",
                   "actions": [{"type": "refreshDuration", "on": "hit"}]}
                ]""";
        ActiveEffect rageEffect = objectMapper.readValue(
                "{\"id\": \"rage\", \"name\": \"Ярость\", \"triggers\": " + triggers + "}",
                ActiveEffect.class);

        CharacterClass barbarian = baseClass("barbarian", "Варвар", "Barbarian");
        ClassFeature rage = feature("rage", 1, "Ярость", "Бонусным действием.");
        rage.setActiveEffects(List.of(rageEffect));
        barbarian.setFeatures(List.of(rage));

        JsonNode exported = featureByKey(json(barbarian).get("features"), "rage")
                .get("activeEffects").get(0).get("triggers");
        assertEquals(objectMapper.readTree(triggers), exported);
    }

    /** Заклинания, выданные умением, уезжают списком id — как их ждёт эталон. */
    @Test
    void exportsGrantedSpellsOfFeature() {
        CharacterClass ranger = baseClass("ranger", "Следопыт", "Ranger");
        ClassFeature favoredEnemy = feature("favored-enemy", 1, "Избранный враг", "Вы знаете «Метку охотника».");

        GrantedSpellRef reference = new GrantedSpellRef();
        reference.setUrl("hunters-mark");
        reference.setName("Метка охотника");
        SpellGrant grant = new SpellGrant();
        grant.setSpells(List.of(reference));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setSpells(grant);
        favoredEnemy.setMechanics(mechanics);

        ranger.setFeatures(List.of(favoredEnemy));

        JsonNode feature = json(ranger).get("features").get(0);
        assertEquals("[\"hunters-mark\"]", feature.get("grantedSpells").toString());
    }

    /**
     * «Магические открытия» Коллегии знаний: выбор заклинаний умения подкласса едет в
     * блоке даров с кругом по ячейкам и заменой при повышении уровня. Без них лист
     * предложил бы любой круг и не дал бы заменить заклинание на новом уровне.
     */
    @Test
    void exportsSlotLimitedChoiceWithLevelUpRechooseOfFeature() {
        CharacterClass lore = baseClass("college-of-lore", "Коллегия знаний", "College of Lore");
        ClassFeature discoveries = feature("magical-discoveries", 6, "Магические открытия",
                "Вы изучаете 2 заклинания по своему выбору.");

        SpellFilter filter = new SpellFilter();
        filter.setMaxLevelFromSlots(Boolean.TRUE);
        filter.setClasses(List.of(new EntityRef("cleric", "Жрец"), new EntityRef("druid", "Друид"),
                new EntityRef("wizard", "Волшебник")));

        MechanicChoice choice = new MechanicChoice();
        choice.setKey("magical-discoveries");
        choice.setType(ChoiceType.SPELL);
        choice.setCount(2);
        choice.setAlwaysPrepared(Boolean.TRUE);
        choice.setRechooseOnLevelUp(Boolean.TRUE);
        choice.setSpellFilter(filter);

        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setChoices(List.of(choice));
        discoveries.setMechanics(mechanics);
        lore.setFeatures(List.of(discoveries));

        JsonNode exported = json(lore).get("features").get(0).get("featData").get("choices").get(0);

        assertEquals("spell", exported.get("type").asText());
        assertEquals(2, exported.get("count").asInt());
        assertTrue(exported.get("alwaysPrepared").asBoolean());
        assertTrue(exported.get("rechooseOnLevelUp").asBoolean());
        JsonNode spellFilter = exported.get("spellFilter");
        assertTrue(spellFilter.get("fromSlots").asBoolean());
        assertFalse(spellFilter.has("maxLevel"));
        assertEquals(3, spellFilter.get("classKeys").size());
    }

    /**
     * Заклинания домена открываются по уровням класса и держатся подготовленными: уровень
     * ссылки раскладывает их по {@code grantedSpellsByLevel}, а отметка «Подготавливать не
     * нужно» едет в блоке даров. Без неё лист заставлял готовить заклинания домена.
     */
    @Test
    void exportsDomainSpellsByLevelWithPreparedMark() {
        CharacterClass lifeDomain = baseClass("life-domain", "Домен Жизни", "Life Domain");
        ClassFeature domainSpells = feature("life-domain-spells", 3, "Заклинания Домена Жизни", "Домен.");

        SpellGrant grant = new SpellGrant();
        grant.setSpells(List.of(spellRef("bless", 3, null), spellRef("cure-wounds", null, null),
                spellRef("revivify", 5, Boolean.FALSE), spellRef("aura-of-life", 7, null)));
        grant.setAlwaysPrepared(Boolean.TRUE);
        grant.setSpellcastingAbility(Ability.WISDOM);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setSpells(grant);
        domainSpells.setMechanics(mechanics);
        lifeDomain.setFeatures(List.of(domainSpells));

        JsonNode feature = json(lifeDomain).get("features").get(0);

        assertEquals("[\"bless\",\"cure-wounds\"]", feature.get("grantedSpells").toString());
        assertEquals("{\"5\":[\"revivify\"],\"7\":[\"aura-of-life\"]}",
                feature.get("grantedSpellsByLevel").toString());

        JsonNode featData = feature.get("featData");
        assertTrue(featData.get("grantedSpellsAlwaysPrepared").asBoolean());
        assertEquals("wisdom", featData.get("spellcastingAbility").asText());
        // Отметка отдельной ссылки старше отметки записи — ссылка едет своим флагом
        assertFalse(featData.get("grantedSpells").get(2).get("alwaysPrepared").asBoolean());
    }

    /**
     * Весь список класса уезжает полем умения, а не блоком даров: лист, не умеющий спросить
     * «весь список или выбрать», иначе положил бы на лист все заклинания класса.
     */
    @Test
    void exportsClassListsAsFeatureField() {
        CharacterClass sorcerer = baseClass("sorcerer", "Чародей", "Sorcerer");
        ClassFeature spellcasting = feature("spellcasting", 1, "Использование заклинаний", "Магия.");

        ClassSpellListGrant classList = new ClassSpellListGrant();
        classList.setRequiredLevel(3);
        classList.setLevel(2);
        classList.setAlwaysPrepared(Boolean.FALSE);
        classList.setClasses(List.of(new EntityRef("sorcerer-phb", "Чародей")));
        SpellGrant grant = new SpellGrant();
        grant.setClassLists(List.of(classList));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setSpells(grant);
        spellcasting.setMechanics(mechanics);
        sorcerer.setFeatures(List.of(spellcasting));

        JsonNode feature = json(sorcerer).get("features").get(0);
        JsonNode group = feature.get("grantedClassSpells").get(0);

        assertEquals("sorcerer", group.get("classKeys").get(0).asText());
        assertEquals(3, group.get("requiredLevel").asInt());
        assertEquals(2, group.get("level").asInt());
        assertFalse(group.get("alwaysPrepared").asBoolean());
        assertFalse(feature.has("grantedSpells"));
        assertTrue(feature.get("featData") == null || !feature.get("featData").has("grantedClassSpells"));
    }

    /**
     * Характеристика на выбор игрока доезжает и у умения класса: у списка класса — полем
     * самого умения, у перечисленных заклинаний — в блоке даров.
     */
    @Test
    void exportsSpellcastingAbilityOptionsOfFeatureGroups() {
        CharacterClass sorcerer = baseClass("sorcerer", "Чародей", "Sorcerer");
        ClassFeature spellcasting = feature("spellcasting", 1, "Использование заклинаний", "Магия.");

        List<Ability> options = List.of(Ability.INTELLIGENCE, Ability.WISDOM, Ability.CHARISMA);
        ClassSpellListGrant classList = new ClassSpellListGrant();
        classList.setClasses(List.of(new EntityRef("sorcerer-phb", "Чародей")));
        classList.setSpellcastingAbilityOptions(options);
        ClassSpellListGrant single = new ClassSpellListGrant();
        single.setClasses(List.of(new EntityRef("sorcerer-phb", "Чародей")));
        single.setSpellcastingAbility(Ability.CHARISMA);
        single.setSpellcastingAbilityOptions(List.of(Ability.CHARISMA));
        GrantedSpellRef spell = spellRef("misty-step", null, null);
        spell.setSpellcastingAbilityOptions(options);
        SpellGrant grant = new SpellGrant();
        grant.setClassLists(List.of(classList, single));
        grant.setSpells(List.of(spell));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setSpells(grant);
        spellcasting.setMechanics(mechanics);
        sorcerer.setFeatures(List.of(spellcasting));

        JsonNode feature = json(sorcerer).get("features").get(0);
        String expected = "[\"intelligence\",\"wisdom\",\"charisma\"]";

        JsonNode groups = feature.get("grantedClassSpells");
        assertEquals(expected, groups.get(0).get("spellcastingAbilityOptions").toString());
        assertFalse(groups.get(0).has("spellcastingAbility"));
        assertFalse(groups.get(1).has("spellcastingAbilityOptions"));
        assertEquals("charisma", groups.get(1).get("spellcastingAbility").asText());
        assertEquals(expected, feature.get("featData").get("grantedSpells").get(0)
                .get("spellcastingAbilityOptions").toString());
    }

    private static GrantedSpellRef spellRef(String url, Integer requiredLevel, Boolean alwaysPrepared) {
        GrantedSpellRef reference = new GrantedSpellRef();
        reference.setUrl(url);
        reference.setRequiredLevel(requiredLevel);
        reference.setAlwaysPrepared(alwaysPrepared);
        return reference;
    }

    /**
     * Расширение списка заклинаний умением уезжает в его дары — как у черты. Это не выдача:
     * {@code grantedSpells} у такого умения нет, а список лежит в {@code featData.spellList}.
     */
    @Test
    void exportsFeatureSpellList() {
        CharacterClass cleric = baseClass("cleric", "Жрец", "Cleric");
        ClassFeature domain = feature("domain-spells", 1, "Заклинания домена", "Список пополняется.");

        SpellListGroup group = new SpellListGroup();
        group.setRequiredLevel(3);
        group.setSpells(List.of(new EntityRef("bless", "Благословение")));
        SpellListExpansion expansion = new SpellListExpansion();
        expansion.setGroups(List.of(group));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setSpellList(expansion);
        domain.setMechanics(mechanics);
        cleric.setFeatures(List.of(domain));

        JsonNode feature = json(cleric).get("features").get(0);
        JsonNode listGroup = feature.get("featData").get("spellList").get("groups").get(0);

        assertFalse(feature.has("grantedSpells"));
        assertEquals(3, listGroup.get("requiredLevel").asInt());
        assertEquals("bless", listGroup.get("spells").get(0).get("spellId").asText());
        // Записи в справочнике нет — подпись из снимка редактора
        assertEquals("Благословение", listGroup.get("spells").get(0).get("name").asText());
    }

    /**
     * Колонка «известных заговоров» хранит итог, а мастер повышения уровня спрашивает
     * прирост: он и считается разностью с предыдущим заполненным уровнем.
     */
    @Test
    void derivesNewCantripsFromColumnPurpose() {
        CharacterClass wizard = baseClass("wizard", "Волшебник", "Wizard");
        ClassTableColumn cantrips = new ClassTableColumn("Известные заговоры",
                List.of(new ClassTableItem(1, "3"), new ClassTableItem(4, "4"), new ClassTableItem(10, "5")));
        cantrips.setPurpose(ClassTableColumnPurpose.CANTRIPS_KNOWN);
        wizard.setTable(List.of(cantrips));

        JsonNode levels = json(wizard).get("levelTable");
        assertEquals(3, levels.get(0).get("newCantrips").asInt());
        assertFalse(levels.get(1).has("newCantrips"));
        assertEquals(1, levels.get(3).get("newCantrips").asInt());
        assertEquals(1, levels.get(9).get("newCantrips").asInt());
    }

    /**
     * Эпический дар выгружается каноническим ключом: слаг русского названия потребитель
     * не узнаёт, и выбор на 19 уровне игроку не предлагался.
     */
    @Test
    void exportsEpicBoonWithCanonicalKey() {
        CharacterClass bard = baseClass("bard", "Бард", "Bard");
        ClassFeature epicBoon = feature("epiceskaa-certa", 19, "Эпическая черта",
                "Возьмите эпический дар.");
        ClassFeature inspiration = feature("bardic-inspiration", 1, "Вдохновение барда",
                "Дайте кость вдохновения.");

        bard.setFeatures(List.of(inspiration, epicBoon));

        JsonNode features = json(bard).get("features");

        assertEquals("Эпическая черта", featureByKey(features, "epic-boon").get("name").asText());
        assertEquals(19, featureByKey(features, "epic-boon").get("level").asInt());
    }

    /** Умение с тем же названием на раннем уровне эпическим даром не считается. */
    @Test
    void keepsOwnKeyForEarlyFeatureNamedLikeEpicBoon() {
        CharacterClass bard = baseClass("bard", "Бард", "Bard");

        bard.setFeatures(List.of(feature("epiceskaa-certa", 5, "Эпическая черта", "Самоделка.")));

        assertEquals("epiceskaa-certa", json(bard).get("features").get(0).get("key").asText());
    }

    /**
     * Ресурс умения несёт ключ своего умения: без него потребитель не может вернуть
     * ресурс в умение — в мастерской «Вдохновение барда» становилось ресурсом класса, а
     * само умение выглядело пустым.
     */
    @Test
    void exportsFeatureKeyOnMechanicsCounter() {
        CharacterClass bard = baseClass("bard", "Бард", "Bard");
        ClassFeature inspiration = feature("bardic-inspiration", 1, "Вдохновение барда",
                "Дайте кость вдохновения.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("bardic-inspiration-die");
        counter.setName("Вдохновение барда");
        counter.setMax("@mod.cha");
        counter.setRecovery(ResourceRecovery.LONG_REST);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        inspiration.setMechanics(mechanics);

        bard.setFeatures(List.of(inspiration));

        JsonNode exported = json(bard).get("counters").get(0);
        assertEquals("bardic-inspiration", exported.get("featureKey").asText());
    }

    /** Ресурс самой записи умению не принадлежит — ключа умения у него нет. */
    @Test
    void omitsFeatureKeyOnClassCounter() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("resolve");
        counter.setName("Решимость");
        counter.setMax("@prof");
        counter.setRecovery(ResourceRecovery.LONG_REST);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        fighter.setMechanics(mechanics);

        assertFalse(json(fighter).get("counters").get(0).has("featureKey"));
    }

    /**
     * Ступень роста повторяет флаги своего умения: без них уровень читается пустой
     * строкой — «Улучшение характеристик» на 8 уровне не давало ни прибавки к
     * характеристикам, ни черты, а ступень информационного умения уезжала на лист.
     */
    @Test
    void exportsFlagsOnScalingFeatures() {
        CharacterClass bard = baseClass("bard", "Бард", "Bard");
        ClassFeature improvement = feature("ability-improvement", 4, "Улучшение характеристик",
                "Повысьте характеристики.");

        improvement.setAbilityImprovement(true);
        improvement.setScaling(List.of(scaling(8, null, "Ещё раз.")));

        ClassFeature subclass = feature("subclass", 3, "Подкласс барда", "Выберите коллегию.");

        subclass.setInformationalOnly(true);
        subclass.setScaling(List.of(scaling(6, "Умение коллегии", "Умение подкласса.")));

        bard.setFeatures(List.of(improvement, subclass));

        JsonNode features = json(bard).get("features");
        JsonNode improvementStep = featureByKey(features, "ability-improvement-8");
        JsonNode subclassStep = featureByKey(features, "subclass-6");

        assertTrue(improvementStep.get("abilityImprovement").asBoolean());
        assertFalse(improvementStep.has("isInformationalOnly"));
        assertTrue(subclassStep.get("isInformationalOnly").asBoolean());
        assertFalse(subclassStep.has("abilityImprovement"));
    }

    /** Ресурс с формульным максимумом приходит из механики: колонки таблицы у него нет. */
    @Test
    void exportsFormulaCounterFromMechanics() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        ClassFeature secondWind = feature("second-wind", 1, "Второе дыхание", "Восстановите хиты.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("second-wind");
        counter.setName("Второе дыхание");
        counter.setShortName("Дыхание");
        counter.setMax("@prof");
        counter.setRecovery(ResourceRecovery.LONG_REST);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        secondWind.setMechanics(mechanics);

        fighter.setFeatures(List.of(secondWind));

        JsonNode counters = json(fighter).get("counters");
        assertEquals(1, counters.size());
        assertEquals("second-wind", counters.get(0).get("key").asText());
        assertEquals("Дыхание", counters.get(0).get("shortName").asText());
        assertEquals("@prof", counters.get(0).get("formula").asText());
        assertEquals("long", counters.get(0).get("recovery").asText());
    }

    /**
     * Ресурс со ступенями по уровням уезжает прогрессией: формулой ряд «4 с третьего,
     * 5 с седьмого, 6 с пятнадцатого» не пишется, а у потребителя это тот же вид записи,
     * что и у колонки таблицы.
     */
    @Test
    void exportsScaledCounterFromMechanics() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        ClassFeature superiority = feature("combat-superiority", 3, "Боевое превосходство",
                "Кости превосходства.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("superiority-dice");
        counter.setName("Кости превосходства");
        counter.setRecovery(ResourceRecovery.SHORT_REST);
        counter.setScaling(List.of(
                new CounterScaling(7, 5),
                new CounterScaling(3, 4),
                new CounterScaling(15, 6)));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        superiority.setMechanics(mechanics);

        fighter.setFeatures(List.of(superiority));

        JsonNode counters = json(fighter).get("counters");
        assertEquals(1, counters.size());

        JsonNode exported = counters.get(0);
        assertEquals("superiority-dice", exported.get("key").asText());
        assertEquals("short", exported.get("recovery").asText());
        // Счётчик появляется с первой ступени: до третьего уровня ресурса нет вовсе
        assertEquals(3, exported.get("startLevel").asInt());
        assertFalse(exported.has("formula"));

        JsonNode progression = exported.get("progression");
        assertEquals(4, progression.get("3").asInt());
        assertEquals(5, progression.get("7").asInt());
        assertEquals(6, progression.get("15").asInt());
    }

    /**
     * Ресурс умения без ступеней появляется вместе с умением: «Непреклонная ярость»
     * одиннадцатого уровня уже висела на листе варвара шестого.
     */
    @Test
    void startsFeatureCounterAtFeatureLevel() {
        CharacterClass barbarian = baseClass("barbarian", "Варвар", "Barbarian");
        ClassFeature relentless = feature("relentless-rage", 11, "Непреклонная ярость",
                "Не падайте до 0 хитов.");
        relentless.setMechanics(counterMechanics(counter("relentless-rage", "@classLevel", null)));

        barbarian.setFeatures(List.of(relentless));

        assertEquals(11, json(barbarian).get("counters").get(0).get("startLevel").asInt());
    }

    /**
     * Ступени ресурса умения: первая ступень с зарядами, но не раньше уровня умения —
     * ступень с нулём зарядов ресурс не открывает.
     */
    @Test
    void startsScaledFeatureCounterNotBeforeFeature() {
        CharacterClass monk = baseClass("monk", "Монах", "Monk");
        ClassFeature focus = feature("monks-focus", 2, "Сосредоточенность монаха", "Очки сосредоточенности.");
        focus.setMechanics(counterMechanics(counter("focus-points", null, List.of(
                new CounterScaling(1, 0),
                new CounterScaling(2, 2),
                new CounterScaling(3, 3)))));

        ClassFeature late = feature("late-feature", 5, "Позднее умение", "Ступени раньше умения.");
        late.setMechanics(counterMechanics(counter("late-points", null, List.of(
                new CounterScaling(2, 1),
                new CounterScaling(9, 2)))));

        monk.setFeatures(List.of(focus, late));

        JsonNode counters = json(monk).get("counters");
        assertEquals(2, counterByKey(counters, "focus-points").get("startLevel").asInt());
        assertEquals(5, counterByKey(counters, "late-points").get("startLevel").asInt());
    }

    /** Ресурс самой записи умению не принадлежит и есть с первого уровня. */
    @Test
    void startsClassCounterAtFirstLevel() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        fighter.setMechanics(counterMechanics(counter("resolve", "@prof", null)));

        assertEquals(1, json(fighter).get("counters").get(0).get("startLevel").asInt());
    }

    /**
     * «Второе дыхание» 2024 года: один заряд возвращает короткий отдых, все —
     * продолжительный. Такой откат — своё значение словаря, а не короткий отдых: тот
     * возвращает ресурс целиком.
     */
    @Test
    void exportsShortRestOneRecovery() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        ClassFeature secondWind = feature("second-wind", 1, "Второе дыхание", "Восстановите хиты.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("second-wind");
        counter.setName("Второе дыхание");
        counter.setMax("2");
        counter.setRecovery(ResourceRecovery.SHORT_REST_ONE);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        secondWind.setMechanics(mechanics);

        fighter.setFeatures(List.of(secondWind));

        assertEquals("short-one", json(fighter).get("counters").get(0).get("recovery").asText());
    }

    /**
     * «Очки мутации» друида: ресурс появляется пустым и отдыхом не возвращается — его
     * набирают от потраченной ячейки. Оба правила «ничего» доезжают как есть, отметка
     * «появляется пустым» — рядом; слова для такого отката у легаси-поля нет, и оно
     * отдаёт ближайшее — продолжительный отдых.
     */
    @Test
    void exportsStartsEmptyCounterWithoutRestRecovery() {
        CharacterClass druid = baseClass("druid", "Друид", "Druid");
        ClassFeature mutation = feature("mutation", 3, "Мутация", "Наберите очки мутации.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("mutation-points");
        counter.setName("Очки мутации");
        counter.setMax("9 + max(1, @mod.wis)");
        counter.setRecovery(ResourceRecovery.LONG_REST);
        counter.setShortRest(new CounterRestRule(CounterRestMode.NONE, 1));
        counter.setLongRest(new CounterRestRule(CounterRestMode.NONE, 1));
        counter.setStartsEmpty(true);
        mutation.setMechanics(counterMechanics(counter));
        druid.setFeatures(List.of(mutation));

        JsonNode exported = json(druid).get("counters").get(0);
        assertTrue(exported.get("startsEmpty").asBoolean());
        assertEquals("none", exported.get("shortRest").get("mode").asText());
        assertEquals("none", exported.get("longRest").get("mode").asText());
        assertEquals("long", exported.get("recovery").asText());
    }

    /**
     * Отметки нет или она снята — поля в выгрузке нет: ресурс появляется полным. Нет его и
     * у ресурса из колонки таблицы: колонка об отметке не знает.
     */
    @Test
    void omitsStartsEmptyWhenNotSet() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        ClassTableColumn column = new ClassTableColumn("Ярости", List.of(new ClassTableItem(1, "2")));
        column.setKey("rages");
        column.setResourceRecovery(ClassResourceRecovery.LONG_REST);
        fighter.setTable(List.of(column));

        ResourceCounter cleared = counter("second-wind", "2", null);
        cleared.setStartsEmpty(false);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter("resolve", "@prof", null), cleared));
        fighter.setMechanics(mechanics);

        JsonNode counters = json(fighter).get("counters");
        assertEquals(3, counters.size());
        assertFalse(counterByKey(counters, "resolve").has("startsEmpty"));
        assertFalse(counterByKey(counters, "second-wind").has("startsEmpty"));
        assertFalse(counterByKey(counters, "rages").has("startsEmpty"));
    }

    /**
     * Нижняя граница максимума уезжает вместе с формулой: вдохновение барда равно
     * модификатору Харизмы, но с Харизмой +0 бард всё равно вдохновляет один раз.
     */
    @Test
    void exportsCounterMinimum() {
        CharacterClass bard = baseClass("bard", "Бард", "Bard");
        ClassFeature inspiration = feature("bardic-inspiration", 1, "Вдохновение барда",
                "Дайте кость вдохновения.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("bardic-inspiration");
        counter.setName("Вдохновение барда");
        counter.setMax("@mod.cha");
        counter.setMin(1);
        counter.setRecovery(ResourceRecovery.SHORT_REST_ONE);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        inspiration.setMechanics(mechanics);

        bard.setFeatures(List.of(inspiration));

        JsonNode exported = json(bard).get("counters").get(0);
        assertEquals("@mod.cha", exported.get("formula").asText());
        assertEquals(1, exported.get("min").asInt());
    }

    /**
     * Ресурс, записанный и колонкой, и механикой, уезжает один раз — механикой: колонка
     * осталась от прежней записи и не знает ни о нижней границе, ни о порции короткого
     * отдыха.
     */
    @Test
    void mechanicsCounterWinsOverColumnWithSameKey() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        ClassTableColumn column = new ClassTableColumn("Второе дыхание",
                List.of(new ClassTableItem(1, "2")));
        column.setKey("second-wind");
        column.setResourceRecovery(ClassResourceRecovery.LONG_REST);
        fighter.setTable(List.of(column));

        ClassFeature secondWind = feature("second-wind", 1, "Второе дыхание", "Восстановите хиты.");
        ResourceCounter counter = new ResourceCounter();
        counter.setKey("second-wind");
        counter.setName("Второе дыхание");
        counter.setMax("@prof");
        counter.setRecovery(ResourceRecovery.SHORT_REST_ONE);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        secondWind.setMechanics(mechanics);
        fighter.setFeatures(List.of(secondWind));

        JsonNode counters = json(fighter).get("counters");
        assertEquals(1, counters.size());
        assertEquals("short-one", counters.get(0).get("recovery").asText());
        assertEquals("@prof", counters.get(0).get("formula").asText());
        // Колонка остаётся колонкой таблицы: счётчиком она быть перестала, а прогрессию
        // в книге показывает по-прежнему
        assertEquals("second-wind", json(fighter).get("tableColumns").get(0).get("key").asText());
    }

    /**
     * Ресурс, отмеченный «показывать в таблице», едет и счётчиком, и колонкой: ряд по
     * уровням у него уже задан ступенями, и второй раз колонкой его не набирают.
     */
    @Test
    void exportsCounterAsTableColumn() {
        CharacterClass barbarian = baseClass("barbarian", "Варвар", "Barbarian");
        ClassFeature rage = feature("rage", 1, "Ярость", "Впадите в ярость.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("rages");
        counter.setName("Ярости");
        counter.setRecovery(ResourceRecovery.LONG_REST);
        counter.setShowInTable(true);
        counter.setScaling(List.of(new CounterScaling(1, 2), new CounterScaling(3, 3)));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        rage.setMechanics(mechanics);

        barbarian.setFeatures(List.of(rage));

        JsonNode json = json(barbarian);
        assertEquals("rages", json.get("tableColumns").get(0).get("key").asText());
        assertEquals("Ярости", json.get("tableColumns").get(0).get("label").asText());

        JsonNode levels = json.get("levelTable");
        assertEquals(2, levels.get(0).get("rages").asInt());
        assertEquals(3, levels.get(2).get("rages").asInt());
    }

    /**
     * Ряд формулы считается от уровня: применений «Второго дыхания» столько же, сколько
     * бонус мастерства, и колонка книги повторяет его ступени.
     */
    @Test
    void exportsFormulaCounterAsTableColumn() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        ClassFeature secondWind = feature("second-wind", 1, "Второе дыхание", "Восстановите хиты.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("second-wind");
        counter.setName("Второе дыхание");
        counter.setMax("@prof");
        counter.setRecovery(ResourceRecovery.SHORT_REST_ONE);
        counter.setShowInTable(true);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        secondWind.setMechanics(mechanics);

        fighter.setFeatures(List.of(secondWind));

        JsonNode levels = json(fighter).get("levelTable");
        assertEquals(2, levels.get(0).get("second-wind").asInt());
        assertEquals(3, levels.get(4).get("second-wind").asInt());
        assertEquals(6, levels.get(19).get("second-wind").asInt());
    }

    /**
     * Ресурс умения появляется в таблице с уровня самого умения: до него у персонажа
     * ресурса нет, и «0 из 0» в книге только мешал бы.
     */
    @Test
    void countersColumnStartsAtFeatureLevel() {
        CharacterClass monk = baseClass("monk", "Монах", "Monk");
        ClassFeature ki = feature("ki", 2, "Ки", "Очки ки.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("ki-points");
        counter.setName("Очки ки");
        counter.setMax("@level");
        counter.setRecovery(ResourceRecovery.SHORT_REST);
        counter.setShowInTable(true);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        ki.setMechanics(mechanics);

        monk.setFeatures(List.of(ki));

        JsonNode levels = json(monk).get("levelTable");
        assertFalse(levels.get(0).has("ki-points"));
        assertEquals(2, levels.get(1).get("ki-points").asInt());
    }

    /**
     * Максимум по модификатору характеристики одинакового ряда для всех не имеет:
     * колонкой такой ресурс не показывается, даже когда галочка стоит.
     */
    @Test
    void skipsTableColumnForAbilityFormula() {
        CharacterClass bard = baseClass("bard", "Бард", "Bard");
        ClassFeature inspiration = feature("bardic-inspiration", 1, "Вдохновение барда", "Кость.");

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("bardic-inspiration");
        counter.setName("Вдохновение барда");
        counter.setMax("@mod.cha");
        counter.setMin(1);
        counter.setRecovery(ResourceRecovery.SHORT_REST_ONE);
        counter.setShowInTable(true);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        inspiration.setMechanics(mechanics);

        bard.setFeatures(List.of(inspiration));

        assertFalse(json(bard).has("tableColumns"));
    }

    /**
     * Выбор со ступенями количества показывается колонкой: оружейных приёмов у воина три
     * с первого уровня, четыре с четвёртого. Ряд собирается из ступеней, колонкой его
     * второй раз не набирают.
     */
    @Test
    void exportsChoiceScalingAsTableColumn() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        ClassFeature masteries = feature("weapon-masteries", 1, "Оружейные приёмы", "Приёмы.");

        MechanicChoice choice = new MechanicChoice();
        choice.setKey("weapon-mastery");
        choice.setType(ChoiceType.WEAPON_MASTERY);
        choice.setLabel("Выберите оружейный приём");
        choice.setShortName("Приёмы");
        choice.setShowInTable(true);
        choice.setScaling(List.of(new ChoiceScaling(1, 3), new ChoiceScaling(4, 4)));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setChoices(List.of(choice));
        masteries.setMechanics(mechanics);

        fighter.setFeatures(List.of(masteries));

        JsonNode json = json(fighter);
        assertEquals("weapon-mastery", json.get("tableColumns").get(0).get("key").asText());
        assertEquals("Приёмы", json.get("tableColumns").get(0).get("label").asText());

        JsonNode levels = json.get("levelTable");
        assertEquals(3, levels.get(0).get("weapon-mastery").asInt());
        assertEquals(4, levels.get(3).get("weapon-mastery").asInt());

        JsonNode exported = json.get("features").get(0).get("featData").get("choices").get(0);
        assertEquals(3, exported.get("scaling").get("1").asInt());
        assertEquals(4, exported.get("scaling").get("4").asInt());
    }

    /**
     * Колонка с той же подписью не задваивается, даже когда ключа у неё нет: у подкласса
     * лежит своя копия родительской таблицы, и «Ярость» рисовалась бы дважды — своя и
     * выведенная из ресурса.
     */
    @Test
    void skipsDerivedColumnWithTakenLabel() {
        CharacterClass barbarian = baseClass("barbarian", "Варвар", "Barbarian");
        ClassTableColumn copied = new ClassTableColumn("Ярость",
                List.of(new ClassTableItem(1, "2"), new ClassTableItem(3, "3")));
        barbarian.setTable(List.of(copied));

        ClassFeature rage = feature("rage", 1, "Ярость", "Впадите в ярость.");
        ResourceCounter counter = new ResourceCounter();
        counter.setKey("rages");
        counter.setName("Ярость");
        counter.setRecovery(ResourceRecovery.LONG_REST);
        counter.setShowInTable(true);
        counter.setScaling(List.of(new CounterScaling(1, 2), new CounterScaling(3, 3)));
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        rage.setMechanics(mechanics);
        barbarian.setFeatures(List.of(rage));

        JsonNode columns = json(barbarian).get("tableColumns");
        assertEquals(1, columns.size());
        assertEquals("Ярость", columns.get(0).get("label").asText());
    }

    /**
     * Свой ключ колонки важнее выведенного из подписи: по нему лист хранит потраченный
     * остаток, и перевод подписи не должен обнулять счётчики.
     */
    @Test
    void prefersExplicitColumnKey() {
        CharacterClass barbarian = baseClass("barbarian", "Варвар", "Barbarian");
        ClassTableColumn rages = new ClassTableColumn("Ярости",
                List.of(new ClassTableItem(1, "2"), new ClassTableItem(3, "3")));
        rages.setKey("rages");
        rages.setResourceRecovery(ClassResourceRecovery.LONG_REST);
        barbarian.setTable(List.of(rages));

        JsonNode json = json(barbarian);
        assertEquals("rages", json.get("counters").get(0).get("key").asText());
        assertEquals("rages", json.get("tableColumns").get(0).get("key").asText());
        assertEquals("2", json.get("levelTable").get(0).get("rages").asText());
    }


    /**
     * Дары умения уезжают тем же блоком, что у черты и предыстории: у потребителя их
     * применяет один и тот же код, и вторая форма означала бы второй разбор.
     */
    @Test
    void exportsFeatureGrantsAsFeatData() {
        CharacterClass rogue = baseClass("rogue", "Плут", "Rogue");
        ClassFeature expertise = feature("expertise", 1, "Экспертиза", "Удвойте бонус мастерства.");

        ProficiencyGrant granted = new ProficiencyGrant();

        granted.setLanguages(Set.of(Language.COMMON));

        MechanicChoice choice = new MechanicChoice();

        choice.setKey("skill");
        choice.setType(ChoiceType.SKILL);
        choice.setCount(2);
        choice.setOptions(List.of(new ChoiceOption("STEALTH", "Скрытность")));

        ClassMechanics mechanics = new ClassMechanics();

        mechanics.setProficiencies(granted);
        mechanics.setChoices(List.of(choice));
        expertise.setMechanics(mechanics);

        rogue.setFeatures(List.of(expertise));

        JsonNode featData = json(rogue).get("features").get(0).get("featData");
        assertEquals("feat", featData.get("type").asText());
        assertEquals("[\"Общий\"]", featData.get("languages").toString());
        assertEquals("skill", featData.get("choices").get(0).get("type").asText());
        assertEquals(2, featData.get("choices").get(0).get("count").asInt());
    }

    /**
     * Дары варианта умения уезжают тем же блоком, что у самого умения, — но целиком,
     * вместе с ресурсами и заклинаниями: у умения они выведены полями записи, а вариант
     * даёт их, только пока выбран, и в общих полях класса им места нет.
     */
    @Test
    void exportsOptionGrantsAsFeatData() {
        CharacterClass warlock = baseClass("warlock", "Колдун", "Warlock");
        ClassFeature invocations = feature("eldritch-invocations", 1,
                "Таинственные воззвания", "Выберите воззвания.");

        ClassFeatureOption option = new ClassFeatureOption();
        option.setKey("agonizing_blast");
        Name name = new Name();
        name.setName("Мучительная кара");
        option.setName(name);
        option.setActiveEffects(List.of(effect("agonizing-blast", "Мучительная кара")));

        GrantedSpellRef reference = new GrantedSpellRef();
        reference.setUrl("hunters-mark");
        reference.setName("Метка охотника");
        SpellGrant grant = new SpellGrant();
        grant.setSpells(List.of(reference));

        ResourceCounter counter = new ResourceCounter();
        counter.setKey("invocation-uses");
        counter.setName("Применения воззвания");
        counter.setMax("1");

        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setSpells(grant);
        mechanics.setCounters(List.of(counter));
        option.setMechanics(mechanics);

        invocations.setOptions(List.of(option));
        warlock.setFeatures(List.of(invocations));

        JsonNode exported = json(warlock).get("features").get(0).get("choices").get(0);
        assertEquals("Мучительная кара", exported.get("activeEffects").get(0).get("name").asText());

        JsonNode featData = exported.get("featData");
        assertEquals("feat", featData.get("type").asText());
        assertEquals("hunters-mark", featData.get("grantedSpells").get(0).get("spellId").asText());
        assertEquals("invocation-uses", featData.get("counters").get(0).get("key").asText());
    }

    /** У варианта без механики блока даров нет: справочная строка списка. */
    @Test
    void skipsFeatDataForPlainOption() {
        CharacterClass wizard = baseClass("wizard", "Волшебник", "Wizard");
        ClassFeature tradition = feature("arcane-tradition", 3, "Магическая традиция", "Выберите традицию.");

        ClassFeatureOption option = new ClassFeatureOption();
        option.setKey("evocation");
        tradition.setOptions(List.of(option));
        wizard.setFeatures(List.of(tradition));

        JsonNode exported = json(wizard).get("features").get(0).get("choices").get(0);
        assertNull(exported.get("featData"));
        assertNull(exported.get("activeEffects"));
    }

    private ActiveEffect effect(String id, String name) {
        ActiveEffect effect = new ActiveEffect();
        effect.setId(id);
        effect.setName(name);
        return effect;
    }

    /**
     * Приписка к владению доспехами и оружием: выводится и у стартовых владений, и у
     * мультикласса, а незаполненная опускается.
     */
    @Test
    void mapsCustomProficiencyText() {
        CharacterClass bard = baseClass("bard", "Бард", "Bard");
        bard.setCasterType(CasterType.NONE);
        bard.setArmorProficiency(new ArmorProficiency(Set.of(ArmorCategory.LIGHT), "только щиты"));
        bard.setWeaponProficiency(new WeaponProficiency(Set.of(WeaponCategory.SIMPLE_MELEE), null));

        MulticlassProficiency multiclass = new MulticlassProficiency();
        multiclass.setArmor(new ArmorProficiency(Set.of(ArmorCategory.LIGHT), null));
        multiclass.setWeapon(new WeaponProficiency(Set.of(WeaponCategory.SIMPLE_MELEE), "длинные мечи"));
        multiclass.setSkills(1);
        bard.setMulticlassProficiency(multiclass);

        JsonNode json = json(bard);
        assertEquals("только щиты", json.get("armorProficienciesCustom").asText());
        // У оружия приписки нет — поля в записи тоже нет.
        assertFalse(json.has("weaponProficienciesCustom"));

        JsonNode multi = json.get("multiclassProficiencies");
        assertEquals("длинные мечи", multi.get("weaponsCustom").asText());
        assertFalse(multi.has("armorCustom"));
    }

    /**
     * Плут 2024: простое оружие и воинское со свойством Фехтовальное или Лёгкое. Фильтры
     * идут в тот же список владений ключом «группа:свойство» после категорий.
     */
    @Test
    void mapsWeaponProficiencyByProperty() {
        CharacterClass rogue = baseClass("rogue", "Плут", "Rogue");
        rogue.setCasterType(CasterType.NONE);
        rogue.setWeaponProficiency(new WeaponProficiency(
                new LinkedHashSet<>(List.of(WeaponCategory.SIMPLE_MELEE, WeaponCategory.SIMPLE_RANGED)),
                List.of(new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.FINESSE),
                        new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.LIGHT)),
                null));

        JsonNode json = json(rogue);
        assertEquals("[\"simple\",\"martial:finesse\",\"martial:light\"]",
                json.get("weaponProficiencies").toString());
    }

    /** Без фильтров по свойству список владений прежний — только категории. */
    @Test
    void weaponProficienciesWithoutPropertyFiltersUnchanged() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        fighter.setCasterType(CasterType.NONE);
        fighter.setWeaponProficiency(new WeaponProficiency(
                new LinkedHashSet<>(List.of(WeaponCategory.SIMPLE_MELEE, WeaponCategory.MATERIAL_MELEE)),
                List.of(),
                null));

        assertEquals("[\"simple\",\"martial\"]", json(fighter).get("weaponProficiencies").toString());
    }

    /** Свойство без ключа VTTG (Дистанция) не выгружается — как у свойств предметов. */
    @Test
    void omitsPropertyFilterWithoutVttgKey() {
        CharacterClass monk = baseClass("monk", "Монах", "Monk");
        monk.setCasterType(CasterType.NONE);
        monk.setWeaponProficiency(new WeaponProficiency(
                null,
                List.of(new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.RANGE),
                        new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.LIGHT)),
                null));

        assertEquals("[\"martial:light\"]", json(monk).get("weaponProficiencies").toString());
    }

    /** У мультикласса фильтры по свойству выгружаются в {@code weapons} тем же ключом. */
    @Test
    void mapsMulticlassWeaponProficiencyByProperty() {
        CharacterClass rogue = baseClass("rogue", "Плут", "Rogue");
        rogue.setCasterType(CasterType.NONE);
        MulticlassProficiency multiclass = new MulticlassProficiency();
        multiclass.setWeapon(new WeaponProficiency(
                null,
                List.of(new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.FINESSE)),
                null));
        rogue.setMulticlassProficiency(multiclass);

        assertEquals("[\"martial:finesse\"]",
                json(rogue).get("multiclassProficiencies").get("weapons").toString());
    }

    /** Основные характеристики: список из двух выводится вместе с разделителем. */
    @Test
    void mapsPrimaryAbilitiesWithDelimiter() {
        CharacterClass monk = baseClass("monk", "Монах", "Monk");
        monk.setPrimaryCharacteristics(Set.of(Ability.DEXTERITY, Ability.WISDOM));
        monk.setDelimiterPrimary(Delimiter.AND);
        monk.setCasterType(CasterType.NONE);

        JsonNode json = json(monk);
        assertEquals("[\"dexterity\",\"wisdom\"]", sortedInsensitive(json.get("primaryAbilities")));
        assertEquals("and", json.get("primaryAbilitiesDelimiter").asText());
    }

    /** Характеристики не заполнены — поля в записи не появляются пустыми. */
    @Test
    void omitsPrimaryAbilitiesWhenEmpty() {
        CharacterClass rogue = baseClass("rogue", "Плут", "Rogue");
        rogue.setCasterType(CasterType.NONE);

        JsonNode json = json(rogue);
        assertFalse(json.has("primaryAbilities"));
        assertFalse(json.has("primaryAbilitiesDelimiter"));
    }

    /**
     * Два выпуска одного подкласса (UA-версии «Арканного лучника») выводят один ключ из
     * английского названия; в записи каждый получает ключ с книгой, а умения и ресурсы
     * подкласса ссылаются на него же — иначе лист отмечал бы выбором обе строки сразу и
     * не мог отличить ресурс одного выпуска от другого.
     */
    @Test
    void disambiguatesSubclassesSharingKeyBySource() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");

        CharacterClass earlyArcher = baseClass("arcane-archer-uaasu", "Арканный лучник", "Arcane Archer");
        earlyArcher.setSource(source("UAASU"));
        earlyArcher.setFeatures(List.of(feature("arcane-shot", 3, "Магический выстрел", "Ранняя версия.")));
        ResourceCounter shots = new ResourceCounter();
        shots.setKey("arcane-shot-uses");
        shots.setName("Магические выстрелы");
        shots.setMax("2");
        shots.setRecovery(ResourceRecovery.SHORT_REST);
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(shots));
        earlyArcher.setMechanics(mechanics);

        CharacterClass lateArcher = baseClass("arcane-archer-uaau", "Арканный лучник", "Arcane Archer");
        lateArcher.setSource(source("UAAU"));
        lateArcher.setFeatures(List.of(feature("arcane-shot", 3, "Магический выстрел", "Поздняя версия.")));

        CharacterClass champion = baseClass("champion", "Чемпион", "Champion");
        champion.setFeatures(List.of(feature("improved-critical", 3, "Улучшенный критический удар", "Крит на 19.")));

        fighter.setSubclasses(List.of(earlyArcher, lateArcher, champion));

        JsonNode json = json(fighter);
        assertEquals(List.of("arcane-archer-uaasu", "arcane-archer-uaau", "champion"),
                subclassKeys(json));
        assertEquals("arcane-archer-uaasu",
                json.get("subclasses").get(0).get("features").get(0).get("subclassKey").asText());
        assertEquals("arcane-archer-uaau",
                json.get("subclasses").get(1).get("features").get(0).get("subclassKey").asText());

        JsonNode counter = json.get("counters").get(0);
        assertEquals("arcane-shot-uses", counter.get("key").asText());
        assertEquals("arcane-archer-uaasu", counter.get("subclassKey").asText());
    }

    /** Одна и та же книга дважды — ключ разводится порядковым номером, а не теряется. */
    @Test
    void numbersSubclassesSharingKeyAndSource() {
        CharacterClass fighter = baseClass("fighter", "Воин", "Fighter");
        CharacterClass first = baseClass("gladiator-1", "Гладиатор", "Gladiator");
        CharacterClass second = baseClass("gladiator-2", "Гладиатор", "Gladiator");
        fighter.setSubclasses(List.of(first, second));

        assertEquals(List.of("gladiator-phb", "gladiator-phb-2"), subclassKeys(json(fighter)));
    }

    /**
     * Подкласс, привязанный к классу дополнительной связью, выгружается внутри его записи
     * наравне с собственными; скрытый привязанный подкласс — нет.
     */
    @Test
    void exportsSubclassesLinkedByAdditionalParent() {
        CharacterClass paladin = baseClass("paladin", "Паладин", "Paladin");

        CharacterClass devotion = baseClass("oath-of-devotion", "Клятва преданности", "Oath of Devotion");
        devotion.setFeatures(List.of(feature("sacred-weapon", 3, "Священное оружие", "Свет.")));

        CharacterClass silverHand = baseClass("silver-hand", "Серебряная длань", "Silver Hand");
        silverHand.setSource(source("WOW"));
        silverHand.setFeatures(List.of(feature("light-of-silver", 3, "Свет серебра", "Свет.")));

        CharacterClass hidden = baseClass("hidden-order", "Скрытый орден", "Hidden Order");
        hidden.setHiddenEntity(true);

        paladin.setSubclasses(List.of(devotion));
        paladin.setLinkedSubclasses(Set.of(silverHand, hidden));

        JsonNode json = json(paladin);
        assertEquals(List.of("oath-of-devotion", "silver-hand"), subclassKeys(json));
        assertEquals("silver-hand",
                subclassByKey(json, "silver-hand").get("features").get(0).get("subclassKey").asText());
    }

    /** Ключи подклассов записи в порядке выгрузки — без ключей вложенных умений. */
    private List<String> subclassKeys(JsonNode json) {
        List<String> keys = new ArrayList<>();
        json.get("subclasses").forEach(subclass -> keys.add(subclass.get("key").asText()));
        return keys;
    }

    private Source source(String acronym) {
        Source source = new Source();
        source.setAcronym(acronym);
        source.setName(acronym);
        return source;
    }

    private CharacterClass baseClass(String url, String name, String english) {
        CharacterClass characterClass = new CharacterClass();
        characterClass.setUrl(url);
        characterClass.setName(name);
        characterClass.setEnglish(english);
        characterClass.setDescription("");
        Source source = new Source();
        source.setAcronym("PHB24");
        source.setName("PHB 2024");
        characterClass.setSource(source);
        characterClass.setSrdVersion("5.1");
        return characterClass;
    }

    private ClassFeature feature(String key, int level, String name, String description) {
        ClassFeature feature = new ClassFeature();
        feature.setKey(key);
        feature.setLevel(level);
        feature.setName(name);
        feature.setDescription(description);
        return feature;
    }

    /** Умение выгрузки по ключу: порядок в списке задан уровнем и от теста не зависит. */
    private JsonNode featureByKey(JsonNode features, String key) {
        for (JsonNode feature : features) {
            if (key.equals(feature.get("key").asText())) {
                return feature;
            }
        }
        throw new AssertionError("Умение не выгружено: " + key);
    }

    private ClassFeatureScaling scaling(int level, String name, String description) {
        ClassFeatureScaling scaling = new ClassFeatureScaling();
        scaling.setLevel(level);
        scaling.setName(name);
        scaling.setDescription(description);
        return scaling;
    }

    private ResourceCounter counter(String key, String max, List<CounterScaling> scaling) {
        ResourceCounter counter = new ResourceCounter();
        counter.setKey(key);
        counter.setName(key);
        counter.setMax(max);
        counter.setScaling(scaling);
        counter.setRecovery(ResourceRecovery.LONG_REST);
        return counter;
    }

    private ClassMechanics counterMechanics(ResourceCounter counter) {
        ClassMechanics mechanics = new ClassMechanics();
        mechanics.setCounters(List.of(counter));
        return mechanics;
    }

    /** Счётчик выгрузки по ключу. */
    private JsonNode counterByKey(JsonNode counters, String key) {
        for (JsonNode counter : counters) {
            if (key.equals(counter.get("key").asText())) {
                return counter;
            }
        }
        throw new AssertionError("Счётчик не выгружен: " + key);
    }
}
