package club.ttg.dnd5.domain.item.rest.mapper;

import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.model.EquipmentItem;
import club.ttg.dnd5.domain.common.version.EntityBaseUrlMapping;
import club.ttg.dnd5.domain.item.model.Item;
import club.ttg.dnd5.domain.item.model.ItemContainer;
import club.ttg.dnd5.domain.item.model.ItemType;
import club.ttg.dnd5.domain.item.model.tool.Tool;
import club.ttg.dnd5.domain.item.model.weapon.DamagePart;
import club.ttg.dnd5.domain.item.model.weapon.Weapon;
import club.ttg.dnd5.domain.item.rest.dto.ItemRequest;
import club.ttg.dnd5.dto.base.mapping.BaseMapping;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Round-trip блоков предмета, появившихся ради паритета с системой D&amp;D приложения.
 *
 * <p>Форма мастерской и снимки ревизий собираются одним {@code toRequest}, поэтому
 * потеря поля здесь означала бы и пустую вкладку в редакторе, и испорченную историю
 * правок.</p>
 */
@ExtendWith(MockitoExtension.class)
class ItemMapperTest {

    @Mock
    private BaseMapping baseMapping;

    @Mock
    private EntityBaseUrlMapping entityBaseUrlMapping;

    @InjectMocks
    private ItemMapperImpl mapper;

    /**
     * Хранилище меняется, только если запрос прислал поле: форма, которая о нём не знает,
     * разметку не стирает, а явный {@code null} снимает признак.
     */
    @Test
    void containerChangesOnlyWhenRequestSendsIt() throws Exception {
        Item item = new Item();
        item.setContainer(new ItemContainer(30.0, null));

        ObjectMapper json = new ObjectMapper();
        mapper.updateEntity(json.readValue("{\"name\":{\"rus\":\"Рюкзак\"}}", ItemRequest.class), null, item);
        assertEquals(30.0, item.getContainer().getCapacityWeight());

        mapper.updateEntity(json.readValue("{\"container\":{\"capacityWeight\":40}}", ItemRequest.class), null, item);
        assertEquals(40.0, item.getContainer().getCapacityWeight());

        mapper.updateEntity(json.readValue("{\"container\":null}", ItemRequest.class), null, item);
        assertNull(item.getContainer());

        Item created = mapper.toEntity(json.readValue("{\"container\":{}}", ItemRequest.class), null);
        assertNotNull(created.getContainer());
        assertNull(created.getContainer().getCapacityWeight());

        ItemRequest form = mapper.toRequest(item);
        assertFalse(json.readTree(json.writeValueAsString(form)).has("containerSet"));
    }

    /**
     * Содержимое набора и число использований меняются, только если запрос их прислал;
     * пустой список и ноль использований хранятся как «нет».
     */
    @Test
    void kitFieldsChangeOnlyWhenRequestSendsThem() throws Exception {
        Item item = new Item();
        item.setContents(List.of(new EquipmentItem("rope-phb", "Верёвка", 1, null)));
        item.setUses(10);

        ObjectMapper json = new ObjectMapper();
        mapper.updateEntity(json.readValue("{\"name\":{\"rus\":\"Набор\"}}", ItemRequest.class), null, item);
        assertEquals(1, item.getContents().size());
        assertEquals(10, item.getUses());

        mapper.updateEntity(json.readValue(
                "{\"contents\":[{\"url\":\"torch-phb\",\"name\":\"Факел\",\"quantity\":10}],\"uses\":5}",
                ItemRequest.class), null, item);
        assertEquals("torch-phb", item.getContents().getFirst().getUrl());
        assertEquals(10, item.getContents().getFirst().getQuantity());
        assertEquals(5, item.getUses());

        mapper.updateEntity(json.readValue("{\"contents\":[],\"uses\":0}", ItemRequest.class), null, item);
        assertNull(item.getContents());
        assertNull(item.getUses());

        Item created = mapper.toEntity(json.readValue("{\"uses\":10}", ItemRequest.class), null);
        assertEquals(10, created.getUses());

        item.setUses(10);
        var form = json.readTree(json.writeValueAsString(mapper.toRequest(item)));
        assertEquals(10, form.get("uses").asInt());
        assertFalse(form.has("usesSet"));
        assertFalse(form.has("contentsSet"));
    }

    /** Части урона и боевые поля оружия доезжают до записи и обратно в форму. */
    @Test
    void keepsWeaponParityFieldsBetweenRequestAndEntity() {
        Weapon weapon = new Weapon();
        weapon.setBaseType("longsword");
        weapon.setReach(10);
        weapon.setAttackAbility("dexterity");
        weapon.setProficiencyMode("always");
        weapon.setAttackBonus(1);
        weapon.setDamageAbility("none");
        weapon.setDamageBonus(2);
        weapon.setSaveType("strength");
        weapon.setSaveEffect("half");
        weapon.setDamageParts(List.of(damagePart("1к8@dmg.slashing", "1к10@dmg.slashing")));

        ItemRequest request = new ItemRequest();
        request.setWeapon(weapon);

        Item item = mapper.toEntity(request, null);
        Weapon stored = item.getWeapon();

        assertNotNull(stored);
        assertEquals("longsword", stored.getBaseType());
        assertEquals(10, stored.getReach());
        assertEquals("dexterity", stored.getAttackAbility());
        assertEquals("always", stored.getProficiencyMode());
        assertEquals(1, stored.getAttackBonus());
        assertEquals("none", stored.getDamageAbility());
        assertEquals(2, stored.getDamageBonus());
        assertEquals("strength", stored.getSaveType());
        assertEquals("half", stored.getSaveEffect());

        Weapon roundTripped = mapper.toRequest(item).getWeapon();
        assertEquals(1, roundTripped.getDamageParts().size());
        assertEquals("1к8@dmg.slashing", roundTripped.getDamageParts().getFirst().getFormula());
        assertEquals("1к10@dmg.slashing",
                roundTripped.getDamageParts().getFirst().getVersatileFormula());
    }

    /** Инструмент и категория снаряжения — новые блоки, своих полей у записи не было. */
    @Test
    void keepsToolAndEquipmentCategoryBetweenRequestAndEntity() {
        Tool tool = new Tool();
        tool.setCategory("artisan");
        tool.setBaseType("calligraphers-supplies");
        tool.setAbility("intelligence");
        tool.setBonus(1);
        tool.setProficiencyMode("expertise");

        ItemRequest request = new ItemRequest();
        request.setTool(tool);
        request.setEquipmentCategory("clothing");

        Item item = mapper.toEntity(request, null);

        assertEquals("artisan", item.getTool().getCategory());
        assertEquals("calligraphers-supplies", item.getTool().getBaseType());
        assertEquals("intelligence", item.getTool().getAbility());
        assertEquals(1, item.getTool().getBonus());
        assertEquals("expertise", item.getTool().getProficiencyMode());
        assertEquals("clothing", item.getEquipmentCategory());

        ItemRequest roundTripped = mapper.toRequest(item);
        assertEquals("calligraphers-supplies", roundTripped.getTool().getBaseType());
        assertEquals("clothing", roundTripped.getEquipmentCategory());
    }

    /** Активные эффекты доезжают до записи и обратно — как у черты и заклинания. */
    @Test
    void keepsActiveEffectsBetweenRequestAndEntity() {
        ItemRequest request = new ItemRequest();
        request.setActiveEffects(List.of(effect("boots-of-speed")));

        Item item = mapper.toEntity(request, null);

        assertNotNull(item.getActiveEffects());
        assertEquals("boots-of-speed", item.getActiveEffects().getFirst().getId());
        assertEquals("boots-of-speed",
                mapper.toRequest(item).getActiveEffects().getFirst().getId());
    }

    /**
     * Пустой список стирает прежние эффекты: мастерская шлёт их целиком, и удалённый в
     * форме эффект обязан исчезнуть из записи, а не пережить сохранение.
     */
    @Test
    void emptyActiveEffectsClearStoredOnes() {
        Item item = new Item();
        item.setActiveEffects(new ArrayList<>(List.of(effect("boots-of-speed"))));

        ItemRequest request = new ItemRequest();
        request.setActiveEffects(List.of());

        mapper.updateEntity(request, null, item);

        assertTrue(item.getActiveEffects().isEmpty());
    }

    /**
     * Эффекты доезжают и до публичной детали: по ней лист персонажа сайта
     * считает пассивные бонусы предмета, а «сырой» ответ он для этого не берёт.
     */
    @Test
    void exposesActiveEffectsInDetailResponse() {
        Item item = new Item();
        // Типы у детали обязательны: их подпись собирает тот же маппер.
        item.setTypes(Set.of(ItemType.ADVENTURING_GEAR));
        item.setActiveEffects(List.of(effect("boots-of-speed")));

        assertEquals("boots-of-speed",
                mapper.toDetailResponse(item).getActiveEffects().getFirst().getId());
    }

    /**
     * Вес хранится числом фунтов, а деталь показывает его с подписью «фнт.»: единица в
     * D&amp;D 5e одна, поэтому в данных её не держат. Пустой вес — прочерк.
     */
    @Test
    void showsWeightInPoundsInDetailResponse() {
        Item item = new Item();
        item.setTypes(Set.of(ItemType.ADVENTURING_GEAR));

        item.setWeight(3.0);
        assertEquals("3 фнт.", mapper.toDetailResponse(item).getWeight());
        item.setWeight(0.25);
        assertEquals("0,25 фнт.", mapper.toDetailResponse(item).getWeight());
        item.setWeight(1.5);
        assertEquals("1,5 фнт.", mapper.toDetailResponse(item).getWeight());
        item.setWeight(0.0);
        assertEquals("0 фнт.", mapper.toDetailResponse(item).getWeight());
        item.setWeight(null);
        assertEquals("—", mapper.toDetailResponse(item).getWeight());

        item.setWeight(0.25);
        assertEquals(0.25, mapper.toRequest(item).getWeight());
    }

    /**
     * Предмет без новых блоков сохраняется как раньше: девять сотен записей справочника
     * шлют форму без них, и появление пустышек ломало бы вывод категорий на столе.
     */
    @Test
    void leavesParityBlocksEmptyWhenRequestHasNone() {
        Item item = mapper.toEntity(new ItemRequest(), null);

        assertNull(item.getTool());
        assertNull(item.getEquipmentCategory());
        assertNull(item.getActiveEffects());
    }

    private static DamagePart damagePart(String formula, String versatileFormula) {
        DamagePart part = new DamagePart();
        part.setFormula(formula);
        part.setVersatileFormula(versatileFormula);
        return part;
    }

    private static ActiveEffect effect(String id) {
        ActiveEffect effect = new ActiveEffect();
        effect.setId(id);
        effect.setName("Скорость");
        return effect;
    }
}
