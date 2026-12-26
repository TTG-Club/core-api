package club.ttg.dnd5.domain.beastiary.model;

import club.ttg.dnd5.domain.beastiary.model.action.CreatureAction;
import club.ttg.dnd5.domain.beastiary.model.language.CreatureLanguages;
import club.ttg.dnd5.domain.beastiary.model.spellcasting.CreatureSpellcastingBlock;
import club.ttg.dnd5.domain.beastiary.model.sense.Senses;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.common.dictionary.Alignment;
import club.ttg.dnd5.domain.common.dictionary.Condition;
import club.ttg.dnd5.domain.common.dictionary.DamageType;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.model.EquipmentItem;
import club.ttg.dnd5.domain.common.model.NamedEntity;
import io.hypersistence.utils.hibernate.type.json.JsonType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.Type;

import java.util.Collection;
import java.util.List;

/**
 * Существо из бестиария
 */
@DynamicUpdate
@Getter
@Setter
@NoArgsConstructor

@Entity
@Table(name = "bestiary",
        indexes = {
                @Index(name = "url_index", columnList = "url"),
                @Index(name = "name_index", columnList = "name, english, alternative")
        }
)
public class Creature extends NamedEntity {
    /**
     * Размеры существа.
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureSize sizes;

    /**
     * Типы существа.
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureCategory types;

    /**
     * Мирровозрение
     */
    @Enumerated(EnumType.STRING)
    private Alignment alignment;

    /**
     * Класс доспеха (КД)
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureArmor armor;

    /**
     * Бонус инициативы
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureInitiative initiative;

    /**
     * Хиты
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureHit hit;

    /**
     * Скорости
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureSpeeds speeds;

    /**
     * Характеристики существа
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureAbilities abilities;

    /**
     * Снаряжение строкой — поле старого импорта. Инвентарь ведётся позициями
     * ({@link #inventory}) и своей строкой ({@link #inventoryText}); это остаётся
     * запасным видом для записей, которым инвентарь ещё не завели.
     */
    private String equipments;

    /**
     * Инвентарь существа позициями — те же карточки сайта, что и в стартовом
     * снаряжении предыстории и класса. По ним ВТТГ раскладывает предметы в сумку
     * существа: строка книги ни веса, ни урона не несёт, а мастеру нужно именно это.
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private List<EquipmentItem> inventory;

    /**
     * Свободная строка инвентаря: количества словами («три кинжала») и позиции,
     * которым карточки на сайте нет. Идёт рядом с позициями, а не вместо них.
     */
    @Column(name = "inventory_text")
    private String inventoryText;

    /**
     * Навыки
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<CreatureSkill> skills;

    /**
     * Уязвимости
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<DamageType> vulnerabilities;
    private String vulnerabilitiesText;

    /**
     * Сопротивления
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<DamageType> resistance;
    private String resistanceText;

    /**
     * Иммунитеты к урону
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<DamageType> immunityToDamage;

    /**
     * Иммунитеты к состояниям
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<Condition> immunityToCondition;

    private String immunityText;

    /**
     * Языки
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureLanguages languages;

    /**
     * Чувства
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Senses senses;

    /**
     * Опыт
     */
    private Long experience;

    /**
     * Дополнительный опыт: в логове или за мифическое столкновение, см. {@link #experienceExtraType}
     */
    private Long experienceInLair;

    /**
     * За что дополнительный опыт: в логове ({@code null} — тоже) или за мифическое столкновение
     */
    @Enumerated(EnumType.STRING)
    private ExtraExperienceType experienceExtraType;

    /**
     * Дополнительный текст в ПО
     */
    private String experienceSuffix;

    /**
     * Черты
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<CreatureTrait> traits;

    /**
     * Действия
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<CreatureAction> actions;

    /**
     * Бонусные действия
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<CreatureAction> bonusActions;

    /**
     * Реакции
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<CreatureAction> reactions;

    private String legendaryDescription;

    /**
     * Количество легендарных действий
     */
    private byte legendaryAction;
    /**
     * Количество легендарных действий в логове
     */
    private byte legendaryActionInLair;
    /**
     * Легендарные действия
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private Collection<CreatureAction> legendaryActions;

    /**
     * Мифические действия
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureMythic mythic;

    /**
     * Логово
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureLair lair;

    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private CreatureSection section;

    /**
     * Спутники — url существ, с которыми это существо обычно встречается (рыцарь и
     * боевой конь). Генератор столкновений охотнее берёт их в свиту.
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private List<String> companions;

    /**
     * Активные эффекты существа в вокабуляре VTTG — та же модель и та же колонка, что у
     * черты ({@code Feat.activeEffects}) и предмета.
     *
     * <p>Статблок описывает существо числами, а эффект описывает, что существо НАКЛАДЫВАЕТ
     * или чем постоянно отличается от своих чисел: аура паладина-нежити, врождённое
     * состояние, сопротивление с условием. На виртуальном столе такой эффект уезжает на
     * токен как есть.</p>
     */
    @Type(JsonType.class)
    @Column(name = "active_effects", columnDefinition = "jsonb")
    private List<ActiveEffect> activeEffects;

    /**
     * Заклинания существа блоками: у каждого своя заклинательная характеристика, своя Сл и
     * свои порции по ограничению применений.
     *
     * <p>Машинные данные для виртуального стола, а не для карточки сайта: статблок описывает
     * заклинания текстом записи действия и продолжает это делать. Заводятся блоки руками в
     * мастерской — разбора описаний у них нет.</p>
     */
    @Type(JsonType.class)
    @Column(columnDefinition = "jsonb")
    private List<CreatureSpellcastingBlock> spellcasting;

    @ManyToOne
    @JoinColumn(name = "source")
    private Source source;
    private Long sourcePage;
}
