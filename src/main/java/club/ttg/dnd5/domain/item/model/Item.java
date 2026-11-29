package club.ttg.dnd5.domain.item.model;

import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.common.dictionary.Coin;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.model.EquipmentItem;
import club.ttg.dnd5.domain.common.model.NamedEntity;
import club.ttg.dnd5.domain.item.model.tool.Tool;
import club.ttg.dnd5.domain.item.model.weapon.Weapon;
import io.hypersistence.utils.hibernate.type.json.JsonType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Type;

import java.util.List;
import java.util.Set;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "item", indexes = {
        @Index(name = "url_index", columnList = "url"),
        @Index(name = "name_index", columnList = "name, english, alternative")
})
public class Item extends NamedEntity {
    @Enumerated(EnumType.STRING)
    private ItemCategory category = ItemCategory.ITEM;

    @Type(JsonType.class)
    @Column(name = "item_types", columnDefinition = "jsonb")
    private Set<ItemType> types;
    /** Стоимость предмета */
    private String cost;
    /** Номинал монеты */
    @Enumerated(EnumType.STRING)
    private Coin coin;
    /**
     * Вес предмета в фунтах — по правилам D&D 5e вес всегда в фунтах, дроби десятичными
     * (¼ → 0.25). Пусто — вес не указан («—» в справочнике). Подпись «фнт.» добавляется
     * при выдаче.
     */
    private Double weight;

    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Armor armor;

    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Weapon weapon;

    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Tool tool;

    /**
     * Категория снаряжения в вокабуляре VTTG ({@code EquipmentCategory}):
     * {@code adventurer-equipment}, {@code trinket}, {@code clothing}, {@code ring},
     * {@code wand}, {@code wondrous}, {@code potion}, {@code food}, {@code vehicle-equipment}.
     *
     * <p>Броню задаёт {@link #armor} своим словарём сайта, поэтому её значения здесь не
     * ожидаются. Пусто — категория выводится из типов предмета, как раньше.</p>
     */
    @Column(name = "equipment_category")
    private String equipmentCategory;

    /**
     * Тратит ли применение единицу предмета: зелья, яды, боеприпасы, еда
     * ({@code DnDGameItem.consumable} в вокабуляре VTTG). Пусто — не расходуется.
     *
     * <p>Своим полем, а не только выводом по типам предмета: с dnd5e-2024 0.8.62
     * стрелковое оружие на листе заряжают любым расходуемым предметом, и решает это
     * именно признак расхода. Тип его не предсказывает — «Мыло» расходуется, а
     * «Верёвка» нет, — поэтому признак ставит мастерская, как у магического
     * предмета.</p>
     */
    private Boolean consumable;

    /**
     * Предмет-хранилище: рюкзак, мешок, сундук ({@code DnDGameItem.container} в вокабуляре
     * VTTG). Пусто — не контейнер.
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private ItemContainer container;

    /**
     * Содержимое набора: «Набор путешественника», «Набор взломщика». На листе персонажа
     * набор распаковывают — позиции ложатся в инвентарь, а сам набор уходит.
     *
     * <p>Позиции — ссылки на предметы справочника с количеством, как у стартового
     * снаряжения. Позиция без ссылки — свободное уточнение, лист заводит её по названию.
     * Пусто — предмет не набор.</p>
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private List<EquipmentItem> contents;

    /**
     * Сколько раз предметом можно воспользоваться: у «Набора целителя» 10. Остаток —
     * состояние экземпляра и живёт на листе персонажа. Пусто — счётчика нет.
     */
    @Column(name = "max_uses")
    private Integer uses;

    /**
     * Активные эффекты предмета в вокабуляре VTTG — та же модель, что у заклинания,
     * черты и магического предмета.
     *
     * <p>Своей колонкой, а не полем внутри {@link #weapon}/{@link #armor}: эффект живёт у
     * предмета любого рода, а подформа — только у своего. Так же лежит и в самой системе
     * dnd5e-2024, где {@code activeEffects} — поле предмета, а не его боевого блока.</p>
     */
    @Type(JsonType.class)
    @Column(name = "active_effects", columnDefinition = "jsonb")
    private List<ActiveEffect> activeEffects;

    @ManyToOne
    @JoinColumn(name = "source")
    private Source source;
    private Long sourcePage;
}
