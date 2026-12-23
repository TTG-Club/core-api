package club.ttg.dnd5.domain.character_class.rest.dto;

import club.ttg.dnd5.domain.character_class.model.ClassFeature;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureOptionsChoice;
import club.ttg.dnd5.domain.character_class.model.mechanics.ClassMechanics;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.rest.dto.FeatSpellListGroupResponse;
import club.ttg.dnd5.domain.common.rest.dto.GrantedSpellResponse;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.source.rest.mapper.SourceResponseFactory;
import club.ttg.dnd5.dto.base.serializer.MarkupDescriptionSerializer;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class ClassFeatureDto {

    @Schema(description = "Является ли способность подклассовой")
    private Boolean isSubclass;

    @Schema(description = "Уникальный ключ особенности", example = "action_surge")
    private String key;

    @Schema(description = "Уровень получения особенности", example = "2")
    private int level;

    @Schema(description = "Название особенности", example = "Всплеск действий")
    private String name;

    @Schema(description = "Название опций для умения", example = "Таинственные воззвания")
    private String optionsName;

    @Schema(description = "Описание особенности", requiredMode = Schema.RequiredMode.REQUIRED)
    @JsonSerialize(using = MarkupDescriptionSerializer.class)
    private String description;

    @Schema(description = "Дополнительный текст рядом с уровнем", example = "Дополнительное использование")
    private String additional;

    @Schema(description = "Масштабирование  особенности по уровням")
    List<ClassFeatureScalingDto> scaling;

    @Schema(description = "Options available for this feature")
    private List<ClassFeatureOptionDto> options;

    @Schema(description = "Настройка выбора из списка вариантов; пусто — список только справочный")
    private ClassFeatureOptionsChoice optionsChoice;

    @Schema(description = "Скрывать умение в подклассе")
    private boolean hideInSubclasses;

    @Schema(description = "Умение увеличивает характеристики")
    private boolean abilityImprovement;

    @Schema(description = "Умение даёт выбор одной черты категории «Боевой стиль»")
    private boolean fightingStyleChoice;

    @Schema(description = "Выбор владения навыками, который даёт умение")
    private ClassFeatureSkillChoiceDto skillChoice;

    @Schema(description = "Умение только информирует и не попадает в лист персонажа")
    private boolean informationalOnly;

    @Schema(description = "Механика влияния умения на лист персонажа")
    private ClassMechanics mechanics;

    @Schema(description = "Активные эффекты умения в вокабуляре VTTG")
    private List<ActiveEffect> activeEffects;

    /**
     * Заклинания, которые умение выдаёт без выбора, — записями справочника.
     *
     * <p>Механика хранит их ссылками, а листу персонажа нужен круг: без него заклинание
     * некуда положить в книгу. Подставляет их сервис ({@code ClassService}), потому что
     * маппер в справочник не ходит.</p>
     */
    @Schema(description = "Заклинания, выдаваемые умением, с данными справочника")
    private List<GrantedSpellResponse> grantedSpells;

    /**
     * Расширение списка заклинаний — списками с данными справочника. В механике лежат
     * одни ссылки, а листу персонажа нужен круг: без него заклинание некуда положить в
     * окно добавления. Подставляет сервис, как и {@link #grantedSpells}.
     */
    @Schema(description = "Расширение списка заклинаний с данными справочника")
    private Collection<FeatSpellListGroupResponse> spellListGroups;

    public ClassFeatureDto(ClassFeature classFeature, boolean isSubclass) {
        this(classFeature, isSubclass, isSubclass);
    }

    public ClassFeatureDto(ClassFeature classFeature, boolean isSubclass, boolean filterForSubclassContext) {
        this.isSubclass = isSubclass;
        this.key = classFeature.getKey();
        this.level = classFeature.getLevel();
        this.name = classFeature.getName();
        this.optionsName = classFeature.getOptionsName();
        this.description = classFeature.getDescription();
        this.additional = classFeature.getAdditional();
        this.hideInSubclasses = classFeature.isHideInSubclasses();
        this.abilityImprovement = classFeature.isAbilityImprovement();
        this.fightingStyleChoice = classFeature.isFightingStyleChoice();
        this.skillChoice = Optional.ofNullable(classFeature.getSkillChoice())
                .map(ClassFeatureSkillChoiceDto::new)
                .orElse(null);
        this.informationalOnly = classFeature.isInformationalOnly();
        this.mechanics = classFeature.getMechanics();
        this.activeEffects = classFeature.getActiveEffects();
        this.optionsChoice = Optional.ofNullable(classFeature.getOptionsChoice())
                .map(ClassFeatureOptionsChoice::new)
                .orElse(null);
        if (filterForSubclassContext) {
            this.scaling = Optional.ofNullable(classFeature.getScaling())
                    .orElse(List.of())
                    .stream()
                    .filter(featureScaling -> !featureScaling.isHideInSubclasses())
                    .map(ClassFeatureScalingDto::new)
                    .toList();
            this.options = Optional.ofNullable(classFeature.getOptions())
                    .orElse(List.of())
                    .stream()
                    .filter(option -> !option.isHideInSubclasses())
                    .map(ClassFeatureOptionDto::new)
                    .toList();
        } else {
            this.scaling = Optional.ofNullable(classFeature.getScaling())
                    .orElse(List.of())
                    .stream()
                    .map(ClassFeatureScalingDto::new)
                    .toList();
            this.options = Optional.ofNullable(classFeature.getOptions())
                    .orElse(List.of())
                    .stream()
                    .map(ClassFeatureOptionDto::new)
                    .toList();
        }
    }

    /**
     * Ставит вариантам без собственного источника источник класса, которому принадлежит умение.
     *
     * <p>Владельца знает только тот, кто собирает умения: на странице подкласса рядом стоят
     * умения класса и подкласса, и источники у них разные.</p>
     *
     * @param ownerSource источник класса или подкласса; {@code null} — источника нет
     * @return это же умение
     */
    public ClassFeatureDto withOwnerSource(Source ownerSource) {
        for (ClassFeatureOptionDto option : this.options) {
            boolean ownerOption = option.getSourceUrl() == null
                    || ownerSource != null && option.getSourceUrl().equals(ownerSource.getUrl());
            option.setOtherSource(!ownerOption);
            if (ownerOption && ownerSource != null) {
                option.setSource(SourceResponseFactory.of(ownerSource));
            }
        }
        return this;
    }
}
