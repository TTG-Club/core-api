package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.feat.repository.FeatRepository;
import club.ttg.dnd5.domain.spell.repository.SpellRepository;
import club.ttg.dnd5.domain.beastiary.model.action.AttackType;
import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.common.dictionary.Ability;
import club.ttg.dnd5.domain.common.dictionary.DamageType;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.spell.model.AreaOfEffect;
import club.ttg.dnd5.domain.spell.model.MaterialComponent;
import club.ttg.dnd5.domain.spell.model.Projectiles;
import club.ttg.dnd5.domain.spell.model.Spell;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgSpell;
import club.ttg.dnd5.domain.spell.model.SpellCastingTime;
import club.ttg.dnd5.domain.spell.model.SpellComponents;
import club.ttg.dnd5.domain.spell.model.SpellDistance;
import club.ttg.dnd5.domain.spell.model.SpellDuration;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.model.DamagePart;
import club.ttg.dnd5.domain.spell.model.SpellEffect;
import club.ttg.dnd5.domain.spell.model.SpellSchool;
import club.ttg.dnd5.domain.spell.model.enums.AreaOfEffectType;
import club.ttg.dnd5.domain.spell.model.enums.CastingUnit;
import club.ttg.dnd5.domain.spell.model.enums.DistanceUnit;
import club.ttg.dnd5.domain.spell.model.enums.DurationUnit;
import club.ttg.dnd5.domain.spell.model.enums.MagicSchool;
import club.ttg.dnd5.domain.spell.model.enums.SpellTargetType;
import club.ttg.dnd5.domain.spell.model.enums.SpellSaveEffect;
import com.fasterxml.jackson.databind.ObjectMapper;
import club.ttg.dnd5.domain.item.repository.ItemRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VttgSpellMapperTest {
    private final VttgMarkupConverter markupConverter = new VttgMarkupConverter(new ObjectMapper());
    private final VttgSpellMapper mapper = new VttgSpellMapper(
            markupConverter,
            new VttgSpellMechanicsExtractor(),
            new VttgSpellScalingExtractor()
    );
    private final VttgClassMapper classMapper = new VttgClassMapper(markupConverter,
            new VttgEquipmentMapper(markupConverter, mock(ItemRepository.class)),
            new VttgFeatMechanicsMapper(markupConverter, mock(SpellRepository.class),
                    mock(FeatRepository.class)));

    @Test
    void mapsStructuredSpellFieldsToVttgFormat() {
        Spell spell = new Spell();
        spell.setUrl("fire-burst");
        spell.setName("Огненная вспышка");
        spell.setEnglish("Fire Burst");
        spell.setLevel(3L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        spell.setCastingTime(List.of(
                SpellCastingTime.of(1L, CastingUnit.ACTION),
                SpellCastingTime.of(null, CastingUnit.RITUAL)
        ));
        spell.setComponents(SpellComponents.builder()
                .v(true)
                .s(true)
                .m(MaterialComponent.builder()
                        .text("щепотка серы")
                        .consumable(false)
                        .build())
                .build());
        spell.setRange(List.of(SpellDistance.of(120L, DistanceUnit.FEET)));
        spell.setDuration(List.of(SpellDuration.builder()
                .value(1L)
                .unit(DurationUnit.MINUTE)
                .concentration(true)
                .build()));
        AreaOfEffect area = new AreaOfEffect();
        area.setType(AreaOfEffectType.SPHERE);
        area.setValue1(20);
        SpellEffect effect = new SpellEffect();
        effect.setAreaOfEffect(area);
        effect.setAttackType(AttackType.RANGE);
        effect.setAutoHit(true);
        effect.setTargetCount(3);
        effect.setTargetType(SpellTargetType.AREA);
        effect.setDamageFormulas(List.of("8к6@dmg.fire"));
        effect.setSavingThrows(List.of(Ability.DEXTERITY));
        effect.setSaveEffect(SpellSaveEffect.HALF);
        spell.setEffect(effect);
        spell.setDescription("[\"Первый абзац\",\"Второй абзац\"]");
        spell.setUpper("[\"Урон увеличивается на {@roll 1к6} за каждый уровень ячейки выше 3.\"]");
        spell.setSrdVersion("2.5");
        Source source = new Source();
        source.setAcronym("PHB24");
        spell.setSource(source);
        spell.setSourcePage(241L);

        var result = mapper.toVttg(spell);

        assertEquals("fire-burst", result.getId());
        assertEquals("evocation", result.getSchool());
        assertEquals("action", result.getCastingTimeUnit());
        assertTrue(result.isRitual());
        assertEquals("ft", result.getRangeUnit());
        assertEquals("minute", result.getDurationUnit());
        assertTrue(result.isConcentration());
        assertEquals("circle", result.getAreaOfEffect().getShape());
        assertEquals(20, result.getAreaOfEffect().getSize());
        assertEquals("area", result.getTargetType());
        assertEquals(3, result.getTargetCount());
        assertEquals("ranged", result.getDeliveryType());
        assertTrue(result.getAutoHit());
        assertEquals("8к6@dmg.fire", result.getDamageParts().getFirst().getFormula());
        assertEquals("dexterity", result.getSaveType());
        assertEquals("half", result.getSaveEffect());
        assertEquals("Первый абзац\n\nВторой абзац", result.getDescription());
        // Игроку — кнопка броска; усиление разобрано и подписано по чистому тексту.
        assertEquals("Урон увеличивается на {@roll 1к6} за каждый уровень ячейки выше 3.",
                result.getHigherLevelDescription());
        assertEquals("1к6", result.getScaling().getAdditionalDice());
        assertEquals("Урон увеличивается на 1к6 за каждый уровень ячейки выше 3.",
                result.getScaling().getDescription());
        assertEquals("phb", result.getSourceKey());
        assertEquals("spell", result.getType());
    }

    @Test
    void mapsRealMarkupDescriptionWithoutLosingText() {
        Spell spell = new Spell();
        spell.setUrl("acid-splash");
        spell.setName("Брызги кислоты");
        spell.setEnglish("Acid Splash");
        spell.setLevel(0L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.CONJURATION).build());
        spell.setDescription("""
                ["{@i Вы бросаете кислотный шарик} в точку, где он взрывается {@glossary сферой|url:sphere-phb}. Цель получает {@roll 1к6} урона кислотой."]
                """);
        spell.setUpper("""
                ["The spell's damage increases by {@roll 1d6} when you reach levels 5 ({@roll 2d6}), 11 ({@roll 3d6}), and 17 ({@roll 4d6})."]
                """);

        var result = mapper.toVttg(spell);

        assertTrue(result.getDescription().startsWith("*Вы бросаете кислотный шарик*"));
        assertTrue(result.getDescription().contains("[сферой](https://ttg.club/glossary/sphere-phb)"));
        assertTrue(result.getDescription().contains("1к6"));
        assertEquals("1к6@dmg.acid", result.getDamageParts().getFirst().getFormula());
        assertEquals("level", result.getCantripScaling());
        assertEquals(5, result.getCantripScalingTiers().get(0).getLevel());
        assertEquals("2к6@dmg.acid", result.getCantripScalingTiers().get(0).getParts().getFirst().getFormula());
        assertEquals(11, result.getCantripScalingTiers().get(1).getLevel());
        assertEquals("3к6@dmg.acid", result.getCantripScalingTiers().get(1).getParts().getFirst().getFormula());
        assertEquals(17, result.getCantripScalingTiers().get(2).getLevel());
        assertEquals("4к6@dmg.acid", result.getCantripScalingTiers().get(2).getParts().getFirst().getFormula());
    }

    @Test
    void cylinderKeepsRadiusFromFirstValue() {
        Spell spell = new Spell();
        spell.setUrl("moonbeam");
        spell.setName("Лунный луч");
        spell.setLevel(2L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        AreaOfEffect area = new AreaOfEffect();
        area.setType(AreaOfEffectType.CYLINDER);
        area.setValue1(5);
        area.setValue2(40);
        SpellEffect effect = new SpellEffect();
        effect.setAreaOfEffect(area);
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        // Первое значение области — радиус, второе — высота: шириной она уйти не должна.
        assertEquals("circle", result.getAreaOfEffect().getShape());
        assertEquals(5, result.getAreaOfEffect().getSize());
        assertNull(result.getAreaOfEffect().getWidth());
        assertEquals(40, result.getAreaOfEffect().getHeight());
    }

    @Test
    void lineKeepsLengthAsSizeAndSecondValueAsWidth() {
        Spell spell = new Spell();
        spell.setUrl("lightning-bolt");
        spell.setName("Молния");
        spell.setLevel(3L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        AreaOfEffect area = new AreaOfEffect();
        area.setType(AreaOfEffectType.LINE);
        area.setValue1(100);
        area.setValue2(5);
        SpellEffect effect = new SpellEffect();
        effect.setAreaOfEffect(area);
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        assertEquals("ray", result.getAreaOfEffect().getShape());
        assertEquals(100, result.getAreaOfEffect().getSize());
        assertEquals(5, result.getAreaOfEffect().getWidth());
    }

    /** Цилиндр: высота — второе значение области, поле {@code height} к нему не относится. */
    @Test
    void cylinderExportsHeightFromSecondValue() throws Exception {
        assertArea("""
                {"shape": "circle", "size": 5, "height": 40, "unit": "ft", "figure": "cylinder"}""",
                area(AreaOfEffectType.CYLINDER, 5, 40, null));
        assertArea("""
                {"shape": "circle", "size": 5, "unit": "ft", "figure": "cylinder"}""",
                area(AreaOfEffectType.CYLINDER, 5, null, 40));
    }

    /** Линия: второе значение занято шириной, поэтому высота стены — отдельное поле. */
    @Test
    void lineExportsWallHeight() throws Exception {
        assertArea("""
                {"shape": "ray", "size": 60, "width": 1, "height": 20, "unit": "ft"}""",
                area(AreaOfEffectType.LINE, 60, 1, 20));
        assertArea("""
                {"shape": "ray", "size": 60, "width": 1, "unit": "ft"}""",
                area(AreaOfEffectType.LINE, 60, 1, null));
    }

    /** Куб: ноль — «только по земле», а не пропуск; без высоты — обычный куб. */
    @Test
    void cubeExportsHeightOnlyWhenItDiffersFromSide() throws Exception {
        assertArea("""
                {"shape": "rect", "size": 20, "height": 0, "unit": "ft"}""",
                area(AreaOfEffectType.CUBE, 20, null, 0));
        assertArea("""
                {"shape": "rect", "size": 20, "height": 5, "unit": "ft"}""",
                area(AreaOfEffectType.CUBE, 20, null, 5));
        assertArea("""
                {"shape": "rect", "size": 20, "unit": "ft"}""",
                area(AreaOfEffectType.CUBE, 20, null, null));
    }

    /** Кругом уходят три разные фигуры — различает их {@code figure}; высоты у них нет. */
    @Test
    void sphereAndEmanationExportFigureWithoutHeight() throws Exception {
        assertArea("""
                {"shape": "circle", "size": 20, "unit": "ft", "figure": "sphere"}""",
                area(AreaOfEffectType.SPHERE, 20, 30, 40));
        assertArea("""
                {"shape": "circle", "size": 10, "unit": "ft", "figure": "emanation"}""",
                area(AreaOfEffectType.EMANATION, 10, 30, 40));
        assertArea("""
                {"shape": "cone", "size": 15, "unit": "ft"}""",
                area(AreaOfEffectType.CONE, 15, 30, 40));
    }

    /** Отрицательной высоты не бывает: лучше не отдать её вовсе, чем отдать неверной. */
    @Test
    void negativeHeightIsNotExported() throws Exception {
        assertArea("""
                {"shape": "circle", "size": 5, "unit": "ft", "figure": "cylinder"}""",
                area(AreaOfEffectType.CYLINDER, 5, -40, null));
        assertArea("""
                {"shape": "rect", "size": 20, "unit": "ft"}""",
                area(AreaOfEffectType.CUBE, 20, null, -5));
    }

    /** Сверяет область целиком: лишнее поле в выгрузке — такая же ошибка, как пропавшее. */
    private void assertArea(String expected, AreaOfEffect area) throws Exception {
        Spell spell = new Spell();
        spell.setUrl("area-spell");
        spell.setName("Область");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        SpellEffect effect = new SpellEffect();
        effect.setAreaOfEffect(area);
        spell.setEffect(effect);

        ObjectMapper json = new ObjectMapper();
        assertEquals(json.readTree(expected), json.valueToTree(mapper.toVttg(spell).getAreaOfEffect()));
    }

    private AreaOfEffect area(AreaOfEffectType type, int value1, Integer value2, Integer height) {
        AreaOfEffect result = new AreaOfEffect();
        result.setType(type);
        result.setValue1(value1);
        result.setValue2(value2);
        result.setHeight(height);
        return result;
    }

    @Test
    void doesNotInferAttackDeliveryFromSpellRange() {
        Spell spell = new Spell();
        spell.setUrl("auto-hit-spell");
        spell.setName("Auto Hit Spell");
        spell.setEnglish("Auto Hit Spell");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        spell.setRange(List.of(SpellDistance.of(120L, DistanceUnit.FEET)));

        SpellEffect effect = new SpellEffect();
        effect.setTargetType(SpellTargetType.CREATURE);
        effect.setAutoHit(true);
        effect.setDamageFormulas(List.of("3d4 + 3@dmg.force"));
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        assertEquals("creature", result.getTargetType());
        assertEquals("none", result.getDeliveryType());
        assertEquals(120, result.getRange());
        assertEquals("ft", result.getRangeUnit());
        assertEquals("3d4@dmg.force+3", result.getDamageParts().getFirst().getFormula());
    }

    @Test
    void doesNotAddCantripScalingTiersWithoutCharacterLevelScalingText() {
        Spell spell = new Spell();
        spell.setUrl("static-cantrip");
        spell.setName("Static Cantrip");
        spell.setEnglish("Static Cantrip");
        spell.setLevel(0L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        spell.setDescription("[\"Target takes {@roll 1d6} fire damage.\"]");

        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("1d6@dmg.fire"));
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        assertEquals("1d6@dmg.fire", result.getDamageParts().getFirst().getFormula());
        assertNull(result.getCantripScaling());
        assertNull(result.getCantripScalingTiers());
    }

    @Test
    void keepsHealingMarkerInVttgDamageParts() {
        Spell spell = new Spell();
        spell.setUrl("healing-word");
        spell.setName("Healing Word");
        spell.setEnglish("Healing Word");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());

        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2Рє4@heal+@mod.spell"));
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        // Лечение кодируется токеном @heal в формуле (легаси-флаг isHealing удалён).
        assertEquals("2Рє4@heal+@mod.spell", result.getDamageParts().getFirst().getFormula());
    }

    @Test
    void carriesRequiresDamageFlagIntoVttgDamageParts() {
        Spell spell = new Spell();
        spell.setUrl("vampiric-touch");
        spell.setName("Прикосновение вампира");
        spell.setEnglish("Vampiric Touch");
        spell.setLevel(3L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.NECROMANCY).build());

        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("3к6@dmg.necrotic", "1к6@heal"));
        effect.setDamageFormulaTargets(List.of("selected", "self"));
        effect.setDamageFormulaRequiresDamage(List.of(false, true));
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        // Часть лечения гасится, если урон не прошёл; у обычной части флага нет —
        // ложь равнозначна дефолту и в компендиум не пишется.
        assertNull(result.getDamageParts().getFirst().getRequiresDamage());
        assertEquals(Boolean.TRUE, result.getDamageParts().get(1).getRequiresDamage());
        assertEquals("self", result.getDamageParts().get(1).getTarget());
    }

    @Test
    void exportsFilterDamageTypesSeparatelyFromDamageParts() {
        Spell spell = new Spell();
        spell.setUrl("chromatic-orb");
        spell.setName("Цветной шарик");
        spell.setEnglish("Chromatic Orb");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());

        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("3к8@dmg.acid"));
        effect.setDamageTypes(List.of(DamageType.ACID, DamageType.FIRE, DamageType.ACID));
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        // Типы для фильтра едут своим списком и формулу не трогают.
        assertEquals(List.of("acid", "fire"), result.getDamageTypes());
        assertEquals("3к8@dmg.acid", result.getDamageParts().getFirst().getFormula());
    }

    @Test
    void omitsFilterDamageTypesWhenNotSet() {
        Spell spell = new Spell();
        spell.setUrl("fire-bolt");
        spell.setName("Огненный снаряд");
        spell.setEnglish("Fire Bolt");
        spell.setLevel(0L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());

        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("1к10@dmg.fire"));
        effect.setDamageTypes(List.of());
        spell.setEffect(effect);

        assertNull(mapper.toVttg(spell).getDamageTypes());
    }

    @Test
    void explicitDeliveryTypeAndAttackBonusWinOverDerivedOnes() {
        Spell spell = new Spell();
        spell.setUrl("basilisk-gaze");
        spell.setName("Взгляд василиска");
        spell.setEnglish("Basilisk Gaze");
        spell.setLevel(2L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.TRANSMUTATION).build());
        spell.setRange(List.of(SpellDistance.of(60L, DistanceUnit.FEET)));

        SpellEffect effect = new SpellEffect();
        effect.setDeliveryType("sight");
        effect.setAttackBonus(1);
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        // Дальность в футах вывела бы «none»; автор сказал «взглядом» — его слово главнее.
        assertEquals("sight", result.getDeliveryType());
        assertEquals(1, result.getAttackBonus());
    }

    @Test
    void explicitScalingFillsGapsFromParsedDescription() {
        Spell spell = new Spell();
        spell.setUrl("scorching-ray");
        spell.setName("Огненный луч");
        spell.setEnglish("Scorching Ray");
        spell.setLevel(2L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        spell.setUpcastable(true);
        spell.setUpper("[\"Вы создаёте один дополнительный луч за каждый круг ячейки выше второго.\"]");

        SpellEffect effect = new SpellEffect();
        SpellEffect.Scaling scaling = new SpellEffect.Scaling();
        scaling.setAdditionalTargets(1);
        effect.setScaling(scaling);
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        assertEquals(1, result.getScaling().getAdditionalTargets());
        assertNull(result.getScaling().getAdditionalAreaSize());
        // Незаполненное поле явного блока добирается из разбора текста.
        assertTrue(result.getScaling().getDescription().contains("дополнительный луч"));
    }

    /** Рост области за круг уезжает как есть: из текста его не выводим. */
    @Test
    void exportsAdditionalAreaSize() {
        Spell spell = new Spell();
        spell.setUrl("fog-cloud");
        spell.setName("Туманное облако");
        spell.setEnglish("Fog Cloud");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.CONJURATION).build());
        spell.setUpcastable(true);

        SpellEffect effect = new SpellEffect();
        SpellEffect.Scaling scaling = new SpellEffect.Scaling();
        scaling.setAdditionalAreaSize(20);
        effect.setScaling(scaling);
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        assertEquals(20, result.getScaling().getAdditionalAreaSize());
    }

    @Test
    void explicitCantripTiersReplaceDiceMultiplication() {
        Spell spell = new Spell();
        spell.setUrl("toll-the-dead");
        spell.setName("Похоронный звон");
        spell.setEnglish("Toll the Dead");
        spell.setLevel(0L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.NECROMANCY).build());
        spell.setUpper("[\"Урон возрастает на 5, 11 и 17 уровнях.\"]");

        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("1к8@dmg.necrotic"));

        DamagePart part = new DamagePart();
        part.setFormula("2к12@dmg.necrotic");
        part.setTarget("selected");

        SpellEffect.CantripScalingTier tier = new SpellEffect.CantripScalingTier();
        tier.setLevel(5);
        tier.setParts(List.of(part));
        effect.setCantripScalingTiers(List.of(tier));
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        // Ручной тир может сменить кость целиком, а не только умножить её.
        assertEquals(1, result.getCantripScalingTiers().size());
        assertEquals(5, result.getCantripScalingTiers().getFirst().getLevel());
        assertEquals("2к12@dmg.necrotic",
                result.getCantripScalingTiers().getFirst().getParts().getFirst().getFormula());
    }

    @Test
    void spellUsesGoToCompendiumWithFullCharge() {
        Spell spell = new Spell();
        spell.setUrl("misty-step-innate");
        spell.setName("Туманный шаг");
        spell.setEnglish("Misty Step");
        spell.setLevel(2L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.CONJURATION).build());

        SpellEffect effect = new SpellEffect();
        SpellEffect.Uses uses = new SpellEffect.Uses();
        uses.setMax(2);
        uses.setRecovery("longRest");
        effect.setUses(uses);
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        // Текущее число зарядов принадлежит персонажу — справочник отдаёт полный запас.
        assertEquals(2, result.getUses().getMax());
        assertEquals(2, result.getUses().getCurrent());
        assertEquals("longRest", result.getUses().getRecovery());
    }

    @Test
    void spellUsesWithoutMaxAreDroppedUnlessAtWill() {
        Spell spell = new Spell();
        spell.setUrl("prestidigitation");
        spell.setName("Фокусы");
        spell.setEnglish("Prestidigitation");
        spell.setLevel(0L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.TRANSMUTATION).build());

        SpellEffect effect = new SpellEffect();
        SpellEffect.Uses uses = new SpellEffect.Uses();
        uses.setRecovery("longRest");
        effect.setUses(uses);
        spell.setEffect(effect);

        // Ограничение без числа применений ничего не ограничивает.
        assertNull(mapper.toVttg(spell).getUses());

        uses.setRecovery("atWill");

        // «По желанию» заряды не тратит, и максимум ему не нужен.
        assertEquals("atWill", mapper.toVttg(spell).getUses().getRecovery());
    }

    /**
     * Список заклинаний класса в VTTG строится фильтром по {@code spell.classKeys}
     * (отдельного поля-списка на классе нет). Проверяем, что ключ, который кладёт
     * spell-маппер, ТОЧНО совпадает с {@code key} записи класса — иначе фильтр в
     * {@code WizardStepSpellcasting} не найдёт заклинаний класса.
     */
    @Test
    void spellClassKeysMatchExportedClassKey() {
        CharacterClass wizard = characterClass("wizard", "Волшебник", "Wizard");

        Spell spell = new Spell();
        spell.setUrl("fire-bolt");
        spell.setName("Огненный снаряд");
        spell.setEnglish("Fire Bolt");
        spell.setLevel(0L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        spell.setClassAffiliation(Set.of(wizard));

        List<String> classKeys = mapper.toVttg(spell).getClassKeys();
        String classKey = classMapper.toVttg(wizard).getKey();

        assertEquals(List.of("wizard"), classKeys);
        assertEquals("wizard", classKey);
        assertTrue(classKeys.contains(classKey));
    }

    /** Идентичность страницы-источника заклинания: раздел сайта и слаг рядом с {@code id}. */
    @Test
    void exportsSourcePageIdentity() {
        Spell spell = new Spell();
        spell.setUrl("magic-missile-phb");
        spell.setName("Волшебная стрела");
        spell.setEnglish("Magic Missile");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());

        VttgSpell result = mapper.toVttg(spell);

        assertEquals("spells", result.getSrcSection());
        assertEquals("magic-missile-phb", result.getSrcUrl());
        assertEquals("magic-missile-phb", result.getId());
    }

    /** Несколько принадлежностей: канонические ключи, отсортированы и без дублей; неканонические отброшены. */
    @Test
    void spellClassKeysFilterToCanonicalSortedDistinct() {
        Spell spell = new Spell();
        spell.setUrl("cure-wounds");
        spell.setName("Лечение ран");
        spell.setEnglish("Cure Wounds");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.ABJURATION).build());
        spell.setClassAffiliation(Set.of(
                characterClass("cleric", "Жрец", "Cleric"),
                characterClass("bard", "Бард", "Bard"),
                // Неканонический (хоумбрю) класс отбрасывается фильтром CLASS_KEYS.
                characterClass("blood-hunter", "Охотник на нечисть", "Blood Hunter")));

        assertEquals(List.of("bard", "cleric"), mapper.toVttg(spell).getClassKeys());
    }

    /** Заклинание без принадлежности к классам даёт пустой список ключей (не null). */
    @Test
    void spellWithoutClassAffiliationHasEmptyClassKeys() {
        Spell spell = new Spell();
        spell.setUrl("orphan-spell");
        spell.setName("Ничьё");
        spell.setEnglish("Orphan Spell");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());

        assertTrue(mapper.toVttg(spell).getClassKeys().isEmpty());
    }

    /**
     * Заклинание, привязанное ТОЛЬКО к подклассу (домен/клятва), в список базового класса не
     * попадает: его выдаёт умение подкласса, а не список класса.
     */
    @Test
    void spellClassKeysIgnoreSubclassOnlyAffiliation() {
        CharacterClass cleric = characterClass("cleric", "Жрец", "Cleric");
        CharacterClass lifeDomain = characterClass("life-domain", "Домен Жизни", "Life Domain");
        lifeDomain.setParent(cleric);

        Spell spell = new Spell();
        spell.setUrl("bless");
        spell.setName("Благословение");
        spell.setEnglish("Bless");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        spell.setSubclassAffiliation(Set.of(lifeDomain));

        assertTrue(mapper.toVttg(spell).getClassKeys().isEmpty());
    }

    /**
     * «Божественное оружие»: класс — только Жрец, а подклассы чародея и колдуна, у которых оно
     * есть, не добавляют {@code sorcerer} и {@code warlock} — иначе фильтр «Класс: Чародей» в
     * компендиуме VTTG покажет чужое заклинание.
     */
    @Test
    void spellClassKeysTakeOnlyClassAffiliation() {
        CharacterClass cleric = characterClass("cleric", "Жрец", "Cleric");
        CharacterClass warDomain = characterClass("war-domain", "Домен войны", "War Domain");
        warDomain.setParent(cleric);
        CharacterClass sorcerer = characterClass("sorcerer", "Чародей", "Sorcerer");
        CharacterClass ancestral = characterClass("ancestral-sorcery", "Чародейство предков",
                "Ancestral Sorcery");
        ancestral.setParent(sorcerer);
        CharacterClass warlock = characterClass("warlock", "Колдун", "Warlock");
        CharacterClass relic = characterClass("relic-patron", "Покровитель-реликт", "Relic Patron");
        relic.setParent(warlock);

        Spell spell = new Spell();
        spell.setUrl("spiritual-weapon-phb");
        spell.setName("Божественное оружие");
        spell.setEnglish("Spiritual Weapon");
        spell.setLevel(2L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        spell.setClassAffiliation(Set.of(cleric));
        spell.setSubclassAffiliation(Set.of(warDomain, ancestral, relic));

        assertEquals(List.of("cleric"), mapper.toVttg(spell).getClassKeys());
    }

    /** Активные эффекты заклинания («Злая насмешка») экспортируются без преобразования, включая consumeOn/flags. */
    @Test
    void callLightningDamageLivesOnlyInEffectVariants() {
        // Призыв молнии как на сайте: формулы и спасброски «Боя» очищены (null),
        // урон — в двух вариантах эффекта со своим спасброском.
        Spell spell = new Spell();
        spell.setUrl("call-lightning-phb");
        spell.setName("Призыв молнии");
        spell.setEnglish("Call Lightning");
        spell.setLevel(3L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.CONJURATION).build());
        AreaOfEffect area = new AreaOfEffect();
        area.setType(AreaOfEffectType.SPHERE);
        area.setValue1(5);
        SpellEffect effect = new SpellEffect();
        effect.setTargetType(SpellTargetType.AREA);
        effect.setAreaOfEffect(area);
        effect.setDamageTypes(List.of(DamageType.LIGHTNING));
        effect.setSaveEffect(SpellSaveEffect.HALF);
        spell.setEffect(effect);
        spell.setDescription("[\"Каждое существо в пределах 5 футов от этой точки должно совершить "
                + "спасбросок Ловкости, получая {@dice 3к10} урона Электричеством при провале "
                + "или половину этого урона при успехе.\"]");
        spell.setActiveEffects(List.of(
                lightningVariant("effect-call-lightning-phb-bolt", "(@castLevel)d10@dmg.lightning"),
                lightningVariant("effect-call-lightning-phb-storm", "(@castLevel + 1)d10@dmg.lightning")));

        var result = mapper.toVttg(spell);

        assertNull(result.getDamageParts());
        assertEquals(2, result.getActiveEffects().size());
    }

    private static ActiveEffect lightningVariant(String id, String formula) {
        DamagePart part = new DamagePart();
        part.setFormula(formula);
        part.setTarget("selected");
        ActiveEffect variant = new ActiveEffect();
        variant.setId(id);
        variant.setEffectTarget("target");
        variant.setDisabled(false);
        variant.setDamageParts(List.of(part));
        return variant;
    }

    @Test
    void exportsSpellActiveEffects() {
        Spell spell = new Spell();
        spell.setUrl("vicious-mockery");
        spell.setName("Злая насмешка");
        spell.setEnglish("Vicious Mockery");
        spell.setLevel(0L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.ENCHANTMENT).build());

        ActiveEffect effect = new ActiveEffect();
        effect.setId("vicious-mockery-attack-disadvantage");
        effect.setName("Помеха на следующую атаку");
        effect.setEffectTarget("target");
        effect.setConsumeOn("carrierAttack");
        effect.setFlags(List.of("attack.disadvantage"));
        spell.setActiveEffects(List.of(effect));

        var result = mapper.toVttg(spell);
        assertEquals(1, result.getActiveEffects().size());
        assertEquals("vicious-mockery-attack-disadvantage", result.getActiveEffects().getFirst().getId());
        assertEquals("carrierAttack", result.getActiveEffects().getFirst().getConsumeOn());

        // Сериализация под ключом "activeEffects", флаги проброшены.
        var tree = new ObjectMapper().valueToTree(result);
        assertEquals("attack.disadvantage", tree.get("activeEffects").get(0).get("flags").get(0).asText());
    }

    /**
     * Спасбросок урона каждый ход и срабатывания доезжают до выгрузки без разбора:
     * нулевая Сл остаётся нулём, элемент срабатывания — тем же JSON.
     */
    @Test
    void exportsRecurringDamageSaveAndTriggersAsAuthored() throws Exception {
        Spell spell = new Spell();
        spell.setUrl("lingering-spell");
        spell.setName("Lingering Spell");
        spell.setEnglish("Lingering Spell");
        spell.setLevel(2L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());

        ObjectMapper json = new ObjectMapper();

        ActiveEffect.Save save = new ActiveEffect.Save();
        save.setAbility("constitution");
        save.setDc(0);
        save.setOnSuccess("half");

        DamagePart part = new DamagePart();
        part.setFormula("2к4@dmg.acid");

        ActiveEffect.RecurringDamage recurringDamage = new ActiveEffect.RecurringDamage();
        recurringDamage.setDamageParts(List.of(part));
        recurringDamage.setTiming("endOfTurn");
        recurringDamage.setSave(save);

        ActiveEffect effect = new ActiveEffect();
        effect.setId("lingering-spell-effect");
        effect.setName("Длящийся урон");
        effect.setEffectTarget("zone");
        effect.setRecurringDamage(recurringDamage);
        effect.setTriggers(List.of(json.readTree("""
                {
                  "id": "trigger_enter",
                  "event": "enter",
                  "save": { "ability": "constitution", "dc": 0 },
                  "actions": [{ "type": "damage", "parts": [{ "formula": "2d10@dmg.radiant" }], "halfOnSave": true }],
                  "limit": { "max": 1, "per": "turn" }
                }
                """)));
        spell.setActiveEffects(List.of(effect));

        var tree = json.valueToTree(mapper.toVttg(spell));
        var exported = tree.get("activeEffects").get(0);

        assertEquals("zone", exported.get("effectTarget").asText());
        assertEquals(0, exported.get("recurringDamage").get("save").get("dc").intValue());
        assertEquals("half", exported.get("recurringDamage").get("save").get("onSuccess").asText());
        assertEquals(effect.getTriggers().getFirst(), exported.get("triggers").get(0));
    }

    /**
     * «Дубинка»: замены свойств оружия уходят в выгрузку теми же строками — ключи
     * {@code weapon.*}, значения {@code spell}/{@code force}, условие с ключами вида
     * оружия листа VTTG ({@code club}, {@code quarterstaff}), не переведёнными в слаги
     * страниц сайта.
     */
    @Test
    void exportsWeaponOverrideEffectAsAuthored() throws Exception {
        Spell spell = new Spell();
        spell.setUrl("shillelagh");
        spell.setName("Дубинка");
        spell.setEnglish("Shillelagh");
        spell.setLevel(0L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.TRANSMUTATION).build());

        ObjectMapper json = new ObjectMapper();
        var authored = json.readTree("""
                {
                  "id": "effect_shillelagh_force",
                  "name": "Дубинка",
                  "effectTarget": "self",
                  "duration": { "type": "minutes", "value": 1 },
                  "variant": { "group": "Урон", "label": "Силовой" },
                  "changes": [
                    { "key": "weapon.damageDice", "mode": "override", "priority": 20,
                      "value": "(1 + steps(@level, 17))к(8 + 2 * steps(@level, 5, 11) - 6 * steps(@level, 17))",
                      "condition": "weapon.baseType === \\"club, quarterstaff\\"" },
                    { "key": "weapon.attackAbility", "mode": "override", "priority": 20,
                      "value": "spell",
                      "condition": "weapon.baseType === \\"club, quarterstaff\\"" },
                    { "key": "weapon.damageType", "mode": "override", "priority": 20,
                      "value": "force",
                      "condition": "weapon.baseType === \\"club, quarterstaff\\"" }
                  ],
                  "flags": []
                }
                """);
        spell.setActiveEffects(List.of(json.treeToValue(authored, ActiveEffect.class)));

        var exported = json.readTree(json.writeValueAsString(mapper.toVttg(spell)))
                .get("activeEffects").get(0);

        assertEquals(authored, exported);
        assertEquals("weapon.baseType === \"club, quarterstaff\"",
                exported.get("changes").get(0).get("condition").asText());
    }

    /**
     * «Невидимость» 2024: окончания «накладывает заклинание» и «наносит урон» —
     * срабатывания с новыми событиями {@code spellCast} и {@code damageDealt}.
     * Бэкенд событий не разбирает: эффект уезжает в выгрузку как есть.
     */
    @Test
    void exportsInvisibilityEndingTriggersAsAuthored() throws Exception {
        Spell spell = new Spell();
        spell.setUrl("invisibility-phb");
        spell.setName("Невидимость");
        spell.setEnglish("Invisibility");
        spell.setLevel(2L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.ILLUSION).build());

        ObjectMapper json = new ObjectMapper();
        var authored = json.readTree("""
                {
                  "id": "effect-invisibility-phb-1",
                  "name": "Невидимый",
                  "effectTarget": "target",
                  "conditionKey": "invisible",
                  "consumeOn": "carrierAttack",
                  "flags": ["attack.advantage", "attacksAgainst.disadvantage", "initiative.advantage", "vision.invisible"],
                  "changes": [],
                  "triggers": [
                    { "id": "invisibility.spellCast", "event": "spellCast",
                      "actions": [{ "type": "removeSelf" }] },
                    { "id": "invisibility.damageDealt", "event": "damageDealt",
                      "actions": [{ "type": "removeSelf" }] }
                  ]
                }
                """);
        spell.setActiveEffects(List.of(json.treeToValue(authored, ActiveEffect.class)));

        var exported = json.readTree(json.writeValueAsString(mapper.toVttg(spell)))
                .get("activeEffects").get(0);

        assertEquals(authored, exported);
    }

    /** Заклинание без активных эффектов не несёт поле activeEffects (омитится). */
    @Test
    void omitsActiveEffectsWhenAbsent() {
        Spell spell = new Spell();
        spell.setUrl("plain-spell");
        spell.setName("Plain");
        spell.setEnglish("Plain");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());

        assertNull(mapper.toVttg(spell).getActiveEffects());
    }

    private CharacterClass characterClass(String url, String name, String english) {
        CharacterClass characterClass = new CharacterClass();
        characterClass.setUrl(url);
        characterClass.setName(name);
        characterClass.setEnglish(english);
        return characterClass;
    }

    @Test
    void mapsBonusActionAndSelfRangeLikeVttgSrd() {
        Spell spell = new Spell();
        spell.setUrl("self-bonus");
        spell.setName("Self Bonus");
        spell.setEnglish("Self Bonus");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        spell.setCastingTime(List.of(SpellCastingTime.of(1L, CastingUnit.BONUS)));
        spell.setRange(List.of(SpellDistance.of(0L, DistanceUnit.SELF)));

        var result = mapper.toVttg(spell);

        assertEquals("bonus-action", result.getCastingTimeUnit());
        assertEquals("self", result.getRangeUnit());
    }

    /**
     * Кара паладина: «бонусное действие сразу после попадания» уезжает своим значением
     * {@code bonus-action-after-hit}, а не обычным {@code bonus-action} — по нему VTTG
     * предлагает наложить заклинание после попадания.
     */
    @Test
    void mapsBonusActionAfterHitToOwnUnit() {
        Spell spell = new Spell();
        spell.setUrl("divine-smite-phb");
        spell.setName("Божественная кара");
        spell.setEnglish("Divine Smite");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        spell.setCastingTime(List.of(SpellCastingTime.of(1L, CastingUnit.BONUS_AFTER_HIT)));

        var result = mapper.toVttg(spell);

        assertEquals("bonus-action-after-hit", result.getCastingTimeUnit());
    }

    @Test
    void projectilesTravelToExportWithSortedTiersAndKnownDistribution() {
        Spell spell = new Spell();
        spell.setUrl("magic-missile");
        spell.setName("Волшебная стрела");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        Projectiles projectiles = new Projectiles();
        projectiles.setCount(3);
        projectiles.setPerSlotLevel(1);
        projectiles.setTargetDistribution("distinct");
        projectiles.setCountByCharacterLevel(List.of(
                projectileTier(11, 3),
                projectileTier(5, 2),
                projectileTier(null, 4)
        ));
        SpellEffect effect = new SpellEffect();
        effect.setProjectiles(projectiles);
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        assertEquals(3, result.getProjectiles().getCount());
        assertEquals(1, result.getProjectiles().getPerSlotLevel());
        assertEquals("distinct", result.getProjectiles().getTargetDistribution());
        // Пороги едут по возрастанию уровня, неполная пара отбрасывается.
        assertEquals(2, result.getProjectiles().getCountByCharacterLevel().size());
        assertEquals(5, result.getProjectiles().getCountByCharacterLevel().getFirst().getLevel());
        assertEquals(2, result.getProjectiles().getCountByCharacterLevel().getFirst().getCount());
        assertEquals(11, result.getProjectiles().getCountByCharacterLevel().getLast().getLevel());
    }

    @Test
    void projectilesWithoutCountDoNotReachExport() {
        Spell spell = new Spell();
        spell.setUrl("no-count");
        spell.setName("Без числа снарядов");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        Projectiles projectiles = new Projectiles();
        projectiles.setTargetDistribution("single");
        SpellEffect effect = new SpellEffect();
        effect.setProjectiles(projectiles);
        spell.setEffect(effect);

        // Потребитель включает раздачу по целям от числа снарядов: обрывок блока
        // без него только запутает, поэтому наружу не едет ничего.
        assertNull(mapper.toVttg(spell).getProjectiles());
    }

    @Test
    void projectilesDropUnknownDistributionAndEmptyPerSlotLevel() {
        Spell spell = new Spell();
        spell.setUrl("scorching-ray");
        spell.setName("Палящий луч");
        spell.setLevel(2L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        Projectiles projectiles = new Projectiles();
        projectiles.setCount(3);
        projectiles.setPerSlotLevel(0);
        projectiles.setTargetDistribution("whatever");
        SpellEffect effect = new SpellEffect();
        effect.setProjectiles(projectiles);
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        assertEquals(3, result.getProjectiles().getCount());
        // Чужое значение словаря к потребителю не уезжает, нулевой рост — тоже.
        assertNull(result.getProjectiles().getTargetDistribution());
        assertNull(result.getProjectiles().getPerSlotLevel());
        assertNull(result.getProjectiles().getCountByCharacterLevel());
    }

    @Test
    void projectilesWithoutDistributionStillReachExport() {
        Spell spell = new Spell();
        spell.setUrl("magic-missile-free");
        spell.setName("Волшебная стрела");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.EVOCATION).build());
        Projectiles projectiles = new Projectiles();
        projectiles.setCount(3);
        projectiles.setPerSlotLevel(1);
        SpellEffect effect = new SpellEffect();
        effect.setProjectiles(projectiles);
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        // Форма справочника у большинства снарядных заклинаний: режим раздачи не
        // задан вовсе. Проверка словаря по сырому значению роняла маппинг NPE, и
        // выгрузка молча теряла всю запись целиком, а не одно поле.
        assertEquals(3, result.getProjectiles().getCount());
        assertEquals(1, result.getProjectiles().getPerSlotLevel());
        assertNull(result.getProjectiles().getTargetDistribution());
    }

    private Projectiles.ProjectileCountTier projectileTier(Integer level, Integer count) {
        Projectiles.ProjectileCountTier tier = new Projectiles.ProjectileCountTier();
        tier.setLevel(level);
        tier.setCount(count);
        return tier;
    }

    /**
     * Состояния в формуле ({@code @self.status.*}, {@code @target.status.*}) — не старые
     * маркеры цели: вычистка {@code @target.self} / {@code @target.separate} их не трогает.
     */
    @Test
    void keepsStatusTokensInVttgDamageParts() {
        Spell spell = new Spell();
        spell.setUrl("status-bolt");
        spell.setName("Status Bolt");
        spell.setEnglish("Status Bolt");
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.NECROMANCY).build());

        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("1к6@self.status.bloodied", "2к6@dmg.necrotic@target.status.prone"));
        spell.setEffect(effect);

        var result = mapper.toVttg(spell);

        assertEquals("1к6@self.status.bloodied", result.getDamageParts().getFirst().getFormula());
        assertEquals("2к6@dmg.necrotic@target.status.prone", result.getDamageParts().get(1).getFormula());
        assertEquals("selected", result.getDamageParts().get(1).getTarget());
    }
}
