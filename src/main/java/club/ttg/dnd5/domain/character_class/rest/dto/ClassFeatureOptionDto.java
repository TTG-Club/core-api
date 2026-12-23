package club.ttg.dnd5.domain.character_class.rest.dto;

import club.ttg.dnd5.domain.character_class.model.ClassFeatureOption;
import club.ttg.dnd5.domain.character_class.model.mechanics.ClassMechanics;
import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.common.rest.dto.FeatSpellListGroupResponse;
import club.ttg.dnd5.domain.common.rest.dto.GrantedSpellResponse;
import club.ttg.dnd5.domain.common.rest.dto.Name;
import club.ttg.dnd5.dto.base.SourceResponse;
import club.ttg.dnd5.dto.base.serializer.MarkupDescriptionSerializer;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Collection;
import java.util.List;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class ClassFeatureOptionDto {

    @Schema(description = "Stable option slug", example = "agonizing_blast")
    private String key;

    @Schema(description = "Option name")
    private Name name;

    @Schema(description = "Option description")
    @JsonSerialize(using = MarkupDescriptionSerializer.class)
    private String description;

    @Schema(description = "Short additional label")
    private String additional;

    @Schema(description = "Option prerequisite")
    @JsonSerialize(using = MarkupDescriptionSerializer.class)
    private String prerequisite;

    @Schema(description = "Required class level for this option")
    private Integer requiredClassLevel;

    @Schema(description = "Hide option in subclass and multiclass contexts")
    private boolean hideInSubclasses;

    @Schema(description = "Вариант можно выбрать повторно на следующей ступени выбора")
    private boolean repeatable;

    /** Собственный источник варианта; {@code null} — вариант из источника класса. */
    @JsonIgnore
    private String sourceUrl;

    /**
     * Источник варианта для показа: собственный либо источник класса, которому
     * принадлежит умение. Собственный подставляет {@code ClassFeatureOptionSourceResolver}.
     */
    @Schema(description = "Источник варианта: собственный либо источник класса")
    private SourceResponse source;

    @Schema(description = "Вариант добавлен другой книгой: его источник не совпадает с источником класса")
    private boolean otherSource;

    /**
     * Вариант из книги, выключенной у пользователя в профиле. Он помечается, а не
     * убирается: лист персонажа пересобирает по записи класса уже взятые варианты, и
     * без записи взятое воззвание пропало бы при повышении уровня.
     */
    @Schema(description = "Источник варианта выключен в профиле пользователя: вариант не показывается")
    private boolean sourceDisabled;

    @Schema(description = "Механика влияния варианта на лист персонажа")
    private ClassMechanics mechanics;

    @Schema(description = "Активные эффекты варианта в вокабуляре VTTG")
    private List<ActiveEffect> activeEffects;

    /**
     * Заклинания, которые вариант выдаёт без выбора, — записями справочника.
     *
     * <p>Подставляются так же, как у умения ({@code ClassFeatureDto.grantedSpells}): в
     * механике лежат ссылки, а листу персонажа нужен круг заклинания, чтобы положить его
     * в книгу.</p>
     */
    @Schema(description = "Заклинания, выдаваемые вариантом, с данными справочника")
    private List<GrantedSpellResponse> grantedSpells;

    /**
     * Расширение списка заклинаний — списками с данными справочника. В механике лежат
     * одни ссылки, а листу персонажа нужен круг: без него заклинание некуда положить в
     * окно добавления. Подставляет сервис, как и {@link #grantedSpells}.
     */
    @Schema(description = "Расширение списка заклинаний с данными справочника")
    private Collection<FeatSpellListGroupResponse> spellListGroups;

    public ClassFeatureOptionDto(ClassFeatureOption option) {
        this.key = option.getKey();
        this.name = option.getName();
        this.description = option.getDescription();
        this.additional = option.getAdditional();
        this.prerequisite = option.getPrerequisite();
        this.requiredClassLevel = option.getRequiredClassLevel();
        this.hideInSubclasses = option.isHideInSubclasses();
        this.repeatable = option.isRepeatable();
        this.sourceUrl = option.getSourceUrl();
        this.mechanics = option.getMechanics();
        this.activeEffects = option.getActiveEffects();
    }
}
