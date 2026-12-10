package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.common.dictionary.HealingType;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.model.DamagePart;
import club.ttg.dnd5.domain.spell.model.Spell;
import club.ttg.dnd5.domain.spell.model.SpellEffect;
import club.ttg.dnd5.domain.spell.model.enums.SpellSaveEffect;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VttgSpellMechanicsExtractorTest {
    private final VttgSpellMechanicsExtractor extractor = new VttgSpellMechanicsExtractor();

    @Test
    void extractsDamageFormulaAndTypeFromText() {
        Spell spell = new Spell();

        var result = extractor.extract(spell,
                "Цель получает {@roll 1к8} урона некротической энергией.");

        assertEquals("1к8", result.damageFormula());
        assertEquals("necrotic", result.damageType());
        assertEquals("1к8@dmg.necrotic", result.damageParts().getFirst().getFormula());
        assertNull(result.isHealing());
    }

    @Test
    void extractsNumericModifierAndNormalizesLatinDiceSeparator() {
        Spell spell = new Spell();

        var result = extractor.extract(spell,
                "При попадании цель получает 2d6 + 3 урона огнём.");

        assertEquals("2к6+3", result.damageFormula());
        assertEquals("fire", result.damageType());
        assertEquals("2к6@dmg.fire+3", result.damageParts().getFirst().getFormula());
    }

    @Test
    void usesDamageFormulaInsteadOfLaterUnrelatedRoll() {
        Spell spell = new Spell();

        var result = extractor.extract(spell,
                "Цель получает {@roll 1к6} урона психической энергией "
                        + "и вычитает {@roll 1к4} из следующего спасброска.");

        assertEquals("1к6", result.damageFormula());
        assertEquals("psychic", result.damageType());
        assertEquals("1к6@dmg.psychic", result.damageParts().getFirst().getFormula());
    }

    @Test
    void extractsHealingAndItsFormulaFromText() {
        Spell spell = new Spell();

        var result = extractor.extract(spell,
                "Существо восстанавливает {@roll 1к8} + ваш модификатор хитов.");

        assertEquals("1к8", result.damageFormula());
        assertEquals("1к8@heal", result.damageParts().getFirst().getFormula());
        assertTrue(result.isHealing());
    }

    @Test
    void treatsHealMarkerFormulaAsHealingDamagePart() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2Рє4@heal+@mod.spell"));
        spell.setEffect(effect);

        var result = extractor.extract(spell, "");

        assertEquals("2Рє4@heal+@mod.spell", result.damageParts().getFirst().getFormula());
        assertTrue(result.isHealing());
    }

    @Test
    void treatsTemporaryHealMarkerFormulaAsHealingDamagePart() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2Рє4@heal.temp"));
        spell.setEffect(effect);

        var result = extractor.extract(spell, "");

        assertEquals("2Рє4@heal.temp", result.damageParts().getFirst().getFormula());
        assertTrue(result.isHealing());
    }

    @Test
    void usesLegacyHealingTypesWhenFormulaHasNoMarker() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2Рє4"));
        effect.setHealingTypes(List.of(HealingType.HEALING));
        spell.setEffect(effect);

        var result = extractor.extract(spell, "");

        assertEquals("2Рє4@heal", result.damageParts().getFirst().getFormula());
        assertTrue(result.isHealing());
    }

    @Test
    void structuredMechanicsHavePriorityOverText() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2к6@dmg.cold", "1к6@dmg.radiant"));
        effect.setHealingTypes(List.of(HealingType.HEALING));
        spell.setEffect(effect);

        var result = extractor.extract(spell,
                "Цель получает {@roll 2к6} урона огнём.");

        assertEquals("2к6", result.damageFormula());
        assertEquals("cold", result.damageType());
        assertEquals("2к6@dmg.cold", result.damageParts().get(0).getFormula());
        assertEquals("1к6@dmg.radiant", result.damageParts().get(1).getFormula());
        assertTrue(result.isHealing());
    }

    @Test
    void emptyDamageFormulasMeanNoDamageAndSuppressTextGuess() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        // Пустой список — это «урона у заклинания нет», а не «поле не заполнено».
        effect.setDamageFormulas(List.of());
        spell.setEffect(effect);

        var result = extractor.extract(spell,
                "Цель вычитает {@roll 1к8} из своих бросков урона.");

        assertNull(result.damageFormula());
        assertNull(result.damageParts());
    }

    @Test
    void missingDamageFormulasStillAllowTextGuess() {
        Spell spell = new Spell();
        spell.setEffect(new SpellEffect());

        var result = extractor.extract(spell,
                "Цель получает {@roll 1к8} урона некротической энергией.");

        assertEquals("1к8", result.damageFormula());
        assertEquals("1к8@dmg.necrotic", result.damageParts().getFirst().getFormula());
    }

    @Test
    void damageInActiveEffectsSuppressesTextGuess() {
        // Призыв молнии: урон перенесён в варианты эффекта, а форма сайта вместо
        // пустого списка формул пишет null. Кости описания — тот же урон.
        Spell spell = new Spell();
        spell.setEffect(new SpellEffect());
        spell.setActiveEffects(List.of(activeEffectWithDamage("(@castLevel)d10@dmg.lightning", null)));

        var result = extractor.extract(spell,
                "Каждое существо получает {@roll 3к10} урона электричеством при провале.");

        assertNull(result.damageFormula());
        assertNull(result.damageParts());
    }

    @Test
    void disabledEffectDamageStillAllowsTextGuess() {
        Spell spell = new Spell();
        spell.setEffect(new SpellEffect());
        spell.setActiveEffects(List.of(activeEffectWithDamage("1к6@dmg.fire", true)));

        var result = extractor.extract(spell,
                "Цель получает {@roll 1к8} урона некротической энергией.");

        assertEquals("1к8@dmg.necrotic", result.damageParts().getFirst().getFormula());
    }

    @Test
    void effectWithoutDamageStillAllowsTextGuess() {
        Spell spell = new Spell();
        spell.setEffect(new SpellEffect());
        spell.setActiveEffects(List.of(new ActiveEffect()));

        var result = extractor.extract(spell,
                "Цель получает {@roll 1к8} урона некротической энергией.");

        assertEquals("1к8@dmg.necrotic", result.damageParts().getFirst().getFormula());
    }

    @Test
    void attackDamageBonusInActiveEffectsSuppressesTextGuess() {
        // Метка охотника: +1к6 — прибавка к своим атакам по цели, а не урон каста
        ActiveEffect.Change change = new ActiveEffect.Change();
        change.setKey("damage.melee");
        change.setValue("1d6@dmg.force");
        ActiveEffect effect = new ActiveEffect();
        effect.setChanges(List.of(change));
        Spell spell = new Spell();
        spell.setEffect(new SpellEffect());
        spell.setActiveEffects(List.of(new ActiveEffect(), effect));

        var result = extractor.extract(spell,
                "Вы наносите цели дополнительно {@roll 1к6} урона силовым полем при попадании атакой.");

        assertNull(result.damageFormula());
        assertNull(result.damageParts());
    }

    @Test
    void triggerDamageInActiveEffectsSuppressesTextGuess() throws Exception {
        // Воображаемая сила: 2к8 наносит срабатывание в начале хода заклинателя
        ActiveEffect effect = new ActiveEffect();
        effect.setTriggers(List.of(new ObjectMapper().readTree(
                "{\"event\":\"turnStart\",\"actions\":[{\"type\":\"damage\","
                        + "\"parts\":[{\"target\":\"selected\",\"formula\":\"2d8@dmg.psychic\"}]}]}")));
        Spell spell = new Spell();
        spell.setEffect(new SpellEffect());
        spell.setActiveEffects(List.of(effect));

        var result = extractor.extract(spell,
                "В каждый из ваших ходов фантом может наносить цели {@roll 2к8} урона психической энергией.");

        assertNull(result.damageParts());
    }

    @Test
    void triggerWithoutDamageStillAllowsTextGuess() throws Exception {
        ActiveEffect effect = new ActiveEffect();
        effect.setTriggers(List.of(new ObjectMapper().readTree(
                "{\"event\":\"activate\",\"actions\":[{\"type\":\"notify\",\"text\":\"…\"}]}")));
        Spell spell = new Spell();
        spell.setEffect(new SpellEffect());
        spell.setActiveEffects(List.of(effect));

        var result = extractor.extract(spell,
                "Цель получает {@roll 1к8} урона некротической энергией.");

        assertEquals("1к8@dmg.necrotic", result.damageParts().getFirst().getFormula());
    }

    @Test
    void recurringDamageInActiveEffectsSuppressesTextGuess() {
        // Опутывающий удар: 1к6 в начале каждого хода опутанной цели
        DamagePart part = new DamagePart();
        part.setFormula("(@castLevel)d6@dmg.piercing");
        ActiveEffect.RecurringDamage recurring = new ActiveEffect.RecurringDamage();
        recurring.setDamageParts(List.of(part));
        ActiveEffect effect = new ActiveEffect();
        effect.setRecurringDamage(recurring);
        Spell spell = new Spell();
        spell.setEffect(new SpellEffect());
        spell.setActiveEffects(List.of(effect));

        var result = extractor.extract(spell,
                "Пока цель опутана, она получает {@roll 1к6} колющего урона в начале каждого своего хода.");

        assertNull(result.damageParts());
    }

    private static ActiveEffect activeEffectWithDamage(String formula, Boolean disabled) {
        DamagePart part = new DamagePart();
        part.setFormula(formula);
        ActiveEffect effect = new ActiveEffect();
        effect.setDamageParts(List.of(part));
        effect.setDisabled(disabled);
        return effect;
    }

    @Test
    void mapsDamageFormulaTargetsByFormulaIndex() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2к6@dmg.fire", "1к8@heal"));
        effect.setDamageFormulaTargets(List.of("selected", "self"));
        spell.setEffect(effect);

        var result = extractor.extract(spell, "");

        assertEquals("selected", result.damageParts().get(0).getTarget());
        assertEquals("self", result.damageParts().get(1).getTarget());
    }

    @Test
    void movesLegacyTargetTagFromFormulaToDamagePartTarget() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2к6@dmg.fire@target.separate", "1к8@heal@target.self"));
        spell.setEffect(effect);

        var result = extractor.extract(spell, "");

        assertEquals("2к6@dmg.fire", result.damageParts().get(0).getFormula());
        assertEquals("choose", result.damageParts().get(0).getTarget());
        assertEquals("1к8@heal", result.damageParts().get(1).getFormula());
        assertEquals("self", result.damageParts().get(1).getTarget());
        assertEquals("2к6", result.damageFormula());
    }

    @Test
    void prefersStructuredTargetOverLegacyTargetTag() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2к6@dmg.fire@target.self"));
        effect.setDamageFormulaTargets(List.of("choose"));
        spell.setEffect(effect);

        var result = extractor.extract(spell, "");

        assertEquals("2к6@dmg.fire", result.damageParts().getFirst().getFormula());
        assertEquals("choose", result.damageParts().getFirst().getTarget());
    }

    @Test
    void keepsTargetStateTokensInsideFormula() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2к6@dmg.fire@target.notFull"));
        spell.setEffect(effect);

        var result = extractor.extract(spell, "");

        assertEquals("2к6@dmg.fire@target.notFull", result.damageParts().getFirst().getFormula());
        assertEquals("selected", result.damageParts().getFirst().getTarget());
    }

    @Test
    void fallsBackToSelectedTargetWhenTargetIsMissingOrUnknown() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setDamageFormulas(List.of("2к6@dmg.fire", "1к6@dmg.cold"));
        effect.setDamageFormulaTargets(List.of("target.separate"));
        spell.setEffect(effect);

        var result = extractor.extract(spell, "");

        assertEquals("selected", result.damageParts().get(0).getTarget());
        assertEquals("selected", result.damageParts().get(1).getTarget());
    }

    @Test
    void ignoresRollThatIsNotDamageOrHealing() {
        Spell spell = new Spell();

        var result = extractor.extract(spell,
                "Существо добавляет {@roll 1к4} к любой проверке характеристики.");

        assertNull(result.damageFormula());
        assertNull(result.damageType());
        assertNull(result.damageParts());
        assertNull(result.isHealing());
    }

    @Test
    void doesNotTreatHealingPreventionAsHealing() {
        Spell spell = new Spell();

        var result = extractor.extract(spell,
                "Цель получает {@roll 1к10} урона некротической энергией "
                        + "и не может восстанавливать хиты до конца следующего хода.");

        assertEquals("1к10", result.damageFormula());
        assertEquals("necrotic", result.damageType());
        assertEquals("1к10@dmg.necrotic", result.damageParts().getFirst().getFormula());
        assertNull(result.isHealing());
    }

    @Test
    void extractsHalfDamageOnSuccessfulSaveFromText() {
        Spell spell = new Spell();

        var result = extractor.extract(spell,
                "При успешном спасброске существо получает половину этого урона.");

        assertEquals("half", result.saveEffect());
    }

    @Test
    void structuredSaveEffectHasPriorityOverText() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setSaveEffect(SpellSaveEffect.SPECIAL);
        spell.setEffect(effect);

        var result = extractor.extract(spell,
                "При успешном спасброске существо получает половину этого урона.");

        assertEquals("special", result.saveEffect());
    }

    /** Исход «провал удваивает урон» уходит в выгрузку словом VTTG {@code double}. */
    @Test
    void doubleSaveEffectIsExportedLowercase() {
        Spell spell = new Spell();
        SpellEffect effect = new SpellEffect();
        effect.setSaveEffect(SpellSaveEffect.DOUBLE);
        spell.setEffect(effect);

        var result = extractor.extract(spell, "");

        assertEquals("double", result.saveEffect());
    }
}
