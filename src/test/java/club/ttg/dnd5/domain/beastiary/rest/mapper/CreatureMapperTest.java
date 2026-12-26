package club.ttg.dnd5.domain.beastiary.rest.mapper;

import club.ttg.dnd5.domain.beastiary.model.Creature;
import club.ttg.dnd5.domain.beastiary.model.CreatureCategory;
import club.ttg.dnd5.domain.beastiary.model.CreatureMythic;
import club.ttg.dnd5.domain.beastiary.model.CreatureSection;
import club.ttg.dnd5.domain.beastiary.model.ExtraExperienceType;
import club.ttg.dnd5.domain.beastiary.model.action.CreatureAction;
import club.ttg.dnd5.domain.beastiary.model.spellcasting.CreatureSpellComponents;
import club.ttg.dnd5.domain.beastiary.model.spellcasting.CreatureSpellGroup;
import club.ttg.dnd5.domain.beastiary.model.spellcasting.CreatureSpellRef;
import club.ttg.dnd5.domain.beastiary.model.spellcasting.CreatureSpellRestKind;
import club.ttg.dnd5.domain.beastiary.model.spellcasting.CreatureSpellUsageMode;
import club.ttg.dnd5.domain.beastiary.model.spellcasting.CreatureSpellcastingBlock;
import club.ttg.dnd5.domain.beastiary.rest.dto.CreatureRequest;
import club.ttg.dnd5.domain.common.dictionary.Ability;
import club.ttg.dnd5.domain.common.dictionary.Alignment;
import club.ttg.dnd5.domain.common.dictionary.CreatureType;
import club.ttg.dnd5.domain.common.dictionary.RechargeType;
import club.ttg.dnd5.domain.common.version.EntityBaseUrlMapping;
import club.ttg.dnd5.dto.base.mapping.BaseMapping;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@ExtendWith(MockitoExtension.class)
class CreatureMapperTest {

    @Mock
    private BaseMapping baseMapping;

    @Mock
    private EntityBaseUrlMapping entityBaseUrlMapping;

    @Spy
    private ActionMapper actionMapper = new ActionMapperImpl();

    @InjectMocks
    private CreatureMapperImpl mapper;

    /**
     * Форма редактирования не должна смешивать тексты защиты: каждый берётся
     * из своего поля. Раньше текст иммунитетов подтягивался из уязвимостей,
     * и модератор сохранял в базу дубль.
     */
    @Test
    void formKeepsDefenceTextsSeparate() {
        Creature creature = new Creature();
        creature.setVulnerabilitiesText("колющий от существ под действием заклинания Благословение");
        creature.setResistanceText("от немагического оружия");
        creature.setImmunityText("от урона ядом при свете дня");

        var defenses = mapper.toRequest(creature).getDefenses();

        assertEquals("колющий от существ под действием заклинания Благословение",
                defenses.getVulnerabilities().getText());
        assertEquals("от немагического оружия", defenses.getResistances().getText());
        assertEquals("от урона ядом при свете дня", defenses.getImmunities().getText());
    }

    /**
     * Пустой текст иммунитетов остаётся пустым, даже когда у уязвимостей он есть.
     */
    @Test
    void formLeavesImmunityTextEmptyWhenOnlyVulnerabilityTextIsFilled() {
        Creature creature = new Creature();
        creature.setVulnerabilitiesText("колющий от существ под действием заклинания Благословение");

        var defenses = mapper.toRequest(creature).getDefenses();

        assertNull(defenses.getImmunities().getText());
    }

    /**
     * Круг «форма открыла запись и сохранила»: {@code /raw} отдаёт {@link CreatureRequest},
     * а сохранение переписывает JSONB целиком — блок, которого нет в запросе, после захода
     * в форму стал бы {@code null}.
     *
     * <p>Ключ блока держится отдельно: его генерирует форма, и по нему виртуальный стол
     * держится за блок при переименовании. Бэкенд его не выдумывает и не переписывает.</p>
     */
    @Test
    void formKeepsSpellcastingBlocksThroughSaveCycle() {
        CreatureSpellRef ray = new CreatureSpellRef();
        ray.setUrl("ray-of-sickness-phb");
        ray.setName("Луч болезни");
        ray.setCastLevel(3);
        ray.setNote("только на себя");

        CreatureSpellGroup pool = new CreatureSpellGroup();
        pool.setMode(CreatureSpellUsageMode.PER_REST_POOL);
        pool.setCount(2);
        pool.setRest(CreatureSpellRestKind.SHORT);
        pool.setRecharge(RechargeType.D5);
        pool.setLabel("1/день");
        pool.setSpells(List.of(ray));

        CreatureSpellComponents ignored = new CreatureSpellComponents();
        ignored.setMaterial(true);

        CreatureSpellcastingBlock block = new CreatureSpellcastingBlock();
        block.setId("spellcasting-4d0a4a2e-6c8f-4a1e-9a2b-1f7c2d3e4f50");
        block.setName("Использование заклинаний");
        block.setNote("находясь в пределах 30 футов от двух союзных карг");
        block.setAbility(Ability.WISDOM);
        block.setSaveDc(12);
        block.setAttackBonus(4);
        block.setIgnoredComponents(ignored);
        block.setGroups(List.of(pool, new CreatureSpellGroup()));

        Creature creature = new Creature();
        creature.setSpellcasting(List.of(block));

        Creature saved = new Creature();
        mapper.updateEntity(mapper.toRequest(creature), null, saved);

        assertEquals(creature.getSpellcasting(), saved.getSpellcasting());
        assertEquals("spellcasting-4d0a4a2e-6c8f-4a1e-9a2b-1f7c2d3e4f50",
                saved.getSpellcasting().getFirst().getId());
    }

    /** Описание легендарных действий раньше терялось: ни форма, ни сохранение его не читали. */
    @Test
    void formKeepsLegendaryDescriptionThroughSaveCycle() {
        Creature creature = new Creature();
        creature.setLegendaryDescription("[\"Своё описание\"]");

        CreatureRequest request = mapper.toRequest(creature);

        Creature saved = new Creature();
        mapper.updateEntity(request, null, saved);

        assertEquals("[\"Своё описание\"]", saved.getLegendaryDescription());
        assertEquals("[\"Своё описание\"]", mapper.toEntity(request, null).getLegendaryDescription());
    }

    /** Мифические действия переживают круг через форму вместе с вводным текстом. */
    @Test
    void formKeepsMythicActionsThroughSaveCycle() {
        CreatureAction voidBody = new CreatureAction();
        voidBody.setName("Тело пустоты");
        voidBody.setEnglish("Void Body");
        voidBody.setDescription("[\"Описание действия\"]");

        CreatureMythic mythic = new CreatureMythic();
        mythic.setDescription("[\"Условие доступности\"]");
        mythic.setActions(List.of(voidBody));

        Creature creature = new Creature();
        creature.setMythic(mythic);

        Creature saved = new Creature();
        mapper.updateEntity(mapper.toRequest(creature), null, saved);

        assertEquals("[\"Условие доступности\"]", saved.getMythic().getDescription());
        assertEquals(List.of(voidBody), List.copyOf(saved.getMythic().getActions()));
    }

    /** Опыт за мифическое столкновение переживает круг через форму и виден в строке ПО. */
    @Test
    void showsMythicEncounterExperienceInChallengeRating() {
        Creature creature = new Creature();
        creature.setExperience(10000L);
        creature.setExperienceInLair(30000L);
        creature.setExperienceExtraType(ExtraExperienceType.MYTHIC);

        Creature saved = new Creature();
        mapper.updateEntity(mapper.toRequest(creature), null, saved);

        assertEquals("13 (Опыт 10000 или 30000 как мифическое столкновение; БМ +5)",
                mapper.toChallengeRating(saved));

        assertNull(mapper.toLairExperience(saved));
        assertEquals(30000L, mapper.toMythicExperience(saved));

        // Записи, заведённые до появления выбора, — опыт в логове.
        saved.setExperienceExtraType(null);
        assertEquals("13 (Опыт 10000 или 30000 в логове; БМ +5)", mapper.toChallengeRating(saved));
        assertEquals(30000L, mapper.toLairExperience(saved));
        assertNull(mapper.toMythicExperience(saved));
    }

    /** Существо без мифических действий не заводит пустой блок само. */
    @Test
    void formLeavesMythicEmptyWhenItWasNotFilled() {
        assertNull(mapper.toRequest(new Creature()).getMythic());
    }

    /** Существо без блоков не заводит их само: пустой список — это не «блок есть». */
    @Test
    void formLeavesSpellcastingEmptyWhenItWasNotFilled() {
        Creature creature = new Creature();

        assertNull(mapper.toRequest(creature).getSpellcasting());
    }

    /**
     * Спутники переживают круг «форма открыла запись и сохранила»: {@code /raw} отдаёт их
     * тем же полем, а сохранение пишет обратно в JSONB.
     */
    @Test
    void formKeepsCompanionsThroughSaveCycle() {
        Creature creature = new Creature();
        creature.setCompanions(List.of("warhorse-mm"));

        CreatureRequest request = mapper.toRequest(creature);

        assertEquals(List.of("warhorse-mm"), request.getCompanions());

        Creature saved = mapper.toEntity(request, null);

        assertEquals(List.of("warhorse-mm"), saved.getCompanions());
    }

    /**
     * Поиск отдаёт генератору столкновений всё, по чему он собирает группу: коды типов,
     * подтип, семейство, мировоззрение и спутников.
     */
    @Test
    void searchExposesEncounterCompatibilityFields() {
        CreatureCategory types = new CreatureCategory();
        types.setValues(List.of(CreatureType.FEY));
        types.setText("гоблиноид");

        CreatureSection section = new CreatureSection();
        section.setSectionName("Гоблины");

        Creature creature = new Creature();
        creature.setTypes(types);
        creature.setSection(section);
        creature.setAlignment(Alignment.CHAOTIC_NEUTRAL);
        creature.setCompanions(List.of("wolf-mm"));
        creature.setExperience(50L);
        creature.setExperienceInLair(150L);
        creature.setExperienceExtraType(ExtraExperienceType.MYTHIC);

        var response = mapper.toShort(creature);

        assertNull(response.getExperienceInLair());
        assertEquals(150L, response.getExperienceMythic());

        assertEquals(List.of("FEY"), response.getTypeCodes());
        assertEquals("гоблиноид", response.getSubtype());
        assertEquals("Гоблины", response.getFamily());
        assertEquals("CHAOTIC_NEUTRAL", response.getAlignment());
        assertEquals(List.of("wolf-mm"), response.getCompanions());
    }
}
