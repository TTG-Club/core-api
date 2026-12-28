package club.ttg.dnd5.domain.common.model;

import club.ttg.dnd5.domain.beastiary.model.CreatureTrait;
import club.ttg.dnd5.domain.beastiary.model.action.AttackType;
import club.ttg.dnd5.domain.beastiary.model.action.CreatureAction;
import club.ttg.dnd5.domain.beastiary.model.action.CreatureActionEffect;
import club.ttg.dnd5.domain.beastiary.model.spellcasting.CreatureSpellGroup;
import club.ttg.dnd5.domain.beastiary.model.spellcasting.CreatureSpellUsageMode;
import club.ttg.dnd5.domain.beastiary.rest.dto.ActionRequest;
import club.ttg.dnd5.domain.common.dictionary.Ability;
import club.ttg.dnd5.domain.common.dictionary.DamageType;
import club.ttg.dnd5.domain.common.dictionary.RechargeType;
import club.ttg.dnd5.domain.character_class.model.mechanics.ClassMechanics;
import club.ttg.dnd5.domain.feat.model.mechanics.FeatMechanics;
import club.ttg.dnd5.domain.species.model.SpeciesFeature;
import club.ttg.dnd5.domain.spell.model.SpellCastingTime;
import club.ttg.dnd5.domain.spell.model.SpellEffect;
import club.ttg.dnd5.domain.spell.model.enums.CastingUnit;
import club.ttg.dnd5.domain.spell.model.enums.AreaOfEffectType;
import club.ttg.dnd5.domain.spell.model.enums.SpellSaveEffect;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Контракт JSONB с мастерской сайта: поля, которые шлёт редактор заклинания и
 * редактор существа, обязаны пережить сериализацию в обе стороны.
 *
 * <p>Неизвестные поля Jackson молча выбрасывает, поэтому пропущенное поле в
 * модели выглядит как «сайт ничего не прислал» — такой тест ловит это раньше
 * продакшена.</p>
 */
class VttgJsonContractTest {
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    @Test
    void spellEffectKeepsParallelDamagePartArrays() throws Exception {
        String json = """
                {
                  "damageFormulas": ["3к6@dmg.necrotic@target.type.undead", "1к6@heal"],
                  "damageFormulaTargets": ["selected", "self"],
                  "damageFormulaRequiresDamage": [false, true]
                }
                """;

        SpellEffect effect = mapper.readValue(json, SpellEffect.class);

        assertEquals(List.of("selected", "self"), effect.getDamageFormulaTargets());
        assertEquals(List.of(false, true), effect.getDamageFormulaRequiresDamage());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains("damageFormulaRequiresDamage"));
    }

    @Test
    void spellEffectKeepsDeliveryAttackBonusAndScaling() throws Exception {
        String json = """
                {
                  "deliveryType": "sight",
                  "attackBonus": 2,
                  "scaling": {
                    "additionalDice": "1к6",
                    "additionalTargets": 1,
                    "additionalAreaSize": 20,
                    "description": "Урон увеличивается на 1к6 за круг."
                  },
                  "cantripScalingTiers": [
                    {
                      "level": 5,
                      "parts": [
                        { "formula": "2к12@dmg.necrotic", "target": "selected", "requiresDamage": true }
                      ]
                    }
                  ]
                }
                """;

        SpellEffect effect = mapper.readValue(json, SpellEffect.class);

        assertEquals("sight", effect.getDeliveryType());
        assertEquals(2, effect.getAttackBonus());
        assertEquals("1к6", effect.getScaling().getAdditionalDice());
        assertEquals(1, effect.getScaling().getAdditionalTargets());
        assertEquals(20, effect.getScaling().getAdditionalAreaSize());
        assertEquals(5, effect.getCantripScalingTiers().getFirst().getLevel());
        assertEquals("2к12@dmg.necrotic",
                effect.getCantripScalingTiers().getFirst().getParts().getFirst().getFormula());
        assertEquals(Boolean.TRUE,
                effect.getCantripScalingTiers().getFirst().getParts().getFirst().getRequiresDamage());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains("\"deliveryType\":\"sight\""));
        assertTrue(serialized.contains("\"attackBonus\":2"));
        assertTrue(serialized.contains("\"additionalAreaSize\":20"));
        assertTrue(serialized.contains("\"cantripScalingTiers\""));
    }

    @Test
    void activeEffectKeepsTurnDurationAndOneShotFields() throws Exception {
        String json = """
                {
                  "id": "effect-1",
                  "name": "Луч слабости",
                  "description": "",
                  "disabled": false,
                  "origin": "spell",
                  "transfer": false,
                  "duration": { "type": "turn", "turnAnchor": "source", "turnTiming": "end" },
                  "changes": [],
                  "flags": ["attack.disadvantage"],
                  "consumeOn": "carrierAttack",
                  "applyOnSuccessOnly": true,
                  "conditionImmunities": ["poisoned"],
                  "damageParts": [
                    { "formula": "2к8@dmg.poison", "target": "selected", "requiresDamage": true }
                  ]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals("turn", effect.getDuration().getType());
        assertEquals("source", effect.getDuration().getTurnAnchor());
        assertEquals("end", effect.getDuration().getTurnTiming());
        assertEquals("carrierAttack", effect.getConsumeOn());
        assertEquals(Boolean.TRUE, effect.getApplyOnSuccessOnly());
        assertEquals(List.of("poisoned"), effect.getConditionImmunities());
        assertEquals(Boolean.TRUE, effect.getDamageParts().getFirst().getRequiresDamage());
        // Тип урона живёт токеном формулы: отдельное поле мастерская больше не шлёт.
        assertNull(effect.getDamageParts().getFirst().getType());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains("\"turnAnchor\":\"source\""));
        assertTrue(serialized.contains("\"turnTiming\":\"end\""));
        assertTrue(serialized.contains("\"consumeOn\":\"carrierAttack\""));
        assertTrue(serialized.contains("\"applyOnSuccessOnly\":true"));
        assertTrue(serialized.contains("\"conditionImmunities\":[\"poisoned\"]"));
        assertTrue(serialized.contains("\"requiresDamage\":true"));
    }

    /**
     * Флаги — свободный список строк, и бэкенд их не знает. Тест закрепляет
     * именно это: словарь растёт на стороне системы D&D, а сюда новые ключи
     * («против магии», понавыковые) обязаны доезжать без правок модели.
     */
    @Test
    void activeEffectKeepsUnknownToBackendFlagKeys() throws Exception {
        String json = """
                {
                  "id": "effect-2",
                  "name": "Мантия сопротивления заклинаниям",
                  "origin": "item",
                  "transfer": true,
                  "duration": { "type": "permanent" },
                  "changes": [],
                  "flags": ["save.advantage.vsMagic", "skill.perception.advantage"]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(
                List.of("save.advantage.vsMagic", "skill.perception.advantage"),
                effect.getFlags());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains("\"save.advantage.vsMagic\""));
        assertTrue(serialized.contains("\"skill.perception.advantage\""));
    }

    /**
     * Условный урон по виду атаки описывается изменением с ключом
     * {@code damage.ranged} и кость-формулой в значении: движок системы
     * собирает такие в момент броска. Отдельного поля условия у части урона для
     * этого не нужно, и тест держит форму, на которую опираются записи каталога.
     */
    @Test
    void activeEffectKeepsDiceValuedDamageChange() throws Exception {
        String json = """
                {
                  "id": "effect-3",
                  "name": "Дварфийский метатель",
                  "origin": "item",
                  "transfer": true,
                  "duration": { "type": "permanent" },
                  "flags": [],
                  "changes": [
                    {
                      "key": "damage.ranged",
                      "mode": "add",
                      "value": "1к8@dmg.force",
                      "priority": 20
                    }
                  ]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);
        ActiveEffect.Change change = effect.getChanges().getFirst();

        assertEquals("damage.ranged", change.getKey());
        assertEquals("1к8@dmg.force", change.getValue());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains("\"key\":\"damage.ranged\""));
    }

    /**
     * Замена свойств оружия эффектом («Дубинка», система с 0.8.96): ключи
     * {@code weapon.*}, значения — не только формулы ({@code spell}, {@code force},
     * кость со скобками {@code к(…)}), а условие — строка с кавычками и ключами
     * вида оружия листа VTTG. Бэкенд строки не разбирает: всё обязано вернуться
     * тем же, включая вариант.
     */
    @Test
    void activeEffectKeepsWeaponOverrideChanges() throws Exception {
        String json = """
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
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);
        List<ActiveEffect.Change> changes = effect.getChanges();

        assertEquals("weapon.damageDice", changes.get(0).getKey());
        assertEquals("(1 + steps(@level, 17))к(8 + 2 * steps(@level, 5, 11) - 6 * steps(@level, 17))",
                changes.get(0).getValue());
        assertEquals("spell", changes.get(1).getValue());
        assertEquals("force", changes.get(2).getValue());
        assertEquals("weapon.baseType === \"club, quarterstaff\"", changes.get(2).getCondition());
        assertEquals("Урон", effect.getVariant().getGroup());
        assertEquals("Силовой", effect.getVariant().getLabel());

        String serialized = mapper.writeValueAsString(effect);

        assertEquals(mapper.readTree(json), mapper.readTree(serialized));
        assertTrue(serialized.contains(
                "\"condition\":\"weapon.baseType === \\\"club, quarterstaff\\\"\""));
    }

    /**
     * Безоружный удар («Боевые искусства», «Усиленные удары»): режим {@code upgrade}
     * у кости смысловой, значения-списки через запятую с пробелом, составное
     * условие через {@code &&} и флаг {@code unarmed.bonusAction} — всё обязано
     * вернуться символ в символ: бэкенд не нормализует строки и режим не подставляет.
     */
    @Test
    void activeEffectKeepsUnarmedStrikeOverrides() throws Exception {
        String json = """
                {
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
                      "priority": 20 },
                    { "key": "weapon.damageType", "mode": "override",
                      "value": "force, weapon",
                      "condition": "weapon.baseType === \\"unarmed-strike\\"",
                      "priority": 20 },
                    { "key": "attack.melee", "mode": "add",
                      "value": "1",
                      "condition": "attack.unarmed === true",
                      "priority": 20 }
                  ],
                  "flags": ["unarmed.bonusAction"]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);
        List<ActiveEffect.Change> changes = effect.getChanges();

        assertEquals("upgrade", changes.get(0).getMode());
        assertEquals("1к(6 + 2 * steps(@classLevel, 5, 11, 17))", changes.get(0).getValue());
        assertEquals("weapon.baseType === \"unarmed-strike\" && self.armor === \"none\""
                + " && self.armor === \"noShield\"", changes.get(0).getCondition());
        assertEquals("override", changes.get(1).getMode());
        assertEquals("strength, dexterity", changes.get(1).getValue());
        assertEquals("force, weapon", changes.get(2).getValue());
        assertEquals("weapon.baseType === \"unarmed-strike\"", changes.get(2).getCondition());
        assertEquals("attack.unarmed === true", changes.get(3).getCondition());
        assertEquals(List.of("unarmed.bonusAction"), effect.getFlags());

        String serialized = mapper.writeValueAsString(effect);

        assertEquals(mapper.readTree(json), mapper.readTree(serialized));
    }

    /**
     * Безоружный удар, этапы 5–6, строки изменений: «Боевые искусства» с условием
     * эффекта о листе ({@code rollCondition}), оружие монаха (категория, дальность,
     * свойство в условии), стиль «Безоружный бой» (две кости {@code upgrade},
     * {@code self.weapon}), «Драчун в таверне» ({@code damageDice.reroll}), «Борец»
     * ({@code target.grappledBySelf} + флаг) и бонус удара из запаса
     * ({@code attack.flurry}). Новых полей нет — только значения в строках.
     */
    @Test
    void activeEffectKeepsUnarmedStage56Changes() throws Exception {
        String json = """
                [
                  {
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
                      { "key": "weapon.attackAbility", "mode": "override",
                        "value": "strength, dexterity",
                        "condition": "weapon.baseType === \\"unarmed-strike\\" && self.armor === \\"none\\" && self.armor === \\"noShield\\"" }
                    ],
                    "flags": ["unarmed.bonusAction"]
                  },
                  {
                    "id": "monk-monk-weapons",
                    "name": "Боевые искусства: оружие монаха",
                    "origin": "feature",
                    "changes": [
                      { "key": "weapon.damageDice", "mode": "upgrade",
                        "value": "1к(6 + 2 * steps(@classLevel, 5, 11, 17))",
                        "condition": "weapon.category === \\"simple\\" && weapon.rangeType === \\"melee\\" && self.armor === \\"none\\" && self.armor === \\"noShield\\"" },
                      { "key": "weapon.attackAbility", "mode": "override",
                        "value": "strength, dexterity",
                        "condition": "weapon.category === \\"martial\\" && weapon.rangeType === \\"melee\\" && weapon.property === \\"light\\" && self.armor === \\"none\\" && self.armor === \\"noShield\\"" }
                    ]
                  },
                  {
                    "id": "unarmed-fighting-phb",
                    "name": "Сражение голыми руками",
                    "origin": "feature",
                    "changes": [
                      { "key": "weapon.damageDice", "mode": "upgrade", "value": "1к6",
                        "condition": "weapon.baseType === \\"unarmed-strike\\"" },
                      { "key": "weapon.damageDice", "mode": "upgrade", "value": "1к8",
                        "condition": "weapon.baseType === \\"unarmed-strike\\" && self.weapon === \\"none\\" && self.armor === \\"noShield\\"" }
                    ]
                  },
                  {
                    "id": "tavern-brawler-reroll",
                    "name": "Драчун в таверне: переброс",
                    "origin": "feature",
                    "changes": [
                      { "key": "damageDice.reroll", "mode": "add", "value": "1",
                        "condition": "attack.unarmed === true" }
                    ]
                  },
                  {
                    "id": "grappler-advantage",
                    "name": "Борец: преимущество",
                    "origin": "feature",
                    "rollCondition": "target.grappledBySelf",
                    "flags": ["attack.advantage"]
                  },
                  {
                    "id": "flurry-bonus",
                    "name": "Удар из запаса",
                    "changes": [
                      { "key": "damage.melee", "mode": "add", "value": "2",
                        "condition": "attack.flurry === true" }
                    ]
                  }
                ]
                """;

        ActiveEffect[] effects = mapper.readValue(json, ActiveEffect[].class);

        assertEquals("self.armor === \"none\" && self.armor === \"noShield\"",
                effects[0].getRollCondition());
        assertEquals("upgrade", effects[2].getChanges().get(1).getMode());
        assertEquals("damageDice.reroll", effects[3].getChanges().getFirst().getKey());
        assertEquals("target.grappledBySelf", effects[4].getRollCondition());
        assertEquals(List.of("attack.advantage"), effects[4].getFlags());
        assertEquals("attack.flurry === true", effects[5].getChanges().getFirst().getCondition());
        for (ActiveEffect effect : effects) {
            assertTrue(effect.unknownFields().isEmpty(), "все поля объявлены: " + effect.getId());
        }

        assertEquals(mapper.readTree(json), mapper.readTree(mapper.writeValueAsString(effects)));
    }

    /**
     * «Шквал ударов»: кнопка умения ({@code activation: use}, цена хода {@code bonus},
     * счётчик {@code focus}) кладёт запас до конца текущего хода — срок {@code turn} с
     * якорем и моментом, признак {@code turnCurrent} и строка
     * {@code unarmed.freeStrikes}. {@code cost} и {@code turnCurrent} модель не
     * объявляет — они обязаны пройти как незнакомые ключи, без потерь.
     */
    @Test
    void activeEffectKeepsFlurryOfBlowsActivationAndCurrentTurn() throws Exception {
        String json = """
                {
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
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals("use", effect.getActivation().getMode());
        assertEquals("focus", effect.getActivation().getCounter());
        assertNull(effect.getActivation().getAmount());
        assertEquals("bonus", effect.getActivation().unknownFields().get("cost").asText());
        assertEquals("turn", effect.getDuration().getType());
        assertEquals("carrier", effect.getDuration().getTurnAnchor());
        assertEquals("end", effect.getDuration().getTurnTiming());
        assertTrue(effect.unknownFields().get("turnCurrent").asBoolean());
        assertEquals("unarmed.freeStrikes", effect.getChanges().getFirst().getKey());

        String serialized = mapper.writeValueAsString(effect);

        assertEquals(mapper.readTree(json), mapper.readTree(serialized));
        assertTrue(serialized.contains("\"activation\":{\"mode\":\"use\",\"counter\":\"focus\",\"cost\":\"bonus\"}"));
        assertTrue(serialized.contains("\"turnCurrent\":true"));
    }

    /**
     * Срабатывания приёмов безоружного удара и кары паладина: роль, получатель
     * (в том числе «по выбору» с радиусом и условием кандидата), условие, лимит,
     * спрос разрешения, цена хода, оплата счётчиком и ячейкой, спасбросок с
     * {@code altAbilities} и {@code dcFormula}, действия {@code applyCondition} со
     * сроком, {@code damage} формулой с типом и {@code move push}. Бэкенд их не
     * разбирает — элемент возвращается байт в байт.
     */
    @Test
    void activeEffectKeepsUnarmedStage56Triggers() throws Exception {
        String json = """
                {
                  "id": "unarmed-triggers",
                  "name": "Срабатывания безоружного удара",
                  "triggers": [
                    {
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
                    },
                    {
                      "id": "trigger_hand_of_harm",
                      "event": "attackRoll",
                      "role": "attacker",
                      "recipient": "other",
                      "condition": "attack.landed === true && attack.kind === \\"unarmed\\"",
                      "limit": { "max": 1, "per": "turn" },
                      "pay": [{ "kind": "counter", "counter": "focus" }],
                      "actions": [
                        { "type": "damage",
                          "parts": [{ "formula": "1к(6 + 2 * steps(@classLevel, 5, 11, 17)) + @mod.wis", "type": "necrotic" }] }
                      ]
                    },
                    {
                      "id": "trigger_topple",
                      "event": "attackRoll",
                      "role": "attacker",
                      "recipient": "other",
                      "condition": "attack.landed === true && attack.flurry === true",
                      "save": { "ability": "dexterity", "dc": 0, "dcFormula": "8 + @prof + @mod.wis" },
                      "actions": [{ "type": "applyCondition", "conditionKey": "prone", "on": "failed" }]
                    },
                    {
                      "id": "trigger_punch_and_grab",
                      "event": "attackRoll",
                      "role": "attacker",
                      "recipient": "other",
                      "condition": "attack.landed === true && attack.kind === \\"unarmed\\"",
                      "limit": { "max": 1, "per": "turn" },
                      "ask": true,
                      "save": { "ability": "strength", "altAbilities": ["dexterity"], "dc": 0,
                                "dcFormula": "8 + @prof + @mod.str" },
                      "actions": [{ "type": "applyCondition", "conditionKey": "grappled", "on": "failed" }]
                    },
                    {
                      "id": "trigger_tavern_push",
                      "event": "attackRoll",
                      "role": "attacker",
                      "recipient": "other",
                      "condition": "attack.landed === true && attack.kind === \\"unarmed\\"",
                      "limit": { "max": 1, "per": "turn" },
                      "ask": true,
                      "actions": [{ "type": "move", "kind": "push", "distance": 5 }]
                    },
                    {
                      "id": "trigger_unarmed_fighting_grapple",
                      "event": "turnStart",
                      "recipient": "choice",
                      "choice": { "radius": 5, "condition": "target.grappledBySelf", "optional": true },
                      "actions": [{ "type": "damage", "parts": [{ "formula": "1к4", "type": "bludgeoning" }] }]
                    },
                    {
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
                    }
                  ]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(7, effect.getTriggers().size());
        assertEquals("dexterity",
                effect.getTriggers().get(3).get("save").get("altAbilities").get(0).asText());
        assertEquals("push", effect.getTriggers().get(4).get("actions").get(0).get("kind").asText());
        assertEquals("choice", effect.getTriggers().get(5).get("recipient").asText());
        assertEquals("spellSlot", effect.getTriggers().get(6).get("pay").get(0).get("kind").asText());

        String serialized = mapper.writeValueAsString(effect);
        String authoredTriggers = mapper.writeValueAsString(mapper.readTree(json).get("triggers"));

        // Байт-в-байт с присланным: порядок ключей, типы значений, экранирование.
        assertTrue(serialized.contains("\"triggers\":" + authoredTriggers));
        assertTrue(serialized.contains("\"formula\":\"(1 + @paid.slotLevel)к8\""));
    }

    /**
     * Спасбросок урона каждый ход: {@code dc = 0} — это «Сл наложившего», а не
     * «не задано», поэтому ноль обязан пережить круг, а не выпасть как пустое.
     */
    @Test
    void activeEffectKeepsRecurringDamageSaveWithSourceDc() throws Exception {
        String json = """
                {
                  "id": "effect-4",
                  "name": "Кислота",
                  "effectTarget": "target",
                  "recurringDamage": {
                    "damageParts": [{ "formula": "2к4@dmg.acid" }],
                    "timing": "endOfTurn",
                    "save": { "ability": "constitution", "dc": 0, "onSuccess": "half" }
                  }
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);
        ActiveEffect.Save save = effect.getRecurringDamage().getSave();

        assertEquals("constitution", save.getAbility());
        assertEquals(0, save.getDc());
        assertEquals("half", save.getOnSuccess());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains(
                "\"save\":{\"ability\":\"constitution\",\"dc\":0,\"onSuccess\":\"half\"}"));
    }

    @Test
    void activeEffectKeepsExhaustionLevel() throws Exception {
        String json = """
                {
                  "id": "effect-5",
                  "name": "Истощение",
                  "conditionKey": "exhaustion",
                  "exhaustionLevel": 2
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(2, effect.getExhaustionLevel());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains("\"exhaustionLevel\":2"));
    }

    /**
     * Срабатывания бэкенд не разбирает: элемент обязан вернуться ровно таким, каким
     * его прислала мастерская, — с нулевой Сл, строками условий в кавычках и
     * событиями, которых текущий движок ещё не знает ({@code rest}).
     */
    @Test
    void activeEffectKeepsTriggersAsAuthored() throws Exception {
        String json = """
                {
                  "id": "effect-6",
                  "name": "Срабатывания",
                  "triggers": [
                    {
                      "id": "trigger_moonbeam_enter",
                      "event": "enter",
                      "save": { "ability": "constitution", "dc": 0 },
                      "actions": [
                        { "type": "damage", "parts": [{ "formula": "2d10@dmg.radiant" }], "on": "always", "halfOnSave": true }
                      ],
                      "limit": { "max": 1, "per": "turn", "key": "moonbeam" }
                    },
                    {
                      "id": "trigger_stench",
                      "event": "turnStart",
                      "save": { "ability": "constitution", "dc": 12 },
                      "actions": [
                        { "type": "applyCondition", "conditionKey": "poisoned", "duration": { "type": "rounds", "value": 1 } }
                      ]
                    },
                    {
                      "id": "trigger_fire",
                      "event": "damageTaken",
                      "condition": "damage.type === \\"fire\\"",
                      "actions": [{ "type": "applyTag", "tag": "noRegen", "label": "Без регенерации" }]
                    },
                    {
                      "id": "trigger_fortitude",
                      "event": "hpZero",
                      "condition": "damage.type !== \\"radiant\\" && damage.isCritical === false",
                      "save": { "ability": "constitution", "dc": 5, "dcFormula": "5 + @damage" },
                      "actions": [{ "type": "setHp", "value": 1, "on": "saved" }]
                    },
                    {
                      "id": "trigger_fire_aura",
                      "event": "turnEnd",
                      "turnOf": "source",
                      "actions": [{ "type": "damage", "parts": [{ "formula": "1d10@dmg.fire" }] }]
                    },
                    {
                      "id": "trigger_rest",
                      "event": "rest",
                      "actions": [{ "type": "removeSelf" }]
                    }
                  ]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(6, effect.getTriggers().size());
        assertEquals("damage.type === \"fire\"", effect.getTriggers().get(2).get("condition").asText());
        assertEquals("rest", effect.getTriggers().getLast().get("event").asText());

        String serialized = mapper.writeValueAsString(effect);
        String authoredTriggers = mapper.writeValueAsString(mapper.readTree(json).get("triggers"));

        // Байт-в-байт с присланным: порядок ключей, типы значений, экранирование.
        assertTrue(serialized.contains("\"triggers\":" + authoredTriggers));
        assertTrue(serialized.contains("\"save\":{\"ability\":\"constitution\",\"dc\":0}"));
        assertTrue(serialized.contains("\"condition\":\"damage.type === \\\"fire\\\"\""));
        assertTrue(serialized.contains("\"event\":\"rest\""));
    }

    /**
     * Поля системы 0.8.62: применение и включение, вариант, условие наложения,
     * условие броска и аура с радиусом формулой. Без них редактор сохранял
     * настроенный эффект, а компендиум получал предмет, который просто надет.
     */
    @Test
    void activeEffectKeepsActivationVariantAndConditions() throws Exception {
        String json = """
                {
                  "id": "effect-activation",
                  "name": "Ярость",
                  "activation": { "mode": "toggle", "counter": "rages", "amount": 2 },
                  "variant": { "group": "вариант", "label": "Оглушение", "pick": "random" },
                  "landingCondition": "source.weaponMastery === true",
                  "rollCondition": "target.allyAdjacent",
                  "aura": {
                    "radius": 10,
                    "target": "allies",
                    "applyToSelf": true,
                    "radiusFormula": "10 + 20 * floor(@classLevel / 18)",
                    "whileCapable": true
                  }
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals("toggle", effect.getActivation().getMode());
        assertEquals("rages", effect.getActivation().getCounter());
        assertEquals(2, effect.getActivation().getAmount());
        assertEquals("вариант", effect.getVariant().getGroup());
        assertEquals("random", effect.getVariant().getPick());
        assertEquals("source.weaponMastery === true", effect.getLandingCondition());
        assertEquals("target.allyAdjacent", effect.getRollCondition());
        assertEquals("10 + 20 * floor(@classLevel / 18)", effect.getAura().getRadiusFormula());
        assertEquals(Boolean.TRUE, effect.getAura().getWhileCapable());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains("\"activation\":{\"mode\":\"toggle\",\"counter\":\"rages\",\"amount\":2}"));
        assertTrue(serialized.contains("\"landingCondition\":\"source.weaponMastery === true\""));
        assertTrue(serialized.contains("\"rollCondition\":\"target.allyAdjacent\""));
        assertTrue(serialized.contains("\"radiusFormula\":\"10 + 20 * floor(@classLevel / 18)\""));
        assertTrue(serialized.contains("\"whileCapable\":true"));
    }

    /** Дальность применения системы 0.8.87 («Божественная искра» — 30 фт). */
    @Test
    void activeEffectKeepsActivationRange() throws Exception {
        String json = """
                {
                  "id": "effect-divine-spark",
                  "name": "Божественная искра",
                  "activation": { "mode": "use", "counter": "channel-divinity", "range": 30 }
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(30, effect.getActivation().getRange());
        assertTrue(effect.getActivation().unknownFields().isEmpty());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains(
                "\"activation\":{\"mode\":\"use\",\"counter\":\"channel-divinity\",\"range\":30}"));
    }

    /**
     * Незнакомые ключи переживают круг у каждого вложенного объекта эффекта, а
     * не только у спасброска, строки изменения и ауры.
     */
    @Test
    void activeEffectNestedObjectsKeepUnknownKeys() throws Exception {
        String json = """
                {
                  "id": "effect-nested-future",
                  "duration": { "type": "round", "value": 1, "futureDuration": 1 },
                  "changes": [
                    { "key": "armorClass", "mode": "add", "value": "1",
                      "step": { "by": 1, "per": "turn", "futureStep": 2 } }
                  ],
                  "variant": { "group": "g", "futureVariant": 3 },
                  "activation": { "mode": "use", "futureActivation": 4 },
                  "charges": { "max": 3, "current": 3, "futureCharges": 5 },
                  "recurringSave": { "ability": "wisdom", "dc": 0, "futureRecurringSave": 6 },
                  "recurringDamage": { "timing": "turnStart", "futureRecurringDamage": 7 },
                  "escape": { "by": "self", "check": { "skill": "athletics", "dc": 14, "futureCheck": 8 },
                    "futureEscape": 9 },
                  "stages": [ { "label": "I", "futureStage": 10 } ]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(1, effect.getDuration().unknownFields().get("futureDuration").asInt());
        assertEquals(2, effect.getChanges().getFirst().getStep().unknownFields().get("futureStep").asInt());
        assertEquals(3, effect.getVariant().unknownFields().get("futureVariant").asInt());
        assertEquals(4, effect.getActivation().unknownFields().get("futureActivation").asInt());
        assertEquals(5, effect.getCharges().unknownFields().get("futureCharges").asInt());
        assertEquals(6, effect.getRecurringSave().unknownFields().get("futureRecurringSave").asInt());
        assertEquals(7, effect.getRecurringDamage().unknownFields().get("futureRecurringDamage").asInt());
        assertEquals(8, effect.getEscape().getCheck().unknownFields().get("futureCheck").asInt());
        assertEquals(9, effect.getEscape().unknownFields().get("futureEscape").asInt());
        assertEquals(10, effect.getStages().getFirst().unknownFields().get("futureStage").asInt());

        assertEquals(mapper.writeValueAsString(mapper.readTree(json)), mapper.writeValueAsString(effect));
    }

    /**
     * Срабатывания 0.8.62 идут как есть: получатель «всем в радиусе» с радиусом,
     * отдых, режим спасброска, уменьшение максимума хитов, повторный спасбросок
     * наложенного состояния и счётчик отметки.
     */
    @Test
    void activeEffectKeepsAreaRecipientRestAndMaxHpTriggers() throws Exception {
        String json = """
                {
                  "id": "effect-triggers-v3",
                  "name": "Споры и отдых",
                  "triggers": [
                    {
                      "id": "trigger_spores",
                      "event": "hpZero",
                      "recipient": "area",
                      "area": { "radius": 10, "target": "enemies" },
                      "save": { "ability": "constitution", "dc": 12, "mode": "advantage" },
                      "actions": [
                        {
                          "type": "applyCondition",
                          "conditionKey": "poisoned",
                          "recurringSave": { "ability": "constitution", "dc": 12, "timing": "endOfTurn" }
                        },
                        { "type": "applyTag", "tag": "spores", "stack": true }
                      ]
                    },
                    {
                      "id": "trigger_drain",
                      "event": "applied",
                      "actions": [{ "type": "reduceMaxHp", "amount": "@damage", "endsOnRest": "long" }]
                    },
                    {
                      "id": "trigger_rest",
                      "event": "rest",
                      "restType": "short",
                      "actions": [{ "type": "removeSelf" }]
                    }
                  ]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);
        String serialized = mapper.writeValueAsString(effect);
        String authoredTriggers = mapper.writeValueAsString(mapper.readTree(json).get("triggers"));

        // Байт-в-байт: срабатывания лежат JsonNode и не разбираются по полям
        assertTrue(serialized.contains("\"triggers\":" + authoredTriggers));
        assertEquals("area", effect.getTriggers().getFirst().get("recipient").asText());
        assertEquals(10, effect.getTriggers().getFirst().get("area").get("radius").asInt());
        assertEquals("short", effect.getTriggers().getLast().get("restType").asText());
    }

    /**
     * Срабатывания 0.9: получатель «по выбору» со своим блоком и собственные
     * срабатывания наложенного состояния. Оба поля лежат ВНУТРИ
     * {@code triggers} — модель их не знает и знать не должна, но круг обязан
     * быть байт-в-байт: иначе автор заполнит их на сайте, а в компендиум
     * доедет пустое наложение.
     */
    @Test
    void activeEffectKeepsChoiceRecipientAndNestedTriggers() throws Exception {
        String json = """
                {
                  "id": "effect-triggers-choice",
                  "name": "Аура живучести и Сон",
                  "triggers": [
                    {
                      "id": "trigger_heal",
                      "event": "turnStart",
                      "recipient": "choice",
                      "choice": {
                        "radius": 30,
                        "target": "allies",
                        "count": 2,
                        "condition": "self.creatureType === \\"undead\\"",
                        "optional": true,
                        "chooser": "source"
                      },
                      "actions": [
                        { "type": "damage", "parts": [{ "formula": "5@heal" }] }
                      ]
                    },
                    {
                      "id": "trigger_sleep",
                      "event": "applied",
                      "actions": [
                        {
                          "type": "applyCondition",
                          "conditionKey": "unconscious",
                          "triggers": [
                            {
                              "id": "trigger_wake",
                              "event": "damageTaken",
                              "actions": [{ "type": "removeSelf" }]
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);
        String serialized = mapper.writeValueAsString(effect);
        String authoredTriggers = mapper.writeValueAsString(mapper.readTree(json).get("triggers"));

        assertTrue(serialized.contains("\"triggers\":" + authoredTriggers));

        JsonNode choice = effect.getTriggers().getFirst().get("choice");

        assertEquals("choice", effect.getTriggers().getFirst().get("recipient").asText());
        assertEquals(30, choice.get("radius").asInt());
        assertEquals(2, choice.get("count").asInt());
        assertEquals("source", choice.get("chooser").asText());
        assertTrue(choice.get("optional").asBoolean());
        assertEquals("self.creatureType === \"undead\"", choice.get("condition").asText());

        JsonNode nested = effect
                .getTriggers()
                .getLast()
                .get("actions")
                .get(0)
                .get("triggers")
                .get(0);

        assertEquals("damageTaken", nested.get("event").asText());
        assertEquals("removeSelf", nested.get("actions").get(0).get("type").asText());
    }

    /**
     * Общий спасбросок и порог провала («Ручной арбалет дроу»: сон только при
     * провале на 5 или больше) доходят до VTTG без потерь.
     */
    @Test
    void activeEffectKeepsSharedSaveAndFailThreshold() throws Exception {
        String json = """
                {
                  "id": "effect-drow-sleep",
                  "name": "Бессознательный",
                  "applySave": { "ability": "constitution", "dc": 12, "onSuccess": "negate", "shared": true, "failBy": 5 }
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(Boolean.TRUE, effect.getApplySave().getShared());
        assertEquals(5, effect.getApplySave().getFailBy());

        JsonNode save = mapper.readTree(mapper.writeValueAsString(effect)).get("applySave");

        assertEquals(mapper.readTree(json).get("applySave"), save);
    }

    /**
     * Поля эффекта системы 0.8.66: «вырваться», ступени, заряды, растущие
     * модификаторы, сохранённый бросок, срок формулой, подавление состояний и
     * согласная цель. Без полей в модели API молча выбрасывал их при сохранении.
     *
     * <p>Круг байт-в-байт: ключи в JSON ниже идут в порядке объявления полей
     * модели — в этом порядке их и пишет Jackson. Нули ({@code dc},
     * {@code stageIndex}) — значения, а не «не задано», и обязаны пережить круг.</p>
     */
    @Test
    void activeEffectKeepsEscapeStagesChargesAndSteps() throws Exception {
        String json = """
                {
                  "id": "effect-v4",
                  "name": "Путы и нарастающее проклятие",
                  "origin": "spell",
                  "duration": { "type": "rounds" },
                  "changes": [
                    { "key": "attack.melee", "mode": "add", "value": "-1", "step": { "by": -1, "per": "turn", "until": -5 }, "priority": 20 },
                    { "key": "armorClass", "mode": "add", "value": "1", "step": { "by": 1, "per": "round" }, "priority": 20 }
                  ],
                  "flags": ["attack.disadvantage"],
                  "charges": { "max": 3, "current": 3, "endsWhenEmpty": true },
                  "savedRoll": "1к6",
                  "durationFormula": "1к4",
                  "applySave": { "ability": "constitution", "dc": 0, "onSuccess": "negate", "allowWilling": true },
                  "suppressConditions": ["paralyzed", "restrained"],
                  "escape": {
                    "by": "adjacent",
                    "cost": "move",
                    "moveCostFeet": 10,
                    "check": { "skill": "athletics", "dc": 0 },
                    "onSuccess": "removeCondition",
                    "label": "Вырвать из пут"
                  },
                  "stages": [
                    {
                      "label": "Ступень 1 — слабеющие удары",
                      "changes": [
                        { "key": "attack.melee", "mode": "add", "value": "-1", "step": { "by": -1, "per": "turn", "until": -5 }, "priority": 20 },
                        { "key": "armorClass", "mode": "add", "value": "1", "step": { "by": 1, "per": "round" }, "priority": 20 }
                      ],
                      "flags": ["attack.disadvantage"]
                    },
                    {
                      "label": "Ступень 2 — без отдыха",
                      "changes": [{ "key": "armorClass", "mode": "add", "value": "-2", "priority": 20 }],
                      "flags": ["attack.disadvantage", "rest.noBenefit.long"]
                    }
                  ],
                  "stageIndex": 0
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        ActiveEffect.Escape escape = effect.getEscape();

        assertEquals("adjacent", escape.getBy());
        assertEquals("move", escape.getCost());
        assertEquals(10, escape.getMoveCostFeet());
        assertEquals("athletics", escape.getCheck().getSkill());
        assertEquals(0, escape.getCheck().getDc());
        assertEquals("removeCondition", escape.getOnSuccess());
        assertEquals("Вырвать из пут", escape.getLabel());

        assertEquals(2, effect.getStages().size());
        assertEquals("Ступень 2 — без отдыха", effect.getStages().getLast().getLabel());
        assertEquals("-2", effect.getStages().getLast().getChanges().getFirst().getValue());
        assertEquals(
                List.of("attack.disadvantage", "rest.noBenefit.long"),
                effect.getStages().getLast().getFlags());
        assertEquals(0, effect.getStageIndex());

        assertEquals(3, effect.getCharges().getMax());
        assertEquals(3, effect.getCharges().getCurrent());
        assertEquals(Boolean.TRUE, effect.getCharges().getEndsWhenEmpty());
        assertEquals("1к6", effect.getSavedRoll());
        assertEquals("1к4", effect.getDurationFormula());
        assertEquals(List.of("paralyzed", "restrained"), effect.getSuppressConditions());
        assertEquals(Boolean.TRUE, effect.getApplySave().getAllowWilling());

        ActiveEffect.ChangeStep bounded = effect.getChanges().getFirst().getStep();
        ActiveEffect.ChangeStep unbounded = effect.getChanges().getLast().getStep();

        assertEquals(-1, bounded.getBy());
        assertEquals("turn", bounded.getPer());
        assertEquals(-5, bounded.getUntil());
        assertEquals(1, unbounded.getBy());
        assertEquals("round", unbounded.getPer());
        assertNull(unbounded.getUntil());

        assertEquals(
                mapper.writeValueAsString(mapper.readTree(json)),
                mapper.writeValueAsString(effect));
    }

    /**
     * «Вырваться» без проверки навыка: действие снимает эффект без броска.
     * Пустая проверка не должна появиться в выгрузке {@code null}-ом.
     */
    @Test
    void activeEffectKeepsEscapeWithoutCheck() throws Exception {
        String json = """
                {
                  "id": "effect-escape",
                  "name": "Схватывание",
                  "conditionKey": "grappled",
                  "escape": { "cost": "action", "onSuccess": "removeSelf" }
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals("action", effect.getEscape().getCost());
        assertEquals("removeSelf", effect.getEscape().getOnSuccess());
        assertNull(effect.getEscape().getBy());
        assertNull(effect.getEscape().getCheck());

        assertEquals(
                mapper.writeValueAsString(mapper.readTree(json)),
                mapper.writeValueAsString(effect));
    }

    /**
     * Срабатывания системы 0.8.66: цена, вопрос человеку, шанс, путь, снятое
     * состояние, получатель «наложивший», режим спасброска по условию и новые
     * действия. Всё это лежит ВНУТРИ {@code triggers}: модель их не знает, и круг
     * байт-в-байт страхует от того, что {@link JsonNode} заменят типом.
     */
    @Test
    void activeEffectKeepsTriggersOfSystem0866() throws Exception {
        String json = """
                {
                  "id": "effect-triggers-v4",
                  "name": "Срабатывания 0.8.66",
                  "triggers": [
                    {
                      "id": "trigger_drain",
                      "event": "damageTaken",
                      "recipient": "source",
                      "actions": [
                        { "type": "tempHp", "amount": "5", "mode": "add" },
                        { "type": "restore", "what": "spellSlot", "level": 2, "amount": 1 }
                      ]
                    },
                    {
                      "id": "trigger_release",
                      "event": "conditionLost",
                      "conditionKey": "restrained",
                      "actions": [{ "type": "restore", "what": "counter", "counter": "rages" }]
                    },
                    {
                      "id": "trigger_booming_blade",
                      "event": "moved",
                      "condition": "move.forced === false",
                      "everyFeet": 10,
                      "actions": [
                        { "type": "damage", "parts": [{ "formula": "1к8@dmg.thunder" }] },
                        { "type": "moveArea", "kind": "follow" }
                      ]
                    },
                    {
                      "id": "trigger_compulsion",
                      "event": "turnStart",
                      "cost": "move",
                      "moveCostFeet": 10,
                      "ask": true,
                      "asker": "source",
                      "chancePercent": 25,
                      "save": {
                        "ability": "wisdom",
                        "dc": 0,
                        "modeIf": [
                          { "condition": "self.hp.temp === 0", "mode": "advantage" },
                          { "condition": "target.isSource === true", "mode": "disadvantage" }
                        ],
                        "autoSuccessIf": "self.grounded === true",
                        "autoFailIf": "self.ability[\\"strength\\"] <= 10"
                      },
                      "actions": [
                        { "type": "notify", "text": "Двигайся в указанную сторону", "to": "source", "roll": "1d8", "on": "failed" },
                        { "type": "move", "kind": "push", "distance": 10, "from": "subject", "on": "failed" },
                        { "type": "moveArea", "kind": "away", "distance": 10 },
                        { "type": "dispel", "maxLevel": 3, "withoutLevel": true, "on": "saved" }
                      ]
                    },
                    {
                      "id": "trigger_power_word_heal",
                      "event": "applied",
                      "actions": [
                        { "type": "setHp", "value": 0, "toMax": true },
                        { "type": "revive", "full": true },
                        { "type": "revive", "hp": 1 },
                        { "type": "endCast", "whose": "recipient" },
                        { "type": "applyCondition", "conditionKey": "restrained", "locked": true, "endsOnExit": true }
                      ]
                    }
                  ]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(
                mapper.writeValueAsString(mapper.readTree(json)),
                mapper.writeValueAsString(effect));

        List<JsonNode> triggers = effect.getTriggers();
        JsonNode compulsion = triggers.get(3);
        JsonNode powerWord = triggers.getLast().get("actions");

        assertEquals("source", triggers.getFirst().get("recipient").asText());
        assertEquals("restrained", triggers.get(1).get("conditionKey").asText());
        assertEquals(10, triggers.get(2).get("everyFeet").asInt());
        assertEquals("move", compulsion.get("cost").asText());
        assertEquals(10, compulsion.get("moveCostFeet").asInt());
        assertTrue(compulsion.get("ask").asBoolean());
        assertEquals("source", compulsion.get("asker").asText());
        assertEquals(25, compulsion.get("chancePercent").asInt());
        assertEquals(2, compulsion.get("save").get("modeIf").size());
        assertEquals("self.ability[\"strength\"] <= 10", compulsion.get("save").get("autoFailIf").asText());
        assertTrue(powerWord.get(0).get("toMax").asBoolean());
        assertEquals("recipient", powerWord.get(3).get("whose").asText());
        assertTrue(powerWord.get(4).get("locked").asBoolean());
        assertTrue(powerWord.get(4).get("endsOnExit").asBoolean());
    }

    /**
     * Словарь системы 1.2.31: флаг «видит невидимое» — у эффекта и у его ступени —
     * и перенос зоны в выбранную точку ({@code moveArea} с {@code kind: point}) по
     * кнопке («Лунный луч»). Бэкенд ни флаги, ни виды сдвига не проверяет, и новые
     * значения обязаны пройти круг байт-в-байт.
     */
    @Test
    void activeEffectKeepsSeeInvisibleFlagAndMoveAreaToPoint() throws Exception {
        String json = """
                {
                  "id": "effect-vision",
                  "name": "Видение невидимого и перенос зоны",
                  "flags": ["vision.seeInvisible"],
                  "effectTarget": "self",
                  "triggers": [
                    {
                      "id": "trigger_moonbeam_move",
                      "event": "activate",
                      "cost": "action",
                      "actions": [{ "type": "moveArea", "kind": "point", "distance": 60 }]
                    }
                  ],
                  "stages": [{ "label": "I", "flags": ["vision.seeInvisible"] }]
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(
                mapper.writeValueAsString(mapper.readTree(json)),
                mapper.writeValueAsString(effect));

        JsonNode moveArea = effect.getTriggers().getFirst().get("actions").get(0);

        assertEquals(List.of("vision.seeInvisible"), effect.getFlags());
        assertEquals(List.of("vision.seeInvisible"), effect.getStages().getFirst().getFlags());
        assertEquals("activate", effect.getTriggers().getFirst().get("event").asText());
        assertEquals("point", moveArea.get("kind").asText());
        assertEquals(60, moveArea.get("distance").asInt());
    }

    /**
     * Поля системы, которых модель ещё не знает, у эффекта, спасброска при
     * наложении, строки изменения и ауры переживают круг: иначе следующее
     * обновление системы снова молча стирало бы заполненное. Значения — любого
     * вида JSON, {@code null} тоже остаётся.
     */
    @Test
    void activeEffectKeepsUnknownKeys() throws Exception {
        String json = """
                {
                  "id": "effect-future",
                  "name": "Из новой версии системы",
                  "changes": [
                    { "key": "armorClass", "mode": "add", "value": "1", "priority": 20, "futureScale": { "per": "level" } }
                  ],
                  "aura": { "radius": 10, "target": "allies", "futurePulse": true },
                  "applySave": { "ability": "wisdom", "dc": 0, "onSuccess": "negate", "futureRetry": [1, 2] },
                  "futureField": "как есть",
                  "futureCount": 3,
                  "futureNull": null
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals("как есть", effect.unknownFields().get("futureField").asText());
        assertEquals(3, effect.unknownFields().get("futureCount").asInt());
        assertTrue(effect.unknownFields().get("futureNull").isNull());
        assertEquals("level",
                effect.getChanges().getFirst().unknownFields().get("futureScale").get("per").asText());
        assertTrue(effect.getAura().unknownFields().get("futurePulse").asBoolean());
        assertEquals(2, effect.getApplySave().unknownFields().get("futureRetry").size());

        String serialized = mapper.writeValueAsString(effect);

        assertEquals(mapper.writeValueAsString(mapper.readTree(json)), serialized);
        // Карта — не поле модели: отдельным свойством она не пишется
        assertFalse(serialized.contains("unknownFields"));
    }

    /**
     * Порядок на выходе: известные поля в порядке объявления в модели, за ними
     * незнакомые — в том порядке, в каком пришли, где бы ни стояли во входе.
     */
    @Test
    void activeEffectWritesUnknownKeysAfterKnownFields() throws Exception {
        String json = """
                {
                  "futureFirst": 1,
                  "id": "effect-order",
                  "applySave": { "futureRetry": true, "ability": "wisdom" },
                  "futureSecond": 2,
                  "name": "Порядок"
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals(
                "{\"id\":\"effect-order\",\"name\":\"Порядок\","
                        + "\"applySave\":{\"ability\":\"wisdom\",\"futureRetry\":true},"
                        + "\"futureFirst\":1,\"futureSecond\":2}",
                mapper.writeValueAsString(effect));
    }

    /**
     * Зона заклинания — ещё одно значение строки {@code effectTarget}, а лечение
     * каждый ход — токен {@code @heal} в формуле части: модели правки не нужны,
     * но оба обязаны доходить как есть.
     */
    @Test
    void activeEffectKeepsSpellZoneDeliveryAndRecurringHealing() throws Exception {
        String json = """
                {
                  "id": "effect-7",
                  "name": "Зона лечения",
                  "effectTarget": "zone",
                  "areaTrigger": "stay",
                  "recurringDamage": {
                    "damageParts": [{ "formula": "10@heal" }],
                    "timing": "startOfTurn"
                  }
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);

        assertEquals("zone", effect.getEffectTarget());
        assertEquals("10@heal", effect.getRecurringDamage().getDamageParts().getFirst().getFormula());
        assertNull(effect.getRecurringDamage().getSave());

        String serialized = mapper.writeValueAsString(effect);

        assertTrue(serialized.contains("\"effectTarget\":\"zone\""));
        assertTrue(serialized.contains("\"formula\":\"10@heal\""));
    }

    /**
     * Механика действия существа: ровно то, что шлёт форма мастерской. Неизвестное поле
     * Jackson молча выбросит, и пропущенный геттер выглядел бы как «сайт ничего не прислал».
     */
    @Test
    void creatureActionKeepsAuthoredMechanics() throws Exception {
        String json = """
                {
                  "name": { "rus": "Укус", "eng": "Bite" },
                  "description": "Кусает",
                  "recharge": "D5",
                  "cooldownTurns": 3,
                  "effect": {
                    "attackType": "MELEE",
                    "attackBonus": 9,
                    "reach": 10,
                    "rangeNormal": 30,
                    "rangeLong": 120,
                    "damageParts": [
                      { "formula": "2к10 + 4@dmg.piercing", "target": "selected", "requiresDamage": false }
                    ],
                    "savingThrows": [ { "ability": "DEXTERITY", "dc": 17 } ],
                    "saveEffect": "HALF",
                    "areaOfEffect": { "type": "CONE", "value1": 30 },
                    "damageTypes": ["PIERCING"],
                    "activeEffects": [
                      { "id": "e1", "name": "Отравление", "origin": "feature", "effectTarget": "target" }
                    ]
                  }
                }
                """;

        ActionRequest request = mapper.readValue(json, ActionRequest.class);
        CreatureActionEffect effect = request.getEffect();

        assertEquals(RechargeType.D5, request.getRecharge());
        assertEquals(3, request.getCooldownTurns());
        assertEquals(AttackType.MELEE, effect.getAttackType());
        assertEquals(9, effect.getAttackBonus());
        assertEquals(10, effect.getReach());
        assertEquals(30, effect.getRangeNormal());
        assertEquals(120, effect.getRangeLong());
        assertEquals("2к10 + 4@dmg.piercing", effect.getDamageParts().getFirst().getFormula());
        assertEquals("selected", effect.getDamageParts().getFirst().getTarget());
        assertEquals(Ability.DEXTERITY, effect.getSavingThrows().iterator().next().getAbility());
        assertEquals(17, effect.getSavingThrows().iterator().next().getDc());
        assertEquals(SpellSaveEffect.HALF, effect.getSaveEffect());
        assertEquals(AreaOfEffectType.CONE, effect.getAreaOfEffect().getType());
        assertEquals(30, effect.getAreaOfEffect().getValue1());
        assertEquals(List.of(DamageType.PIERCING), List.copyOf(effect.getDamageTypes()));
        assertEquals("target", effect.getActiveEffects().getFirst().getEffectTarget());
    }

    /**
     * «Раз в N ходов» переживает JSONB записи, черты и порции заклинаний: класс без поля
     * молча выбросил бы его при чтении, и выгрузке нечего было бы отдать.
     */
    @Test
    void creatureEntriesKeepCooldownTurns() throws Exception {
        CreatureAction action = mapper.readValue("""
                {"name": "Ледяной вихрь", "cooldownTurns": 3}""", CreatureAction.class);
        CreatureTrait trait = mapper.readValue("""
                {"name": "Морозная вспышка", "cooldownTurns": 4}""", CreatureTrait.class);
        CreatureSpellGroup group = mapper.readValue("""
                {"mode": "COOLDOWN", "cooldownTurns": 5, "spells": []}""", CreatureSpellGroup.class);

        assertEquals(3, action.getCooldownTurns());
        assertEquals(4, trait.getCooldownTurns());
        assertEquals(CreatureSpellUsageMode.COOLDOWN, group.getMode());
        assertEquals(5, group.getCooldownTurns());
        assertTrue(mapper.writeValueAsString(action).contains("\"cooldownTurns\":3"));
        assertTrue(mapper.writeValueAsString(trait).contains("\"cooldownTurns\":4"));
        String serializedGroup = mapper.writeValueAsString(group);
        assertTrue(serializedGroup.contains("\"mode\":\"COOLDOWN\""));
        assertTrue(serializedGroup.contains("\"cooldownTurns\":5"));
        // Пустое в JSONB не пишется: старые записи остаются как были.
        assertFalse(mapper.writeValueAsString(new CreatureAction()).contains("cooldownTurns"));
    }

    /**
     * Высота области переживает JSONB заклинания и записи существа — модель у них одна.
     * Ноль («только по земле») — значение, и потеряться как «пусто» он не должен.
     */
    @Test
    void areaOfEffectKeepsHeight() throws Exception {
        SpellEffect wall = mapper.readValue("""
                {"areaOfEffect": {"type": "LINE", "value1": 60, "value2": 1, "height": 20}}""", SpellEffect.class);
        CreatureActionEffect ground = mapper.readValue("""
                {"areaOfEffect": {"type": "CUBE", "value1": 20, "height": 0}}""", CreatureActionEffect.class);

        assertEquals(1, wall.getAreaOfEffect().getValue2());
        assertEquals(20, wall.getAreaOfEffect().getHeight());
        assertEquals(0, ground.getAreaOfEffect().getHeight());
        assertTrue(mapper.writeValueAsString(wall).contains("\"height\":20"));
        assertTrue(mapper.writeValueAsString(ground).contains("\"height\":0"));
    }

    /** Запись, сохранённая до появления высоты, читается и пишется обратно без изменений. */
    @Test
    void areaOfEffectWithoutHeightStaysAsStored() throws Exception {
        String stored = """
                {"areaOfEffect": {"type": "CYLINDER", "value1": 5, "value2": 40}}""";

        SpellEffect effect = mapper.readValue(stored, SpellEffect.class);

        assertNull(effect.getAreaOfEffect().getHeight());
        assertEquals(mapper.readTree(stored), mapper.valueToTree(effect));
    }

    /**
     * Незаполненная механика: форма шлёт её у каждой записи, и она НЕ должна выглядеть
     * заведённой — иначе выгрузка бросила бы разбор описания у записи, где ничего не завели.
     */
    @Test
    void creatureActionWithoutMechanicsKeepsAreaShapeless() throws Exception {
        String json = """
                {
                  "name": { "rus": "Умение", "eng": "" },
                  "description": "Просто текст",
                  "effect": {
                    "damageParts": [],
                    "savingThrows": [],
                    "areaOfEffect": {},
                    "damageTypes": [],
                    "activeEffects": []
                  }
                }
                """;

        ActionRequest request = mapper.readValue(json, ActionRequest.class);
        CreatureActionEffect effect = request.getEffect();

        assertNull(effect.getAttackBonus());
        assertTrue(effect.getDamageParts().isEmpty());
        assertNull(effect.getAreaOfEffect().getType());
    }

    /**
     * Варианты «на выбор» у срабатывания («Техника Открытой ладони»): у каждого варианта своя
     * подпись, спасбросок и действия, у отметки {@code applyTag} — флаги, а у самого
     * срабатывания пустой {@code actions: []}. Срабатывания лежат сырым JSON, поэтому всё
     * переживает круг без единого отличия: пустой массив не выпадает и не становится
     * {@code null}, а {@code dc: 0} («Сл источника») остаётся нулём.
     */
    @Test
    void activeEffectKeepsTriggerVariants() throws Exception {
        String json = """
                {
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
                }
                """;

        ActiveEffect effect = mapper.readValue(json, ActiveEffect.class);
        JsonNode trigger = effect.getTriggers().getFirst();

        assertTrue(trigger.get("actions").isArray());
        assertEquals(0, trigger.get("actions").size());
        assertEquals(3, trigger.get("variants").size());

        String serialized = mapper.writeValueAsString(effect);
        JsonNode written = mapper.readTree(serialized).get("triggers").get(0);
        String authoredTriggers = mapper.writeValueAsString(mapper.readTree(json).get("triggers"));

        // Байт-в-байт с присланным: порядок ключей, типы значений, пустой массив.
        assertTrue(serialized.contains("\"triggers\":" + authoredTriggers));
        assertTrue(written.get("actions").isArray());
        assertEquals(0, written.get("actions").size());
        JsonNode pushSave = written.get("variants").get(1).get("save");
        assertTrue(pushSave.get("dc").isInt());
        assertEquals(0, pushSave.get("dc").asInt());
        assertEquals("actions.noOpportunityAttack",
                written.get("variants").get(0).get("actions").get(0).get("flags").get(0).asText());
    }

    /**
     * «Без ячейки за счёт ресурса» ({@code freeCastCounter}) у выданного заклинания: ссылка
     * — типизированный класс, и без объявленного поля Jackson молча выбросил бы ключ при
     * сохранении из мастерской. Проверено на всех формах, где ссылка лежит: механика черты
     * и предыстории, механика класса и его умения, заклинания умения вида.
     */
    @Test
    void grantedSpellRefKeepsFreeCastCounter() throws Exception {
        String mechanicsJson = """
                {
                  "spells": {
                    "spells": [
                      { "url": "divine-smite-phb", "name": "Божественная кара", "alwaysPrepared": true,
                        "freeCastCounter": "paladins-smite" },
                      { "url": "bless-phb", "name": "Благословение" }
                    ],
                    "alwaysPrepared": true
                  }
                }
                """;

        FeatMechanics featMechanics = mapper.readValue(mechanicsJson, FeatMechanics.class);
        ClassMechanics classMechanics = mapper.readValue(mechanicsJson, ClassMechanics.class);

        assertEquals("paladins-smite",
                featMechanics.getSpells().getSpells().getFirst().getFreeCastCounter());
        assertNull(featMechanics.getSpells().getSpells().get(1).getFreeCastCounter());
        assertEquals(mapper.readTree(mechanicsJson),
                mapper.readTree(mapper.writeValueAsString(featMechanics)));
        assertEquals(mapper.readTree(mechanicsJson),
                mapper.readTree(mapper.writeValueAsString(classMechanics)));

        String speciesFeatureJson = """
                {
                  "grantedSpells": [
                    { "url": "misty-step-phb", "name": "Туманный шаг", "requiredLevel": 3,
                      "freeCastCounter": "fey-step" }
                  ]
                }
                """;

        SpeciesFeature feature = mapper.readValue(speciesFeatureJson, SpeciesFeature.class);

        assertEquals("fey-step", feature.getGrantedSpells().getFirst().getFreeCastCounter());
        assertTrue(mapper.writeValueAsString(feature).contains("\"freeCastCounter\":\"fey-step\""));
    }

    /**
     * Время накладывания кар паладина — своя единица: по ней VTTG предлагает наложить
     * заклинание после попадания. Имя единицы переживает круг через JSONB как есть.
     */
    @Test
    void spellCastingTimeKeepsBonusAfterHit() throws Exception {
        String json = """
                [{ "value": 1, "unit": "BONUS_AFTER_HIT" }]
                """;

        SpellCastingTime[] times = mapper.readValue(json, SpellCastingTime[].class);

        assertEquals(CastingUnit.BONUS_AFTER_HIT, times[0].getUnit());
        assertTrue(mapper.writeValueAsString(times).contains("\"unit\":\"BONUS_AFTER_HIT\""));
    }
}
