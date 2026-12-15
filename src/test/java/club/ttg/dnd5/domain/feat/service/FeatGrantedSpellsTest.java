package club.ttg.dnd5.domain.feat.service;

import club.ttg.dnd5.domain.background.repository.BackgroundRepository;
import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.common.model.EntityRef;
import club.ttg.dnd5.domain.common.model.mechanics.ClassSpellListGrant;
import club.ttg.dnd5.domain.common.service.GrantedSpellResolver;
import club.ttg.dnd5.domain.common.version.EntityVersionService;
import club.ttg.dnd5.domain.spell.repository.SpellClassAffiliationRow;
import club.ttg.dnd5.domain.spell.rest.dto.SpellAffiliationDto;
import club.ttg.dnd5.domain.spell.service.SpellShortAssembler;
import club.ttg.dnd5.domain.feat.model.Feat;
import club.ttg.dnd5.domain.feat.model.mechanics.FeatMechanics;
import club.ttg.dnd5.domain.common.model.mechanics.GrantedSpellRef;
import club.ttg.dnd5.domain.common.model.mechanics.SpellGrant;
import club.ttg.dnd5.domain.common.model.mechanics.SpellListExpansion;
import club.ttg.dnd5.domain.common.model.mechanics.SpellListGroup;
import club.ttg.dnd5.domain.feat.repository.FeatRepository;
import club.ttg.dnd5.domain.feat.rest.dto.FeatDetailResponse;
import club.ttg.dnd5.domain.feat.rest.mapper.FeatMapper;
import club.ttg.dnd5.domain.revision.service.EntityRevisionService;
import club.ttg.dnd5.domain.source.service.SourceService;
import club.ttg.dnd5.domain.spell.model.Spell;
import club.ttg.dnd5.domain.spell.repository.SpellRepository;
import club.ttg.dnd5.domain.spell.rest.dto.SpellShortResponse;
import club.ttg.dnd5.domain.spell.rest.mapper.SpellMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Дополнение выдаваемых чертой заклинаний данными справочника: в механике они лежат
 * ссылками, а листу персонажа нужен круг, иначе заклинание некуда положить.
 */
@ExtendWith(MockitoExtension.class)
class FeatGrantedSpellsTest {

    @Mock
    private FeatRepository featRepository;

    @Mock
    private BackgroundRepository backgroundRepository;

    @Mock
    private FeatQueryDslSearchService featQueryDslSearchService;

    @Mock
    private SourceService sourceService;

    @Mock
    private FeatMapper featMapper;

    @Mock
    private SpellRepository spellRepository;

    @Mock
    private SpellMapper spellMapper;

    @Mock
    private EntityRevisionService revisionService;

    private FeatServiceImpl service;

    /**
     * Резолвер собирается настоящий, поверх замоканного справочника: проверяется путь
     * «ссылка механики → запись каталога» целиком, как он работает в приложении.
     */
    @BeforeEach
    void setUp() {
        service = new FeatServiceImpl(featRepository, backgroundRepository, featQueryDslSearchService,
                sourceService, featMapper, new GrantedSpellResolver(spellRepository, spellMapper,
                        new SpellShortAssembler(spellRepository, spellMapper)),
                revisionService,
                mock(EntityVersionService.class));
    }

    @Test
    void grantedSpellsAreResolvedFromCatalog() {
        stubFeat(grantOf("light-phb", "mending-phb"));

        Spell light = spellWithUrl("light-phb");
        Spell mending = spellWithUrl("mending-phb");

        when(spellRepository.findAllShortByUrlIn(any())).thenReturn(List.of(light, mending));
        when(spellMapper.toShort(light)).thenReturn(spellShort("light-phb"));
        when(spellMapper.toShort(mending)).thenReturn(spellShort("mending-phb"));

        var granted = service.getFeat("dragonmarked-phb").getGrantedSpells();

        // Порядок — как в механике: игрок видит заклинания так, как их перечислил редактор.
        assertIterableEquals(
                List.of("light-phb", "mending-phb"),
                granted.stream().map(entry -> entry.getSpell().getUrl()).toList());
    }

    /**
     * Механика — свободный JSONB, набранный руками: опечатка в url не должна ронять
     * страницу черты, поэтому ненайденное заклинание просто пропускается.
     */
    @Test
    void unknownSpellIsSkippedInsteadOfFailing() {
        stubFeat(grantOf("light-phb", "opechatka"));

        Spell light = spellWithUrl("light-phb");

        when(spellRepository.findAllShortByUrlIn(any())).thenReturn(List.of(light));
        when(spellMapper.toShort(light)).thenReturn(spellShort("light-phb"));

        var granted = service.getFeat("dragonmarked-phb").getGrantedSpells();

        assertIterableEquals(
                List.of("light-phb"),
                granted.stream().map(entry -> entry.getSpell().getUrl()).toList());
    }

    /** Черта заклинаний не выдаёт — поля в ответе нет вовсе. */
    @Test
    void featWithoutSpellsHasNoGrantedSpells() {
        stubFeat(new FeatMechanics());

        assertNull(service.getFeat("tough-phb").getGrantedSpells());
    }

    /** Механики может не быть вовсе — обращаться к её блокам нельзя. */
    @Test
    void featWithoutMechanicsHasNoGrantedSpells() {
        stubFeat(null);

        assertNull(service.getFeat("tough-phb").getGrantedSpells());
    }

    /**
     * Списки расширения едут со своим уровнем и количеством: странице и листу надо знать,
     * что вторая ступень открывается только на пятом уровне.
     */
    @Test
    void spellListGroupsKeepLevelAndCount() {
        stubFeat(spellListOf(
                spellListGroup(null, null, "identify-phb"),
                spellListGroup(5, "@prof", "fireball-phb")));

        Spell identify = spellWithUrl("identify-phb");
        Spell fireball = spellWithUrl("fireball-phb");
        when(spellRepository.findAllShortByUrlIn(any())).thenReturn(List.of(identify, fireball));
        when(spellMapper.toShort(identify)).thenReturn(spellShort("identify-phb"));
        when(spellMapper.toShort(fireball)).thenReturn(spellShort("fireball-phb"));

        var groups = List.copyOf(service.getFeat("mark-of-making-efa").getSpellListGroups());

        assertEquals(2, groups.size());
        assertNull(groups.get(0).getRequiredLevel());
        assertEquals(5, groups.get(1).getRequiredLevel());
        assertEquals("@prof", groups.get(1).getCount());
        assertIterableEquals(List.of("fireball-phb"),
                groups.get(1).getSpells().stream().map(SpellShortResponse::getUrl).toList());
    }

    /**
     * Плоское поле остаётся тем же по смыслу — все заклинания блока подряд, — но собирается
     * из списков: иначе у записи, где заклинания лежат только в них, таблица опустела бы.
     */
    @Test
    void flatSpellListSpellsAreCollectedFromGroups() {
        stubFeat(spellListOf(
                spellListGroup(null, null, "identify-phb"),
                spellListGroup(5, null, "fireball-phb", "identify-phb")));

        Spell identify = spellWithUrl("identify-phb");
        Spell fireball = spellWithUrl("fireball-phb");
        when(spellRepository.findAllShortByUrlIn(any())).thenReturn(List.of(identify, fireball));
        when(spellMapper.toShort(identify)).thenReturn(spellShort("identify-phb"));
        when(spellMapper.toShort(fireball)).thenReturn(spellShort("fireball-phb"));

        var flat = service.getFeat("mark-of-making-efa").getSpellListSpells();

        // Заклинание, стоящее в двух списках, в плоском поле только одно
        assertIterableEquals(List.of("identify-phb", "fireball-phb"),
                flat.stream().map(SpellShortResponse::getUrl).toList());
    }

    /** Запись прежней формы — плоский список без уровней — читается как один список. */
    @Test
    void flatSpellListIsReadAsSingleGroup() {
        SpellListExpansion expansion = new SpellListExpansion();
        expansion.setSpells(List.of(new EntityRef("identify-phb", null)));
        FeatMechanics mechanics = new FeatMechanics();
        mechanics.setSpellList(expansion);
        stubFeat(mechanics);

        Spell identify = spellWithUrl("identify-phb");
        when(spellRepository.findAllShortByUrlIn(any())).thenReturn(List.of(identify));
        when(spellMapper.toShort(identify)).thenReturn(spellShort("identify-phb"));

        var groups = List.copyOf(service.getFeat("mark-of-making-efa").getSpellListGroups());

        assertEquals(1, groups.size());
        assertNull(groups.get(0).getRequiredLevel());
        assertNull(groups.get(0).getCount());
        assertIterableEquals(List.of("identify-phb"),
                groups.get(0).getSpells().stream().map(SpellShortResponse::getUrl).toList());
    }

    /** Черта список не расширяет — обоих полей в ответе нет. */
    @Test
    void featWithoutSpellListHasNoGroups() {
        stubFeat(new FeatMechanics());

        var response = service.getFeat("tough-phb");

        assertNull(response.getSpellListGroups());
        assertNull(response.getSpellListSpells());
    }

    private static FeatMechanics spellListOf(SpellListGroup... groups) {
        SpellListExpansion expansion = new SpellListExpansion();
        expansion.setGroups(List.of(groups));

        FeatMechanics mechanics = new FeatMechanics();
        mechanics.setSpellList(expansion);
        return mechanics;
    }

    private static SpellListGroup spellListGroup(Integer requiredLevel, String count, String... urls) {
        SpellListGroup group = new SpellListGroup();
        group.setRequiredLevel(requiredLevel);
        group.setCount(count);
        group.setSpells(Arrays.stream(urls).map(url -> new EntityRef(url, null)).toList());
        return group;
    }

    private void stubFeat(FeatMechanics mechanics) {
        FeatDetailResponse response = new FeatDetailResponse();
        response.setMechanics(mechanics);

        when(featRepository.findById(anyString())).thenReturn(Optional.of(new Feat()));
        when(featMapper.toDetail(any())).thenReturn(response);
        when(backgroundRepository.findVisibleByFeatUrl(anyString())).thenReturn(List.of());
    }

    private static FeatMechanics grantOf(String... urls) {
        SpellGrant spells = new SpellGrant();
        spells.setSpells(Arrays.stream(urls).map(url -> new GrantedSpellRef(url, null, null)).toList());

        FeatMechanics mechanics = new FeatMechanics();
        mechanics.setSpells(spells);
        return mechanics;
    }

    private static Spell spellWithUrl(String url) {
        Spell spell = new Spell();
        spell.setUrl(url);
        return spell;
    }

    private static SpellShortResponse spellShort(String url) {
        SpellShortResponse response = new SpellShortResponse();
        response.setUrl(url);
        return response;
    }

    /**
     * Список класса выдаётся целиком и разворачивается при отдаче: заклинание, добавленное
     * в справочник после сохранения записи, попадает в выдачу без правки механики.
     */
    @Test
    void classSpellListIsExpandedFromCatalog() {
        stubFeat(classListOf(classList(null, null, null, false, "druid-phb")));

        Spell entangle = spellWithUrl("entangle-phb");
        Spell heal = spellWithUrl("heal-phb");
        stubClassSpells("druid-phb", entangle, heal);

        var granted = service.getFeat("circle-of-the-land-phb").getGrantedSpells();

        assertIterableEquals(List.of("entangle-phb", "heal-phb"),
                granted.stream().map(entry -> entry.getSpell().getUrl()).toList());
    }

    /** Круг группы режет список: «все заговоры друида» не должны давать первый круг. */
    @Test
    void classSpellListKeepsOnlyRequestedLevel() {
        stubFeat(classListOf(classList(null, 0, null, false, "druid-phb")));

        Spell druidcraft = spellWithLevel("druidcraft-phb", 0);
        Spell entangle = spellWithLevel("entangle-phb", 1);
        stubClassSpells("druid-phb", druidcraft, entangle);

        var granted = service.getFeat("circle-of-the-land-phb").getGrantedSpells();

        assertIterableEquals(List.of("druidcraft-phb"),
                granted.stream().map(entry -> entry.getSpell().getUrl()).toList());
    }

    /**
     * «По ячейкам» сервер отфильтровать не может — персонажа он не знает, — поэтому список
     * уезжает целиком с меткой, а круг режет лист.
     */
    @Test
    void classSpellListFromSlotsIsMarkedInsteadOfFiltered() {
        stubFeat(classListOf(classList(null, null, null, true, "druid-phb")));

        Spell druidcraft = spellWithLevel("druidcraft-phb", 0);
        Spell heal = spellWithLevel("heal-phb", 6);
        stubClassSpells("druid-phb", druidcraft, heal);

        var granted = List.copyOf(service.getFeat("circle-of-the-land-phb").getGrantedSpells());

        assertEquals(2, granted.size());
        assertEquals(Boolean.TRUE, granted.get(0).getLimitedBySlots());
        assertEquals(Boolean.TRUE, granted.get(1).getLimitedBySlots());
    }

    /**
     * Перечисленное заклинание, попавшее и в список класса, идёт один раз и с наименьшим
     * уровнем открытия: иначе выдача оказалась бы слабее написанного в записи.
     */
    @Test
    void listedSpellWinsOverLaterClassList() {
        SpellGrant grant = new SpellGrant();
        grant.setSpells(List.of(new GrantedSpellRef("entangle-phb", null, null)));
        grant.setClassLists(List.of(classList(10, null, null, false, "druid-phb")));
        FeatMechanics mechanics = new FeatMechanics();
        mechanics.setSpells(grant);
        stubFeat(mechanics);

        Spell entangle = spellWithUrl("entangle-phb");
        when(spellRepository.findAllShortByUrlIn(any())).thenReturn(List.of(entangle));
        when(spellMapper.toShort(entangle)).thenReturn(spellShort("entangle-phb"));
        stubClassSpells("druid-phb", entangle);

        var granted = List.copyOf(service.getFeat("circle-of-the-land-phb").getGrantedSpells());

        assertEquals(1, granted.size());
        assertNull(granted.get(0).getRequiredLevel());
    }

    /**
     * Отметка «по ячейкам» у перечисленного заклинания («Адепт школы») доходит до ответа
     * как {@code limitedBySlots}; у заклинания без отметки поля нет.
     */
    @Test
    void listedSpellLimitedBySlotsIsPassedToDetail() {
        GrantedSpellRef limited = new GrantedSpellRef("fireball-phb", null, null);
        limited.setLimitedBySlots(true);
        GrantedSpellRef plain = new GrantedSpellRef("light-phb", null, null);
        GrantedSpellRef off = new GrantedSpellRef("mending-phb", null, null);
        off.setLimitedBySlots(false);
        stubFeat(grantOf(limited, plain, off));

        Spell fireball = spellWithUrl("fireball-phb");
        Spell light = spellWithUrl("light-phb");
        Spell mending = spellWithUrl("mending-phb");
        when(spellRepository.findAllShortByUrlIn(any())).thenReturn(List.of(fireball, light, mending));
        when(spellMapper.toShort(fireball)).thenReturn(spellShort("fireball-phb"));
        when(spellMapper.toShort(light)).thenReturn(spellShort("light-phb"));
        when(spellMapper.toShort(mending)).thenReturn(spellShort("mending-phb"));

        var granted = List.copyOf(service.getFeat("evocation-adept-phb").getGrantedSpells());

        assertEquals(3, granted.size());
        assertEquals(Boolean.TRUE, granted.get(0).getLimitedBySlots());
        assertNull(granted.get(1).getLimitedBySlots());
        assertNull(granted.get(2).getLimitedBySlots());
    }

    /**
     * Одно заклинание, выданное на одном уровне и «по ячейкам», и без условий, остаётся
     * без условий — в каком бы порядке ни стояли записи.
     */
    @Test
    void unlimitedVariantWinsOverLimitedAtSameLevel() {
        for (boolean limitedFirst : new boolean[]{true, false}) {
            GrantedSpellRef limited = new GrantedSpellRef("fireball-phb", null, 3);
            limited.setLimitedBySlots(true);
            GrantedSpellRef plain = new GrantedSpellRef("fireball-phb", null, 3);
            stubFeat(limitedFirst ? grantOf(limited, plain) : grantOf(plain, limited));

            Spell fireball = spellWithUrl("fireball-phb");
            when(spellRepository.findAllShortByUrlIn(any())).thenReturn(List.of(fireball));
            when(spellMapper.toShort(fireball)).thenReturn(spellShort("fireball-phb"));

            var granted = List.copyOf(service.getFeat("evocation-adept-phb").getGrantedSpells());

            assertEquals(1, granted.size());
            assertNull(granted.get(0).getLimitedBySlots());
            assertEquals(3, granted.get(0).getRequiredLevel());
        }
    }

    /** Более ранний уровень по-прежнему важнее отметки: «по ячейкам» с 1-го лучше, чем без неё с 5-го. */
    @Test
    void earlierLimitedVariantWinsOverLaterUnlimited() {
        GrantedSpellRef limited = new GrantedSpellRef("fireball-phb", null, null);
        limited.setLimitedBySlots(true);
        GrantedSpellRef plain = new GrantedSpellRef("fireball-phb", null, 5);
        stubFeat(grantOf(plain, limited));

        Spell fireball = spellWithUrl("fireball-phb");
        when(spellRepository.findAllShortByUrlIn(any())).thenReturn(List.of(fireball));
        when(spellMapper.toShort(fireball)).thenReturn(spellShort("fireball-phb"));

        var granted = List.copyOf(service.getFeat("evocation-adept-phb").getGrantedSpells());

        assertEquals(1, granted.size());
        assertEquals(Boolean.TRUE, granted.get(0).getLimitedBySlots());
        assertNull(granted.get(0).getRequiredLevel());
    }

    private static FeatMechanics grantOf(GrantedSpellRef... refs) {
        SpellGrant spells = new SpellGrant();
        spells.setSpells(List.of(refs));

        FeatMechanics mechanics = new FeatMechanics();
        mechanics.setSpells(spells);
        return mechanics;
    }

    private static FeatMechanics classListOf(ClassSpellListGrant... classLists) {
        SpellGrant spells = new SpellGrant();
        spells.setClassLists(List.of(classLists));

        FeatMechanics mechanics = new FeatMechanics();
        mechanics.setSpells(spells);
        return mechanics;
    }

    private static ClassSpellListGrant classList(Integer requiredLevel, Integer level, Integer maxLevel,
                                                 boolean fromSlots, String... classUrls) {
        ClassSpellListGrant classList = new ClassSpellListGrant();
        classList.setRequiredLevel(requiredLevel);
        classList.setLevel(level);
        classList.setMaxLevel(maxLevel);
        classList.setMaxLevelFromSlots(fromSlots ? Boolean.TRUE : null);
        classList.setClasses(Arrays.stream(classUrls).map(url -> new EntityRef(url, null)).toList());
        return classList;
    }

    /** Заклинания класса в справочнике: у каждого проставлена принадлежность классу. */
    private void stubClassSpells(String classUrl, Spell... spells) {
        for (Spell spell : spells) {
            when(spellMapper.toShortWithoutClasses(spell))
                    .thenReturn(spellShort(spell.getUrl(), spell.getLevel()));
        }

        when(spellMapper.toAffiliationDto(any(), any(), any()))
                .thenAnswer(call -> new SpellAffiliationDto(call.getArgument(0), call.getArgument(1), null));
        when(spellRepository.findAllByClassUrlIn(any())).thenReturn(List.of(spells));
        when(spellRepository.findClassAffiliationRows(any())).thenReturn(Arrays.stream(spells)
                .map(spell -> new SpellClassAffiliationRow(spell.getUrl(), classUrl, classUrl, null))
                .toList());
    }

    private static Spell spellWithLevel(String url, long level) {
        Spell spell = spellWithUrl(url);
        spell.setLevel(level);
        return spell;
    }

    private static SpellShortResponse spellShort(String url, Long level) {
        SpellShortResponse response = spellShort(url);
        response.setLevel(level);
        return response;
    }
}
