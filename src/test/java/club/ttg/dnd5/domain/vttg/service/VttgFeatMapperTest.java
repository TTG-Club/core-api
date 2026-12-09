package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.feat.repository.FeatRepository;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.feat.model.Feat;
import club.ttg.dnd5.domain.feat.model.FeatCategory;
import club.ttg.dnd5.domain.feat.model.mechanics.FeatMechanics;
import club.ttg.dnd5.domain.common.model.mechanics.GrantedSpellRef;
import club.ttg.dnd5.domain.common.model.mechanics.ResourceCounter;
import club.ttg.dnd5.domain.common.model.mechanics.ResourceRecovery;
import club.ttg.dnd5.domain.common.model.mechanics.SpellGrant;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.spell.repository.SpellRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class VttgFeatMapperTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final VttgMarkupConverter markupConverter = new VttgMarkupConverter(objectMapper);

    private final VttgFeatMapper mapper = new VttgFeatMapper(markupConverter,
            new VttgFeatMechanicsMapper(markupConverter, mock(SpellRepository.class),
                    mock(FeatRepository.class)));

    /** «Оборона» — постоянные поля типа, ключ/имя источника, повторяемость false. */
    @Test
    void mapsDefenseToVttgFormat() {
        Feat feat = baseFeat("defense", "Оборона", "Defense");
        feat.setCategory(FeatCategory.FIGHTING_STYLE);
        feat.setRepeatability(false);
        feat.setDescription("Когда вы носите доспех, вы получаете бонус +1 к КД.");

        JsonNode json = json(feat);
        assertEquals("srd_feat_defense", json.get("id").asText());
        assertEquals("Оборона", json.get("name").asText());
        assertEquals("Defense", json.get("nameEn").asText());
        assertEquals("feat", json.get("type").asText());
        assertEquals("feats", json.get("section").asText());
        assertEquals("feat", json.get("featureType").asText());
        assertEquals("Боевой стиль", json.get("category").asText());
        assertEquals("Черты", json.get("typeLabel").asText());
        assertFalse(json.has("source"));
        assertEquals("phb", json.get("sourceKey").asText());
        assertTrue(json.get("isSRD").asBoolean());
        assertFalse(json.get("repeatable").asBoolean());
        assertTrue(json.get("description").asText().contains("+1 к КД"));
    }

    /** Повторяемая черта — {@code repeatable = true} из {@code repeatability}. */
    @Test
    void mapsRepeatableFeat() {
        Feat feat = baseFeat("ability-score-improvement", "Улучшение характеристик", "Ability Score Improvement");
        feat.setRepeatability(true);

        JsonNode json = json(feat);
        assertEquals("srd_feat_ability_score_improvement", json.get("id").asText());
        assertTrue(json.get("repeatable").asBoolean());
    }

    /** Составное английское имя — id в snake_case: «Two-Weapon Fighting» → srd_feat_two_weapon_fighting. */
    @Test
    void buildsSnakeCaseIdFromCompoundName() {
        Feat feat = baseFeat("two-weapon-fighting", "Сражение двумя оружиями", "Two-Weapon Fighting");

        JsonNode json = json(feat);
        assertEquals("srd_feat_two_weapon_fighting", json.get("id").asText());
    }

    /** Повторяемость null трактуется как false. */
    @Test
    void treatsNullRepeatabilityAsFalse() {
        Feat feat = baseFeat("alert", "Бдительный", "Alert");
        feat.setRepeatability(null);

        JsonNode json = json(feat);
        assertFalse(json.get("repeatable").asBoolean());
        assertEquals("Прочие черты", json.get("category").asText());
    }

    /** Разделители категорий совпадают с эталоном feats.json (id/name) и идут в его порядке. */
    @Test
    void buildsSeparatorsMatchingReference() {
        assertEquals(
                java.util.List.of(
                        FeatCategory.FIGHTING_STYLE, FeatCategory.GENERAL,
                        FeatCategory.ORIGIN, FeatCategory.EPIC_BOON),
                mapper.separatorOrder().subList(0, 4));

        assertEquals("separator", mapper.separator(FeatCategory.FIGHTING_STYLE).get("type"));
        // Разделитель несёт section своего листа, иначе уезжает в фейковую папку "Separator".
        assertEquals("feats", mapper.separator(FeatCategory.FIGHTING_STYLE).get("section"));
        assertEquals("fighting_style", mapper.separator(FeatCategory.FIGHTING_STYLE).get("id"));
        assertEquals("Боевой стиль", mapper.separator(FeatCategory.FIGHTING_STYLE).get("name"));
        assertEquals("origin_feat", mapper.separator(FeatCategory.ORIGIN).get("id"));
        assertEquals("Черта происхождения", mapper.separator(FeatCategory.ORIGIN).get("name"));
        assertEquals("epic_feat", mapper.separator(FeatCategory.EPIC_BOON).get("id"));
    }

    /**
     * Идентичность страницы-источника: по ней VTTG находит черту в компендиуме по ссылке из
     * описания. Именно поэтому её нельзя выводить из {@code id} — тот собран по схеме эталона.
     */
    @Test
    void exportsSourcePageIdentity() {
        JsonNode json = json(baseFeat("two-weapon-fighting-phb", "Сражение двумя оружиями", "Two-Weapon Fighting"));

        assertEquals("feats", json.get("srcSection").asText());
        assertEquals("two-weapon-fighting-phb", json.get("srcUrl").asText());
        assertEquals("srd_feat_two_weapon_fighting", json.get("id").asText());
    }

    /** У разделителя страницы на сайте нет — идентичности источника он не несёт. */
    @Test
    void separatorHasNoSourcePageIdentity() {
        Map<String, Object> separator = mapper.separator(FeatCategory.FIGHTING_STYLE);

        assertFalse(separator.containsKey("srcSection"));
        assertFalse(separator.containsKey("srcUrl"));
    }

    /** Все категории enum покрыты порядком разделителей — ни одна черта не «потеряется». */
    @Test
    void separatorOrderCoversAllCategories() {
        assertTrue(mapper.separatorOrder().containsAll(
                java.util.Arrays.asList(FeatCategory.values())));
    }

    /**
     * Активные эффекты уезжают в компендиум как есть — соседом {@code featData}, тем же
     * полем записи, что у магического предмета: мастерская заполняет их сразу в
     * вокабуляре VTTG, переводить нечего.
     */
    @Test
    void exportsActiveEffectsAsIs() {
        Feat feat = baseFeat("tough", "Крепкий", "Tough");
        ActiveEffect effect = new ActiveEffect();
        effect.setId("feat-tough-hp");
        effect.setName("Крепкий");
        ActiveEffect.Change change = new ActiveEffect.Change();
        change.setKey("hitPoints.max");
        change.setMode("add");
        change.setValue("@level*2");
        effect.setChanges(java.util.List.of(change));
        feat.setActiveEffects(java.util.List.of(effect));

        JsonNode json = json(feat);
        JsonNode effects = json.get("activeEffects");

        assertEquals(1, effects.size());
        assertEquals("feat-tough-hp", effects.get(0).get("id").asText());
        assertEquals("hitPoints.max", effects.get(0).get("changes").get(0).get("key").asText());
    }

    /**
     * «Драчун в таверне»: кость безоружного удара «не меньше к4» ({@code upgrade}) —
     * дополнительный эффект рядом с уже лежащим; выгружаются оба, новый без изменений.
     */
    @Test
    void exportsTavernBrawlerUnarmedDiceAlongsideExistingEffect() throws Exception {
        String existing = """
                {"id": "effect-tavern-brawler-phb-push", "name": "Драчун в таверне: оттолкнуть",
                 "changes": [], "flags": []}""";
        String unarmedDice = """
                {
                  "id": "effect-tavern-brawler-phb-dice",
                  "name": "Драчун в таверне: кость к4",
                  "description": "Кость безоружного удара не меньше к4.",
                  "disabled": false,
                  "origin": "feature",
                  "transfer": false,
                  "duration": { "type": "permanent" },
                  "effectTarget": "self",
                  "changes": [
                    { "key": "weapon.damageDice", "mode": "upgrade",
                      "value": "1к4",
                      "condition": "weapon.baseType === \\"unarmed-strike\\"",
                      "priority": 20 }
                  ],
                  "flags": []
                }""";
        Feat feat = baseFeat("tavern-brawler-phb", "Драчун в таверне", "Tavern Brawler");
        feat.setActiveEffects(java.util.List.of(
                objectMapper.readValue(existing, ActiveEffect.class),
                objectMapper.readValue(unarmedDice, ActiveEffect.class)));

        JsonNode effects = json(feat).get("activeEffects");

        assertEquals(2, effects.size());
        assertEquals("effect-tavern-brawler-phb-push", effects.get(0).get("id").asText());
        assertEquals(objectMapper.readTree(unarmedDice), effects.get(1));
    }

    /**
     * Безоружный удар, этапы 5–6: черты «Драчун в таверне» (переброс единиц и толчок
     * срабатыванием {@code move push}), «Борец» (условие эффекта
     * {@code target.grappledBySelf} с флагом и «Удар и захват» со спросом и
     * спасброском {@code altAbilities}) и стиль «Сражение голыми руками» (кости
     * {@code upgrade} и урон в начале хода по выбранному схваченному) уезжают в
     * компендиум без единого отличия.
     */
    @Test
    void exportsUnarmedStage56FeatEffectsAsIs() throws Exception {
        String tavernBrawler = """
                [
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
                    "id": "tavern-brawler-push",
                    "name": "Драчун в таверне: оттолкнуть",
                    "origin": "feature",
                    "triggers": [
                      {
                        "id": "trigger_tavern_push",
                        "event": "attackRoll",
                        "role": "attacker",
                        "recipient": "other",
                        "condition": "attack.landed === true && attack.kind === \\"unarmed\\"",
                        "limit": { "max": 1, "per": "turn" },
                        "ask": true,
                        "actions": [{ "type": "move", "kind": "push", "distance": 5 }]
                      }
                    ]
                  }
                ]""";
        String grappler = """
                [
                  {
                    "id": "grappler-advantage",
                    "name": "Борец: преимущество",
                    "origin": "feature",
                    "rollCondition": "target.grappledBySelf",
                    "flags": ["attack.advantage"]
                  },
                  {
                    "id": "grappler-punch-and-grab",
                    "name": "Борец: удар и захват",
                    "origin": "feature",
                    "triggers": [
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
                      }
                    ]
                  }
                ]""";
        String unarmedFighting = """
                [
                  {
                    "id": "unarmed-fighting-phb",
                    "name": "Сражение голыми руками",
                    "origin": "feature",
                    "changes": [
                      { "key": "weapon.damageDice", "mode": "upgrade", "value": "1к6",
                        "condition": "weapon.baseType === \\"unarmed-strike\\"" },
                      { "key": "weapon.damageDice", "mode": "upgrade", "value": "1к8",
                        "condition": "weapon.baseType === \\"unarmed-strike\\" && self.weapon === \\"none\\" && self.armor === \\"noShield\\"" }
                    ],
                    "triggers": [
                      {
                        "id": "trigger_unarmed_fighting_grapple",
                        "event": "turnStart",
                        "recipient": "choice",
                        "choice": { "radius": 5, "condition": "target.grappledBySelf", "optional": true },
                        "actions": [{ "type": "damage", "parts": [{ "formula": "1к4", "type": "bludgeoning" }] }]
                      }
                    ]
                  }
                ]""";

        assertExportedAsIs(baseFeat("tavern-brawler-phb", "Драчун в таверне", "Tavern Brawler"), tavernBrawler);
        assertExportedAsIs(baseFeat("grappler-phb", "Борец", "Grappler"), grappler);
        assertExportedAsIs(baseFeat("unarmed-fighting-phb", "Сражение голыми руками", "Unarmed Fighting"),
                unarmedFighting);
    }

    private void assertExportedAsIs(Feat feat, String authoredEffects) throws Exception {
        feat.setActiveEffects(java.util.List.of(objectMapper.readValue(authoredEffects, ActiveEffect[].class)));

        assertEquals(objectMapper.readTree(authoredEffects), json(feat).get("activeEffects"));
    }

    /** Без эффектов поля в записи нет вовсе: пустой список равнозначен его отсутствию. */
    @Test
    void omitsActiveEffectsWhenEmpty() {
        Feat feat = baseFeat("alert", "Бдительный", "Alert");
        feat.setActiveEffects(java.util.List.of());

        assertFalse(json(feat).has("activeEffects"));
    }

    /**
     * Заклинание черты «без ячейки за счёт ресурса»: {@code freeCastCounter} уезжает в
     * {@code featData.grantedSpells} тем же ключом, что у счётчика черты в
     * {@code featData.counters}.
     */
    @Test
    void exportsGrantedSpellFreeCastCounterWithSameCounterKey() {
        Feat feat = baseFeat("fey-touched", "Тронутый феями", "Fey Touched");
        GrantedSpellRef mistyStep = new GrantedSpellRef("misty-step-phb", "Туманный шаг", null);
        mistyStep.setFreeCastCounter("fey-touched-misty-step");
        SpellGrant grant = new SpellGrant();
        grant.setSpells(java.util.List.of(mistyStep));
        ResourceCounter counter = new ResourceCounter();
        counter.setKey("fey-touched-misty-step");
        counter.setName("Туманный шаг без ячейки");
        counter.setMax("1");
        counter.setRecovery(ResourceRecovery.LONG_REST);
        FeatMechanics mechanics = new FeatMechanics();
        mechanics.setSpells(grant);
        mechanics.setCounters(java.util.List.of(counter));
        feat.setMechanics(mechanics);

        JsonNode featData = json(feat).get("featData");
        JsonNode granted = featData.get("grantedSpells").get(0);

        assertEquals("misty-step-phb", granted.get("spellId").asText());
        assertEquals("fey-touched-misty-step", granted.get("freeCastCounter").asText());
        assertEquals(granted.get("freeCastCounter").asText(), featData.get("counters").get(0).get("key").asText());
    }

    private JsonNode json(Feat feat) {
        return objectMapper.valueToTree(mapper.toVttg(feat));
    }

    private Feat baseFeat(String url, String name, String english) {
        Feat feat = new Feat();
        feat.setUrl(url);
        feat.setName(name);
        feat.setEnglish(english);
        feat.setDescription("");
        Source source = new Source();
        source.setAcronym("PHB24");
        source.setName("PHB 2024");
        feat.setSource(source);
        feat.setSrdVersion("5.1");
        return feat;
    }
}
