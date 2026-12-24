package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.common.dictionary.Coin;
import club.ttg.dnd5.domain.common.dictionary.DamageType;
import club.ttg.dnd5.domain.common.dictionary.Dice;
import club.ttg.dnd5.domain.common.dictionary.Rarity;
import club.ttg.dnd5.domain.common.dictionary.WeaponCategory;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.model.Roll;
import club.ttg.dnd5.domain.common.dictionary.ArmorCategory;
import club.ttg.dnd5.domain.item.model.Armor;
import club.ttg.dnd5.domain.item.model.Item;
import club.ttg.dnd5.domain.item.model.ItemContainer;
import club.ttg.dnd5.domain.item.model.ItemCategory;
import club.ttg.dnd5.domain.item.model.ItemType;
import club.ttg.dnd5.domain.item.model.weapon.Damage;
import club.ttg.dnd5.domain.item.model.weapon.DamagePart;
import club.ttg.dnd5.domain.item.model.weapon.Weapon;
import club.ttg.dnd5.domain.item.repository.ItemRepository;
import club.ttg.dnd5.domain.magic.model.Attunement;
import club.ttg.dnd5.domain.magic.model.MagicItem;
import club.ttg.dnd5.domain.magic.model.MagicItemBonuses;
import club.ttg.dnd5.domain.magic.model.MagicItemCategory;
import club.ttg.dnd5.domain.magic.model.mechanics.MagicItemActivation;
import club.ttg.dnd5.domain.magic.model.mechanics.MagicItemMechanics;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgMagicItem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VttgMagicItemMapperTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ItemRepository itemRepository = mock(ItemRepository.class);
    private final VttgMagicItemMapper mapper = new VttgMagicItemMapper(
            new VttgMarkupConverter(objectMapper),
            itemRepository,
            new VttgItemMapper(new VttgMarkupConverter(objectMapper),
            new VttgEquipmentMapper(new VttgMarkupConverter(objectMapper), mock(ItemRepository.class))));

    /** Эталон SRD-бэкапа: id = "{kebab url}-{sourceKey}", type/equipmentCategory/section/флаги магичности. */
    @Test
    void mapsMagicItemToSrdBackupFormat() {
        VttgMagicItem result = mapper.toVttg(wandOfFear());

        assertEquals("wand-of-fear-dmg", result.getId());
        assertEquals("Жезл страха", result.getName());
        assertEquals("Wand of Fear", result.getNameEn());
        assertEquals("equipment", result.getType());
        assertEquals("Снаряжение", result.getTypeLabel());
        assertEquals("wand", result.getEquipmentCategory());
        assertEquals("wands", result.getSection());
        assertEquals("rare", result.getRarity());
        // Стоимость — по таблице редкости: редкий → 4000 зм.
        assertEquals("4000 зм", result.getCost());
        assertEquals("required", result.getMagicAttunement());
        assertEquals("dmg", result.getSourceKey());
        assertTrue(result.isMagical());
        assertTrue(result.isSRD());
        assertTrue(result.isReadOnly());
    }

    /** Источник в url не дублируется в id: "adamantine-armor-dmg" остаётся как есть. */
    /** Хранилище магического предмета: своё поле записи, невесомость отдаётся true. */
    @Test
    void exportsContainer() {
        MagicItem bag = new MagicItem();
        bag.setUrl("bag-of-holding-dmg");
        bag.setCategory(MagicItemCategory.SUBJECT);
        Source source = new Source();
        source.setAcronym("DMG");
        bag.setSource(source);
        bag.setContainer(new ItemContainer(500.0, true));

        JsonNode container = objectMapper.valueToTree(mapper.toVttg(bag)).get("container");
        assertEquals(500, container.get("capacityWeight").asInt());
        assertTrue(container.get("weightless").asBoolean());

        bag.setContainer(null);
        assertFalse(objectMapper.valueToTree(mapper.toVttg(bag)).has("container"));
    }

    @Test
    void doesNotDuplicateSourceSuffixAlreadyPresentInUrl() {
        MagicItem item = new MagicItem();
        item.setUrl("adamantine-armor-dmg");
        item.setCategory(MagicItemCategory.ARMOR);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        VttgMagicItem result = mapper.toVttg(item);

        assertEquals("adamantine-armor-dmg", result.getId());
        assertEquals("equipment", result.getType());
        assertEquals("armor", result.getSection());
        // Класс брони в модели не задан — equipmentCategory опускается.
        assertNull(result.getEquipmentCategory());
    }

    /** Магическое оружие отдаётся родным типом "weapon" в листе "weapons". */
    @Test
    void mapsMagicWeaponToWeaponType() {
        MagicItem item = new MagicItem();
        item.setUrl("flame-tongue");
        item.setCategory(MagicItemCategory.WEAPON);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        VttgMagicItem result = mapper.toVttg(item);

        assertEquals("flame-tongue-dmg", result.getId());
        assertEquals("weapon", result.getType());
        assertEquals("Оружие", result.getTypeLabel());
        assertEquals("weapons", result.getSection());
        assertNull(result.getEquipmentCategory());
    }

    /**
     * Зелье: условие «при использовании» само делает запись расходуемой — применение
     * тратит единицу, последнее зелье уходит из инвентаря. Без признака VTTG считал
     * зелье надетым предметом и не тратил его.
     */
    @Test
    void marksConsumableByActivation() {
        MagicItem item = new MagicItem();
        item.setUrl("potion-of-healing");
        item.setName("Зелье лечения");
        item.setCategory(MagicItemCategory.POTION);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);
        MagicItemMechanics mechanics = new MagicItemMechanics();
        mechanics.setActivation(MagicItemActivation.CONSUMED);
        item.setMechanics(mechanics);

        assertEquals(Boolean.TRUE, mapper.toVttg(item).getConsumable());
    }

    /**
     * Зелье уходит своей категорией {@code potion} (значок колбы в VTTG) в свой лист «Зелья».
     * Свиток остаётся чудесным предметом.
     */
    @Test
    void mapsPotionIntoPotionsSection() {
        MagicItem potion = new MagicItem();
        potion.setUrl("potion-of-healing");
        potion.setName("Зелье лечения");
        potion.setCategory(MagicItemCategory.POTION);
        Source source = new Source();
        source.setAcronym("DMG");
        potion.setSource(source);

        VttgMagicItem potionResult = mapper.toVttg(potion);
        assertEquals("equipment", potionResult.getType());
        assertEquals("potion", potionResult.getEquipmentCategory());
        assertEquals("potions", potionResult.getSection());

        MagicItem scroll = new MagicItem();
        scroll.setUrl("spell-scroll");
        scroll.setName("Свиток заклинания");
        scroll.setCategory(MagicItemCategory.SCROLL);
        scroll.setSource(source);

        VttgMagicItem scrollResult = mapper.toVttg(scroll);
        assertEquals("wondrous", scrollResult.getEquipmentCategory());
        assertEquals("wondrous", scrollResult.getSection());
    }

    /** Галочка «Расходуемый» работает и без условия применения. */
    @Test
    void marksConsumableByFlag() {
        MagicItem item = new MagicItem();
        item.setUrl("dust-of-disappearance");
        item.setName("Пыль исчезновения");
        item.setCategory(MagicItemCategory.SUBJECT);
        item.setConsumable(true);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        assertEquals(Boolean.TRUE, mapper.toVttg(item).getConsumable());
    }

    /**
     * Надетый предмет не расходуется и не работает «при себе»: обоих признаков в выгрузке
     * нет вовсе.
     */
    @Test
    void keepsWornItemNotConsumable() {
        MagicItem item = wandOfFear();
        MagicItemMechanics mechanics = new MagicItemMechanics();
        mechanics.setActivation(MagicItemActivation.WORN);
        item.setMechanics(mechanics);

        VttgMagicItem result = mapper.toVttg(item);

        assertNull(result.getConsumable());
        assertFalse(objectMapper.valueToTree(result).has("consumable"));
        assertFalse(objectMapper.valueToTree(result).has("activeWhenCarried"));
    }

    /** «При себе» уезжает признаком: эффекты работают без отметки «надет». */
    @Test
    void marksCarriedItemActiveWhenCarried() {
        MagicItem item = wandOfFear();
        MagicItemMechanics mechanics = new MagicItemMechanics();
        mechanics.setActivation(MagicItemActivation.CARRIED);
        item.setMechanics(mechanics);

        assertEquals(Boolean.TRUE, mapper.toVttg(item).getActiveWhenCarried());
    }

    /** Доспешные поля опускаются для не-брони — как в эталоне (жезл). */
    @Test
    void omitsArmorOnlyFieldsForNonArmorItems() {
        JsonNode json = objectMapper.valueToTree(mapper.toVttg(wandOfFear()));

        assertFalse(json.has("baseArmorAC"));
        assertFalse(json.has("maxDexBonus"));
        assertFalse(json.has("stealthDisadvantage"));
        assertFalse(json.has("strengthRequirement"));
    }

    /** Боевые поля и вес магического оружия выводятся из базового предмета по clarification. */
    @Test
    void derivesWeaponMechanicsFromBaseItemByClarification() {
        when(itemRepository.findBaseByNameForVttgExport(anyString())).thenReturn(List.of(longsword()));

        MagicItem item = new MagicItem();
        item.setUrl("flame-tongue");
        item.setName("Огненный язык");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setClarification("Длинный меч");
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        JsonNode json = objectMapper.valueToTree(mapper.toVttg(item));
        assertEquals("weapon", json.get("type").asText());
        assertEquals("longsword", json.get("baseType").asText());
        assertEquals("martial", json.get("weaponCategory").asText());
        assertEquals("1к8", json.get("damageParts").get(0).get("formula").asText());
        assertEquals("slashing", json.get("damageParts").get(0).get("type").asText());
        assertEquals(3.0, json.get("weight").asDouble());
    }

    private Item longsword() {
        Item base = new Item();
        base.setUrl("longsword");
        base.setName("Длинный меч");
        base.setEnglish("Longsword");
        base.setDescription("");
        base.setWeight(3.0);
        base.setCategory(ItemCategory.WEAPON);
        Weapon weapon = new Weapon();
        weapon.setCategory(WeaponCategory.MATERIAL_MELEE);
        Damage damage = new Damage();
        Roll roll = new Roll();
        roll.setDiceCount((short) 1);
        roll.setDice(Dice.d8);
        damage.setRoll(roll);
        damage.setType(DamageType.SLASHING);
        weapon.setDamage(damage);
        base.setWeapon(weapon);
        Source source = new Source();
        source.setAcronym("PHB");
        base.setSource(source);
        return base;
    }

    /** Бонус «+N» из названия попадает в magicBonus; без бонуса поле опускается. */
    @Test
    void parsesMagicBonusFromName() {
        MagicItem item = new MagicItem();
        item.setUrl("plate-armor-plus-1");
        item.setName("Латы, +1");
        item.setCategory(MagicItemCategory.ARMOR);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        assertEquals(1, mapper.toVttg(item).getMagicBonus());
        assertNull(mapper.toVttg(wandOfFear()).getMagicBonus());
    }

    /**
     * Бонусы из мастерской важнее разбора названия: у оружия в magicBonus идёт бонус к атаке,
     * у остального — бонус к КД. Пустые бонусы оставляют прежний вывод из названия.
     */
    @Test
    void prefersExplicitBonusesOverName() {
        Source source = new Source();
        source.setAcronym("DMG");

        MagicItem weapon = new MagicItem();
        weapon.setUrl("shortsword-plus-1");
        weapon.setName("Короткий меч, +1");
        weapon.setCategory(MagicItemCategory.WEAPON);
        weapon.setSource(source);
        weapon.setBonuses(bonuses(2, 2, 0));

        assertEquals(2, mapper.toVttg(weapon).getMagicBonus());

        MagicItem cloak = new MagicItem();
        cloak.setUrl("cloak-of-protection");
        cloak.setName("Плащ защиты");
        cloak.setCategory(MagicItemCategory.SUBJECT);
        cloak.setSource(source);
        cloak.setBonuses(bonuses(0, 0, 1));

        assertEquals(1, mapper.toVttg(cloak).getMagicBonus());

        // Все нули — своего бонуса нет, работает прежний разбор названия.
        MagicItem empty = wandOfFear();
        empty.setBonuses(bonuses(0, 0, 0));

        assertNull(mapper.toVttg(empty).getMagicBonus());
    }

    private MagicItemBonuses bonuses(int attack, int damage, int armorClass) {
        MagicItemBonuses value = new MagicItemBonuses();
        value.setAttack(attack);
        value.setDamage(damage);
        value.setArmorClass(armorClass);
        return value;
    }

    /** Магический предмет с varies-редкостью получает минимальную упомянутую редкость, а не "none". */
    @Test
    void derivesRarityFromVariesText() {
        MagicItem item = new MagicItem();
        item.setUrl("ioun-stone");
        item.setName("Камень Йоун");
        item.setCategory(MagicItemCategory.SUBJECT);
        item.setRarity(Rarity.VARIES);
        item.setVaries("редкость варьируется: необычный, редкий, очень редкий или легендарный");
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        // «необычный» — минимальная упомянутая редкость; существительное «редкость» не считается за rare.
        VttgMagicItem result = mapper.toVttg(item);
        assertEquals("uncommon", result.getRarity());
        // Стоимость берётся по той же выведенной редкости: необычный → 400 зм.
        assertEquals("400 зм", result.getCost());
    }

    /** Несколько баз в clarification («полулаты или латы») раскрываются в отдельные предметы с подменой слова в названии. */
    @Test
    void splitsMultipleBaseItemsIntoSeparateEntries() {
        when(itemRepository.findBaseByNameForVttgExport("латы")).thenReturn(List.of(plate()));
        when(itemRepository.findBaseByNameForVttgExport("полулаты")).thenReturn(List.of(halfPlate()));

        MagicItem item = new MagicItem();
        item.setUrl("dwarven-plate");
        item.setName("Латы дварфов");
        item.setCategory(MagicItemCategory.ARMOR);
        item.setClarification("полулаты или латы");
        item.setRarity(Rarity.VERY_RARE);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        assertEquals(2, variants.size());
        // База, совпадающая с названием: имя и url (а значит id) не меняются.
        VttgMagicItem plate = byName(variants, "Латы дварфов");
        assertEquals("dwarven-plate-dmg", plate.getId());
        assertEquals("41500 зм", plate.getCost()); // 40000 (очень редкий) + 1500 (латы)
        // Дополнительная база: слово в названии заменено, id получает суффикс url базы.
        VttgMagicItem half = byName(variants, "Полулаты дварфов");
        assertEquals("dwarven-plate-half-plate-dmg", half.getId());
        assertEquals("40750 зм", half.getCost()); // 40000 + 750 (полулаты)
    }

    /** Один базовый предмет в clarification не расщепляется — ровно одна запись. */
    @Test
    void doesNotSplitSingleBaseItem() {
        MagicItem item = new MagicItem();
        item.setUrl("flame-tongue");
        item.setName("Огненный язык");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setClarification("Длинный меч");
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        assertEquals(1, mapper.toVttgVariants(item, new HashMap<>()).size());
    }

    /**
     * У всех записей раскрытия страница-источник одна — родительская: только по ней VTTG найдёт
     * цель ссылки. Отличить якорь от производных даёт {@code srcVariant}.
     */
    @Test
    void variantsShareParentSourcePageIdentity() {
        when(itemRepository.findBaseByNameForVttgExport("латы")).thenReturn(List.of(plate()));
        when(itemRepository.findBaseByNameForVttgExport("полулаты")).thenReturn(List.of(halfPlate()));

        MagicItem item = new MagicItem();
        item.setUrl("dwarven-plate");
        item.setName("Латы дварфов");
        item.setCategory(MagicItemCategory.ARMOR);
        item.setClarification("полулаты или латы");
        item.setRarity(Rarity.VERY_RARE);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        VttgMagicItem anchor = byName(variants, "Латы дварфов");
        assertEquals("magic-items", anchor.getSrcSection());
        assertEquals("dwarven-plate", anchor.getSrcUrl());
        assertNull(anchor.getSrcVariant());

        VttgMagicItem derived = byName(variants, "Полулаты дварфов");
        assertEquals("dwarven-plate", derived.getSrcUrl());
        assertEquals(Boolean.TRUE, derived.getSrcVariant());
        // id разошёлся с адресом страницы — по нему ссылку не разрешить.
        assertEquals("dwarven-plate-half-plate-dmg", derived.getId());
    }

    /** Нерасщеплённый предмет — сам себе страница-источник, флага варианта нет. */
    @Test
    void plainItemIsItsOwnSourcePage() {
        VttgMagicItem wand = mapper.toVttgVariants(wandOfFear(), new HashMap<>()).getFirst();

        assertEquals("magic-items", wand.getSrcSection());
        assertEquals("wand-of-fear", wand.getSrcUrl());
        assertNull(wand.getSrcVariant());
        assertEquals("wand-of-fear-dmg", wand.getId());
    }

    private VttgMagicItem byName(List<VttgMagicItem> variants, String name) {
        return variants.stream()
                .filter(v -> name.equals(v.getName()))
                .findFirst()
                .orElseThrow();
    }

    private Item plate() {
        return armor("plate", "Латы", "Plate", "1500");
    }

    private Item halfPlate() {
        return armor("half-plate", "Полулаты", "Half Plate", "750");
    }

    private Item armor(String url, String name, String english, String cost) {
        Item base = new Item();
        base.setUrl(url);
        base.setName(name);
        base.setEnglish(english);
        base.setDescription("");
        base.setWeight(0.0);
        base.setCost(cost);
        base.setCoin(Coin.GC);
        base.setCategory(ItemCategory.ARMOR);
        base.setArmor(new Armor());
        Source source = new Source();
        source.setAcronym("PHB");
        base.setSource(source);
        return base;
    }

    /** Если clarification указывает на конкретный немагический предмет — его стоимость прибавляется к цене редкости. */
    @Test
    void addsBaseItemCostToRarityCost() {
        Item longsword = longsword();
        longsword.setCost("15");
        longsword.setCoin(Coin.GC);
        when(itemRepository.findBaseByNameForVttgExport(anyString())).thenReturn(List.of(longsword));

        MagicItem item = new MagicItem();
        item.setUrl("longsword-plus-1");
        item.setName("Длинный меч, +1");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setClarification("Длинный меч");
        item.setRarity(Rarity.RARE);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        // 4000 (редкий) + 15 (длинный меч) = 4015 зм.
        assertEquals("4015 зм", mapper.toVttg(item).getCost());
    }

    /** Номинал монеты базового предмета приводится к золоту перед сложением. */
    @Test
    void convertsBaseItemCoinToGold() {
        Item longsword = longsword();
        longsword.setCost("5");
        longsword.setCoin(Coin.SC); // 5 см = 0.5 зм
        when(itemRepository.findBaseByNameForVttgExport(anyString())).thenReturn(List.of(longsword));

        MagicItem item = new MagicItem();
        item.setUrl("club-plus-1");
        item.setName("Дубинка, +1");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setClarification("Дубинка");
        item.setRarity(Rarity.UNCOMMON);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        // 400 (необычный) + 0.5 (5 см) = 400.5 зм.
        assertEquals("400.5 зм", mapper.toVttg(item).getCost());
    }

    /** Стоимость выставляется по таблице «Редкость и цена» для каждого уровня редкости. */
    @Test
    void setsCostFromRarityTable() {
        assertEquals("100 зм", costForRarity(Rarity.COMMON));
        assertEquals("400 зм", costForRarity(Rarity.UNCOMMON));
        assertEquals("4000 зм", costForRarity(Rarity.RARE));
        assertEquals("40000 зм", costForRarity(Rarity.VERY_RARE));
        assertEquals("200000 зм", costForRarity(Rarity.LEGENDARY));
    }

    /** Артефакт бесценен — цена редкости не подставляется, остаётся стоимость базы (здесь — пусто). */
    @Test
    void leavesArtifactCostUnsetAsPriceless() {
        assertEquals("", costForRarity(Rarity.ARTIFACT));
    }

    private String costForRarity(Rarity rarity) {
        MagicItem item = new MagicItem();
        item.setUrl("test-item");
        item.setName("Тестовый предмет");
        item.setCategory(MagicItemCategory.SUBJECT);
        item.setRarity(rarity);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);
        return mapper.toVttg(item).getCost();
    }

    /** У магического предмета без распознаваемой редкости — дефолт, но не "none". */
    @Test
    void fallsBackToConcreteRarityWhenNotDeterminable() {
        MagicItem item = new MagicItem();
        item.setUrl("spell-scroll");
        item.setName("Свиток заклинания");
        item.setCategory(MagicItemCategory.SCROLL);
        // rarity не задана и varies нет — но isMagical=true, поэтому "none" недопустим.
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        VttgMagicItem result = mapper.toVttg(item);
        String rarity = result.getRarity();
        assertEquals("uncommon", rarity);
        assertFalse("none".equals(rarity));
        // Дефолт «uncommon» определяет и стоимость: 400 зм.
        assertEquals("400 зм", result.getCost());
    }

    /** nameEn чистится от обрамляющих пробелов/запятых. */
    @Test
    void cleansNameEn() {
        MagicItem item = new MagicItem();
        item.setUrl("perfume-of-bewitching");
        item.setName("Духи очарования");
        item.setEnglish("  Perfume of Bewitching");
        item.setCategory(MagicItemCategory.SUBJECT);
        item.setRarity(Rarity.COMMON);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        assertEquals("Perfume of Bewitching", mapper.toVttg(item).getNameEn());
    }

    /** Явно связанный немагический предмет задаёт вес и стоимость (приоритет над clarification, для любой категории). */
    @Test
    void usesLinkedItemForWeightAndCost() {
        Item longsword = longsword();
        longsword.setCost("15");
        longsword.setCoin(Coin.GC);

        MagicItem item = new MagicItem();
        item.setUrl("flame-tongue");
        item.setName("Огненный язык");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setRarity(Rarity.RARE);
        item.setItems(Set.of(longsword));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        JsonNode json = objectMapper.valueToTree(mapper.toVttg(item));
        // Вес — у связанного предмета; стоимость — цена редкости + стоимость базы.
        assertEquals(3.0, json.get("weight").asDouble());
        assertEquals("4015 зм", json.get("cost").asText()); // 4000 (редкий) + 15 (длинный меч)
    }

    /** Несколько связанных видов оружия раскрываются в отдельные записи с подменой слова в названии. */
    @Test
    void splitsByLinkedWeapons() {
        Item longsword = longsword();
        Item shortsword = shortsword();

        MagicItem item = new MagicItem();
        item.setUrl("sword-of-vengeance");
        item.setName("Длинный меч мести");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setRarity(Rarity.RARE);
        item.setItems(Set.of(longsword, shortsword));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        assertEquals(2, variants.size());
        // База, совпадающая с названием — имя и url (id) не меняются.
        VttgMagicItem main = byName(variants, "Длинный меч мести");
        assertEquals("sword-of-vengeance-dmg", main.getId());
        // Дополнительная база — слово в названии заменено, id получает суффикс url базы.
        VttgMagicItem variant = byName(variants, "Короткий меч мести");
        assertEquals("sword-of-vengeance-shortsword-dmg", variant.getId());
    }

    /** Один связанный предмет не расщепляется — ровно одна запись. */
    @Test
    void doesNotSplitSingleLinkedItem() {
        MagicItem item = new MagicItem();
        item.setUrl("flame-tongue");
        item.setName("Огненный язык");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setRarity(Rarity.RARE);
        item.setItems(Set.of(longsword()));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        assertEquals(1, mapper.toVttgVariants(item, new HashMap<>()).size());
    }

    /** Один связанный предмет: стоимость = стоимость связанного + цена по редкости; название не меняется. */
    @Test
    void singleLinkedItemSetsCostByFormula() {
        MagicItem item = new MagicItem();
        item.setUrl("dwarven-plate");
        item.setName("Латы дварфов");
        item.setCategory(MagicItemCategory.ARMOR);
        item.setRarity(Rarity.VERY_RARE);
        item.setItems(Set.of(plate())); // Латы, 1500 зм
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());
        assertEquals(1, variants.size());
        assertEquals("Латы дварфов", variants.get(0).getName());
        // 40000 (очень редкий) + 1500 (латы) = 41500 зм.
        assertEquals("41500 зм", variants.get(0).getCost());
    }

    /** Несколько связанных предметов: по записи на каждый, со сменой слова в названии (регистр сохраняется). */
    @Test
    void splitsMultipleLinkedItemsByName() {
        Item chainMail = armorWithCategory("chain-mail", "Кольчуга", "Chain Mail", "75", ArmorCategory.HEAVY);
        Item chainShirt =
                armorWithCategory("chain-shirt", "Кольчужная рубаха", "Chain Shirt", "50", ArmorCategory.MEDIUM);

        MagicItem item = new MagicItem();
        item.setUrl("elven-chain");
        item.setName("Эльфийская кольчуга");
        item.setCategory(MagicItemCategory.ARMOR);
        item.setRarity(Rarity.RARE);
        item.setItems(Set.of(chainMail, chainShirt));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        assertEquals(2, variants.size());
        VttgMagicItem mail = byName(variants, "Эльфийская кольчуга");
        assertEquals("elven-chain-dmg", mail.getId());
        // Слово «кольчуга» строчное в названии — замена тоже строчная.
        VttgMagicItem shirt = byName(variants, "Эльфийская кольчужная рубаха");
        assertEquals("elven-chain-chain-shirt-dmg", shirt.getId());
    }

    /** База не названа в самом предмете («Адамантитовое оружие») — она дописывается в скобках в обоих языках. */
    @Test
    void appendsBaseToEnglishNameOfVariant() {
        Item longsword = longsword();
        longsword.setEnglish("Longsword");
        Item shortsword = shortsword();
        shortsword.setEnglish("Shortsword");

        MagicItem item = new MagicItem();
        item.setUrl("adamantine-weapon");
        item.setName("Адамантитовое оружие");
        item.setEnglish("Adamantine Weapon");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setRarity(Rarity.UNCOMMON);
        item.setItems(Set.of(longsword, shortsword));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        assertEquals(2, variants.size());
        assertEquals("Adamantine Weapon (Longsword)",
                byName(variants, "Адамантитовое оружие (Длинный меч)").getNameEn());
        assertEquals("Adamantine Weapon (Shortsword)",
                byName(variants, "Адамантитовое оружие (Короткий меч)").getNameEn());
    }

    /** База названа в предмете — в английском названии её слово подменяется, как и в русском. */
    @Test
    void replacesBaseInEnglishNameOfLinkedVariant() {
        Item chainMail = armorWithCategory("chain-mail", "Кольчуга", "Chain Mail", "75", ArmorCategory.HEAVY);
        Item chainShirt =
                armorWithCategory("chain-shirt", "Кольчужная рубаха", "Chain Shirt", "50", ArmorCategory.MEDIUM);

        MagicItem item = new MagicItem();
        item.setUrl("elven-chain");
        item.setName("Эльфийская кольчуга");
        item.setEnglish("Elven Chain Mail");
        item.setCategory(MagicItemCategory.ARMOR);
        item.setRarity(Rarity.UNCOMMON);
        item.setItems(Set.of(chainMail, chainShirt));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        assertEquals("Elven Chain Mail", byName(variants, "Эльфийская кольчуга").getNameEn());
        assertEquals("Elven Chain Shirt", byName(variants, "Эльфийская кольчужная рубаха").getNameEn());
    }

    /** Базы из уточнения: слово «Armor», которого нет в названии предмета, подмене не мешает. */
    @Test
    void replacesBaseInEnglishNameOfClarificationVariant() {
        when(itemRepository.findBaseByNameForVttgExport("латы"))
                .thenReturn(List.of(armor("plate", "Латы", "Plate Armor", "1500")));
        when(itemRepository.findBaseByNameForVttgExport("полулаты"))
                .thenReturn(List.of(armor("half-plate", "Полулаты", "Half Plate Armor", "750")));

        MagicItem item = new MagicItem();
        item.setUrl("dwarven-plate");
        item.setName("Латы дварфов");
        item.setEnglish("Dwarven Plate");
        item.setCategory(MagicItemCategory.ARMOR);
        item.setRarity(Rarity.UNCOMMON);
        item.setClarification("полулаты или латы");
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        assertEquals("Dwarven Plate", byName(variants, "Латы дварфов").getNameEn());
        assertEquals("Dwarven Half Plate", byName(variants, "Полулаты дварфов").getNameEn());
    }

    /** Без английского названия у базы вариант остаётся без него: половинчатое имя хуже пустого. */
    @Test
    void leavesEnglishNameEmptyWhenBaseHasNone() {
        Item longsword = longsword();
        longsword.setEnglish(null);
        Item shortsword = shortsword();
        shortsword.setEnglish("Shortsword");

        MagicItem item = new MagicItem();
        item.setUrl("adamantine-weapon");
        item.setName("Адамантитовое оружие");
        item.setEnglish("Adamantine Weapon");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setRarity(Rarity.UNCOMMON);
        item.setItems(Set.of(longsword, shortsword));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        assertNull(byName(variants, "Адамантитовое оружие (Длинный меч)").getNameEn());
    }

    /**
     * Адамантиновый шаблон — правило «любой доспех из адамантина», а не предмет. В
     * компендиум идут конкретные предметы по связанным базам: их характеристики,
     * название приставкой и эффект шаблона (иммунитет к критам).
     */
    @Test
    void expandsAdamantineTemplateByLinkedBases() {
        MagicItem item = new MagicItem();
        item.setUrl("adamantine-armor");
        item.setName("Адамантиновый доспех");
        item.setEnglish("Adamantine Armor");
        item.setCategory(MagicItemCategory.ARMOR);
        item.setRarity(Rarity.UNCOMMON);
        item.setAdamantine(true);
        item.setItems(Set.of(plate(), halfPlate()));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        assertEquals(2, variants.size());

        VttgMagicItem fromPlate = byName(variants, "Латы из адамантина");
        assertEquals("adamantine-armor-plate-dmg", fromPlate.getId());
        assertEquals("Plate (adamantine)", fromPlate.getNameEn());
        assertTrue(fromPlate.isAdamantine());
        assertEquals("uncommon", fromPlate.getRarity());

        // Характеристики — базы: у шаблона своих нет
        JsonNode json = objectMapper.valueToTree(fromPlate);
        assertEquals("plate", json.get("baseType").asText());
        // Стоимость — базы (1500) плюс цена по редкости необычного предмета (400)
        assertEquals("1900 зм", json.get("cost").asText());

        assertEquals(
                "adamantine-armor-half-plate-dmg",
                byName(variants, "Полулаты из адамантина").getId());
    }

    /**
     * Шаблон без связанных предметов раскрывать не во что: запись без класса брони в
     * компендиуме бесполезна, поэтому не экспортируется вовсе.
     */
    @Test
    void skipsTemplateWithoutLinkedBases() {
        MagicItem item = new MagicItem();
        item.setUrl("adamantine-weapon");
        item.setName("Адамантиновое оружие");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setRarity(Rarity.UNCOMMON);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        assertTrue(mapper.toVttgVariants(item, new HashMap<>()).isEmpty());
        assertEquals(List.of(), mapper.toVttgPayload(item, new HashMap<>()));
    }

    /**
     * Магические стрелы заведены оружием, но уходят боеприпасом: снаряжением к обычным
     * стрелам, без урона и прочих боевых полей. Оружие без урона система дорисовывала
     * «1к6 рубящего в ближнем бою», а в справочнике урона у стрел нет.
     */
    @Test
    void mapsMagicArrowsAsAmmunition() {
        MagicItem item = magicArrow("arrow-1", "Стрела +1",
                ammunition("arrow-phb", "Стрела", 0.05, "5", Coin.CC));

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());
        assertEquals(1, variants.size());

        VttgMagicItem result = variants.get(0);
        assertEquals("equipment", result.getType());
        assertEquals("Снаряжение", result.getTypeLabel());
        assertEquals("gear", result.getSection());
        assertEquals("adventurer-equipment", result.getEquipmentCategory());
        assertEquals(1, result.getMagicBonus());
        assertEquals(Boolean.TRUE, result.getConsumable());
        assertTrue(result.isMagical());

        JsonNode json = objectMapper.valueToTree(result);
        assertFalse(json.has("damageParts"));
        assertFalse(json.has("weaponCategory"));
        assertFalse(json.has("rangeType"));
        assertFalse(json.has("weaponProperties"));
        assertFalse(json.has("damageBonus"));
        assertEquals(0.05, json.get("weight").asDouble());
        assertEquals("400.05 зм", json.get("cost").asText()); // 400 (необычный) + 5 мм (стрела)
    }

    /**
     * «Стрелы +1» на пачке нужны сайту, но не компендиуму: пачка туда не идёт, и её
     * магическая версия тоже — её место занимает штучная «Стрела +1».
     */
    @Test
    void skipsMagicItemLinkedOnlyToSkippedBundle() {
        MagicItem item = magicArrow("arrows-1", "Стрелы +1",
                ammunition("arrows-phb", "Стрелы", 1.0, "1", Coin.GC));

        assertTrue(mapper.toVttgVariants(item, new HashMap<>()).isEmpty());
        assertEquals(List.of(), mapper.toVttgPayload(item, new HashMap<>()));
    }

    private MagicItem magicArrow(String url, String name, Item base) {
        MagicItem item = new MagicItem();
        item.setUrl(url);
        item.setName(name);
        item.setCategory(MagicItemCategory.WEAPON);
        item.setRarity(Rarity.UNCOMMON);
        item.setBonuses(bonuses(1, 1, 0));
        item.setItems(Set.of(base));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);
        return item;
    }

    /**
     * Боеприпас без связанной базы узнаётся по уточнению «любой боеприпас» и расходуется,
     * даже если галочка не стоит: зарядить в оружие можно только расходуемый предмет.
     */
    @Test
    void mapsAnyAmmunitionClarificationAsAmmunition() {
        MagicItem item = new MagicItem();
        item.setUrl("walloping-ammunition");
        item.setName("Опрокидывающий боеприпас");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setClarification("любой боеприпас");
        item.setRarity(Rarity.COMMON);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        VttgMagicItem result = mapper.toVttg(item);

        assertEquals("equipment", result.getType());
        assertEquals("gear", result.getSection());
        assertEquals(Boolean.TRUE, result.getConsumable());
    }

    /** Слово «боеприпасы» в уточнении не делает оружие боеприпасом. */
    @Test
    void keepsWeaponWithAmmunitionPropertyInClarification() {
        MagicItem item = new MagicItem();
        item.setUrl("repeating-shot");
        item.setName("Повторяющийся выстрел");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setClarification("любое простое или воинское со свойством боеприпасы");
        item.setRarity(Rarity.UNCOMMON);
        Source source = new Source();
        source.setAcronym("EFA");
        item.setSource(source);

        VttgMagicItem result = mapper.toVttg(item);

        assertEquals("weapon", result.getType());
        assertEquals("weapons", result.getSection());
        assertNull(result.getConsumable());
    }

    /**
     * Шаблон не раскрывается по пачке: «Стрелы из адамантина» повторили бы «Стрелу из
     * адамантина», как и сама пачка — штучную стрелу.
     */
    @Test
    void doesNotExpandTemplateByAmmunitionBundle() {
        MagicItem item = new MagicItem();
        item.setUrl("adamantine-weapon");
        item.setName("Адамантиновое оружие");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setRarity(Rarity.UNCOMMON);
        item.setAdamantine(true);
        item.setItems(Set.of(
                ammunition("arrow-phb", "Стрела", 0.05, "5", Coin.CC),
                ammunition("arrows-phb", "Стрелы", 1.0, "1", Coin.GC)));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());

        assertEquals(1, variants.size());
        assertEquals("Стрела из адамантина", variants.get(0).getName());
        assertEquals("gear", variants.get(0).getSection());
    }

    private Item ammunition(String url, String name, Double weight, String cost, Coin coin) {
        Item base = new Item();
        base.setUrl(url);
        base.setName(name);
        base.setDescription("");
        base.setWeight(weight);
        base.setCost(cost);
        base.setCoin(coin);
        base.setCategory(ItemCategory.ITEM);
        base.setTypes(Set.of(ItemType.AMMUNITION));
        base.setConsumable(true);
        // Как в справочнике: объект оружия у стрел есть, но пустой
        base.setWeapon(new Weapon());
        Source source = new Source();
        source.setAcronym("PHB");
        base.setSource(source);
        return base;
    }

    /** Предмет с варьирующейся редкостью и искусственные варианты «+1/+2/+3» не экспортируются. */
    @Test
    void excludesVariesItemAndDerivedBonusVariantsFromExport() {
        MagicItem item = new MagicItem();
        item.setUrl("armor-plus");
        item.setName("Доспех, +1, +2 или +3");
        item.setCategory(MagicItemCategory.ARMOR);
        item.setRarity(Rarity.VARIES);
        item.setItems(Set.of(plate())); // Латы, 1500 зм
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        List<VttgMagicItem> variants = mapper.toVttgVariants(item, new HashMap<>());
        assertTrue(variants.isEmpty());
        assertEquals(List.of(), mapper.toVttgPayload(item, new HashMap<>()));
    }

    private Item armorWithCategory(String url, String name, String english, String cost, ArmorCategory category) {
        Item base = armor(url, name, english, cost);
        base.getArmor().setCategory(category);
        return base;
    }

    private Item shortsword() {
        Item base = new Item();
        base.setUrl("shortsword");
        base.setName("Короткий меч");
        base.setEnglish("Shortsword");
        base.setDescription("");
        base.setWeight(2.0);
        base.setCategory(ItemCategory.WEAPON);
        Weapon weapon = new Weapon();
        weapon.setCategory(WeaponCategory.MATERIAL_MELEE);
        Damage damage = new Damage();
        Roll roll = new Roll();
        roll.setDiceCount((short) 1);
        roll.setDice(Dice.d6);
        damage.setRoll(roll);
        damage.setType(DamageType.PIERCING);
        weapon.setDamage(damage);
        base.setWeapon(weapon);
        Source source = new Source();
        source.setAcronym("PHB");
        base.setSource(source);
        return base;
    }

    /** Собственный урон магии дописывается к броску базового оружия, а не заменяет его. */
    @Test
    void appendsOwnDamagePartsToBaseWeaponParts() {
        when(itemRepository.findBaseByNameForVttgExport(anyString())).thenReturn(List.of(longsword()));

        MagicItem item = new MagicItem();
        item.setUrl("flame-tongue");
        item.setName("Огненный язык");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setClarification("Длинный меч");
        item.setDamageParts(List.of(damagePart("2к6@dmg.fire")));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        JsonNode parts = objectMapper.valueToTree(mapper.toVttg(item)).get("damageParts");

        assertEquals(2, parts.size());
        assertEquals("1к8", parts.get(0).get("formula").asText());
        assertEquals("2к6@dmg.fire", parts.get(1).get("formula").asText());
    }

    /** Базы нет — собственный урон магии всё равно уезжает: молча терять его нельзя. */
    @Test
    void keepsOwnDamagePartsWithoutBaseItem() {
        MagicItem item = new MagicItem();
        item.setUrl("frost-brand");
        item.setName("Клинок мороза");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setDamageParts(List.of(damagePart("1к6@dmg.cold")));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        JsonNode parts = objectMapper.valueToTree(mapper.toVttg(item)).get("damageParts");

        assertEquals(1, parts.size());
        assertEquals("1к6@dmg.cold", parts.get(0).get("formula").asText());
    }

    /** Незаполненные строки редактора урона в выгрузку не идут. */
    @Test
    void skipsEmptyOwnDamageParts() {
        MagicItem item = wandOfFear();
        item.setDamageParts(List.of(damagePart(" ")));

        assertNull(objectMapper.valueToTree(mapper.toVttg(item)).get("damageParts"));
    }

    /** Фокусировка и адамантин — свои флаги записи. */
    @Test
    void mapsOwnFocusAndAdamantineFlags() {
        MagicItem item = wandOfFear();
        item.setFocus(true);
        item.setAdamantine(true);

        VttgMagicItem result = mapper.toVttg(item);

        assertTrue(result.isFocus());
        assertTrue(result.isAdamantine());
        assertFalse(mapper.toVttg(wandOfFear()).isFocus());
        assertFalse(mapper.toVttg(wandOfFear()).isAdamantine());
    }

    /** Фокусировка наследуется от связанного предмета: посох на основе боевого посоха ею остаётся. */
    @Test
    void inheritsFocusFromLinkedItem() {
        MagicItem item = new MagicItem();
        item.setUrl("staff-of-fire");
        item.setName("Посох огня");
        item.setCategory(MagicItemCategory.STAFF);
        item.setItems(Set.of(focusStaff()));
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        assertTrue(mapper.toVttg(item).isFocus());
    }

    /**
     * Оружие, бьющее сильнее, чем попадающее: magicBonus повторяет бонус к атаке (потребитель
     * прибавит его и к урону), разницу забирает damageBonus.
     */
    @Test
    void splitsWeaponAttackAndDamageBonuses() {
        Source source = new Source();
        source.setAcronym("DMG");

        MagicItem item = new MagicItem();
        item.setUrl("sword-of-sharpness");
        item.setName("Меч остроты");
        item.setCategory(MagicItemCategory.WEAPON);
        item.setSource(source);
        item.setBonuses(bonuses(1, 3, 0));

        VttgMagicItem result = mapper.toVttg(item);

        assertEquals(1, result.getMagicBonus());
        assertEquals(2, result.getDamageBonus());

        // Обычное «+N» одинаково в атаке и уроне — надбавке взяться неоткуда.
        MagicItem plain = new MagicItem();
        plain.setUrl("longsword-plus-2");
        plain.setName("Длинный меч, +2");
        plain.setCategory(MagicItemCategory.WEAPON);
        plain.setSource(source);
        plain.setBonuses(bonuses(2, 2, 0));

        assertEquals(2, mapper.toVttg(plain).getMagicBonus());
        assertNull(mapper.toVttg(plain).getDamageBonus());

        // Бонус только к урону: попадание магия не улучшает.
        MagicItem damageOnly = new MagicItem();
        damageOnly.setUrl("dagger-of-venom");
        damageOnly.setName("Кинжал яда");
        damageOnly.setCategory(MagicItemCategory.WEAPON);
        damageOnly.setSource(source);
        damageOnly.setBonuses(bonuses(0, 2, 0));

        assertNull(mapper.toVttg(damageOnly).getMagicBonus());
        assertEquals(2, mapper.toVttg(damageOnly).getDamageBonus());
    }

    /** Бонус, выведенный из названия, надбавки к урону не порождает. */
    @Test
    void doesNotDeriveDamageBonusFromName() {
        MagicItem item = new MagicItem();
        item.setUrl("shortsword-plus-2");
        item.setName("Короткий меч, +2");
        item.setCategory(MagicItemCategory.WEAPON);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);

        assertEquals(2, mapper.toVttg(item).getMagicBonus());
        assertNull(mapper.toVttg(item).getDamageBonus());
    }

    /**
     * Бонус к КД предмета, который бронёй не является, достраивается эффектом: magicBonus
     * поднимает КД только у самой брони и щита.
     */
    @Test
    void buildsArmorClassEffectForNonArmorItems() {
        MagicItem item = new MagicItem();
        item.setUrl("ring-of-protection");
        item.setName("Кольцо защиты");
        item.setCategory(MagicItemCategory.RING);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);
        item.setBonuses(bonuses(0, 0, 1));

        List<ActiveEffect> effects = mapper.toVttg(item).getActiveEffects();
        ActiveEffect effect = effects.get(0);

        assertEquals(1, effects.size());
        assertEquals("armorClass", effect.getChanges().get(0).getKey());
        assertEquals("add", effect.getChanges().get(0).getMode());
        assertEquals("1", effect.getChanges().get(0).getValue());
        // Поля, по которым потребитель идёт циклом и сравнением: без них сборка
        // эффектов надетого предмета падает, а не просто теряет бонус.
        assertEquals(List.of(), effect.getFlags());
        assertEquals("permanent", effect.getDuration().getType());
        assertEquals(Boolean.FALSE, effect.getDisabled());
        assertEquals(Boolean.TRUE, effect.getTransfer());
        assertEquals("", effect.getDescription());
    }

    /** Автор описал класс доспеха сам — второго слагаемого не появляется. */
    @Test
    void doesNotDuplicateArmorClassDescribedByAuthor() {
        MagicItem item = new MagicItem();
        item.setUrl("cloak-of-protection");
        item.setName("Плащ защиты");
        item.setCategory(MagicItemCategory.SUBJECT);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);
        item.setBonuses(bonuses(0, 0, 1));
        item.setMechanics(mechanicsWithArmorClassEffect());

        List<ActiveEffect> effects = mapper.toVttg(item).getActiveEffects();

        assertEquals(1, effects.size());
        assertEquals("Плащ защиты", effects.get(0).getName());
    }

    /** У доспеха бонус к КД выражает сам magicBonus — эффект ему не нужен. */
    @Test
    void doesNotBuildArmorClassEffectForArmor() {
        MagicItem item = new MagicItem();
        item.setUrl("plate-armor-plus-1");
        item.setName("Латы, +1");
        item.setCategory(MagicItemCategory.ARMOR);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);
        item.setBonuses(bonuses(0, 0, 1));

        assertNull(mapper.toVttg(item).getActiveEffects());
        assertEquals(1, mapper.toVttg(item).getMagicBonus());
    }

    /**
     * Эффект с заменами свойств оружия на самом магическом оружии: в VTTG он действует
     * только на этот предмет, а выгрузка отдаёт его теми же строками, без бонуса к КД
     * и без перевода ключей вида оружия в условии.
     */
    @Test
    void exportsWeaponOverrideEffectOfMagicWeaponAsAuthored() throws Exception {
        MagicItem item = new MagicItem();
        item.setUrl("druid-staff");
        item.setName("Посох друида");
        item.setCategory(MagicItemCategory.WEAPON);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);
        JsonNode authored = objectMapper.readTree("""
                {
                  "id": "effect_druid_staff_force",
                  "name": "Силовой удар",
                  "origin": "item",
                  "transfer": true,
                  "duration": { "type": "permanent" },
                  "changes": [
                    { "key": "weapon.attackAbility", "mode": "override", "priority": 20,
                      "value": "spell",
                      "condition": "weapon.baseType === \\"quarterstaff\\"" },
                    { "key": "weapon.damageType", "mode": "override", "priority": 20,
                      "value": "force" }
                  ],
                  "flags": []
                }
                """);
        MagicItemMechanics mechanics = new MagicItemMechanics();
        mechanics.setActiveEffects(List.of(objectMapper.treeToValue(authored, ActiveEffect.class)));
        item.setMechanics(mechanics);

        JsonNode exported = objectMapper.readTree(objectMapper.writeValueAsString(mapper.toVttg(item)))
                .get("activeEffects");

        assertEquals(1, exported.size());
        assertEquals(authored, exported.get(0));
    }

    private DamagePart damagePart(String formula) {
        DamagePart part = new DamagePart();
        part.setFormula(formula);
        return part;
    }

    private MagicItemMechanics mechanicsWithArmorClassEffect() {
        ActiveEffect.Change change = new ActiveEffect.Change();
        change.setKey("armorClass");
        change.setMode("add");
        change.setValue("1");
        ActiveEffect effect = new ActiveEffect();
        effect.setId("cloak-of-protection-ac");
        effect.setName("Плащ защиты");
        effect.setChanges(List.of(change));
        MagicItemMechanics mechanics = new MagicItemMechanics();
        mechanics.setActiveEffects(List.of(effect));
        return mechanics;
    }

    private Item focusStaff() {
        Item base = new Item();
        base.setUrl("quarterstaff");
        base.setName("Боевой посох");
        base.setEnglish("Quarterstaff");
        base.setDescription("");
        base.setWeight(4.0);
        base.setCategory(ItemCategory.WEAPON);
        base.setTypes(Set.of(ItemType.SPELLCASTING_FOCUS));
        Weapon weapon = new Weapon();
        weapon.setCategory(WeaponCategory.SIMPLE_MELEE);
        base.setWeapon(weapon);
        Source source = new Source();
        source.setAcronym("PHB");
        base.setSource(source);
        return base;
    }

    private MagicItem wandOfFear() {
        MagicItem item = new MagicItem();
        item.setUrl("wand-of-fear");
        item.setName("Жезл страха");
        item.setEnglish("Wand of Fear");
        item.setDescription("Этот жезл содержит 7 зарядов...");
        item.setCategory(MagicItemCategory.WAND);
        item.setRarity(Rarity.RARE);
        Attunement attunement = new Attunement();
        attunement.setRequires(true);
        item.setAttunement(attunement);
        Source source = new Source();
        source.setAcronym("DMG");
        item.setSource(source);
        item.setSrdVersion("5.1");
        return item;
    }
}
