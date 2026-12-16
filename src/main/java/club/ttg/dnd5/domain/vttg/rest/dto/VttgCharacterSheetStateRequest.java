package club.ttg.dnd5.domain.vttg.rest.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.annotation.Nullable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

/**
 * Состояние персонажа из VTTG, которое модуль импорта отправляет обратно на лист: хиты, опыт,
 * вдохновение, монеты, потраченные ячейки, кости хитов и заряды ресурсов. Каждое поле
 * необязательно — не присланное на листе не меняется. Состав персонажа (предметы, заклинания,
 * черты, уровни) этим запросом не меняется вовсе.
 */
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
public class VttgCharacterSheetStateRequest {

    @NotNull
    @PositiveOrZero
    @Schema(description = "Версия листа, с которой модуль сравнивал состояние. Устаревшая — 409")
    private Long version;

    @Nullable
    @Valid
    @Schema(description = "Текущие и временные хиты (health.current, health.temporary)")
    private HitPoints hitPoints;

    @Nullable
    @PositiveOrZero
    @Schema(description = "Опыт (experience.current)")
    private Integer experience;

    @Nullable
    @Schema(description = "Вдохновение")
    private Boolean inspiration;

    @Nullable
    @Valid
    @Schema(description = "Монеты пяти видов; свои валюты листа не меняются")
    private Currency currency;

    @Nullable
    @Size(max = 20)
    @Schema(description = "Потраченные ячейки заклинаний — заменяют список листа целиком")
    private List<@Valid @NotNull SpellSlot> spellSlots;

    @Nullable
    @Size(max = 20)
    @Schema(description = "Оставшиеся кости хитов по размеру кости; размер, которого нет на листе, пропускается")
    private List<@Valid @NotNull HitDie> hitDice;

    @Nullable
    @Size(max = 100)
    @Schema(description = "Текущие заряды ресурсов по id ресурса листа; id, которого нет на листе, пропускается")
    private List<@Valid @NotNull ClassResource> classResources;

    /** Меняет ли запрос что-то кроме хитов: такое можно только владельцу и редактору листа. */
    public boolean touchesMoreThanHitPoints() {
        return experience != null || inspiration != null || currency != null
                || spellSlots != null || hitDice != null || classResources != null;
    }

    /** Текущие и временные хиты. */
    @NoArgsConstructor
    @AllArgsConstructor
    @Getter
    @Setter
    public static class HitPoints {
        @NotNull
        @PositiveOrZero
        private Integer current;

        @NotNull
        @PositiveOrZero
        private Integer temporary;
    }

    /** Монеты листа. */
    @NoArgsConstructor
    @AllArgsConstructor
    @Getter
    @Setter
    public static class Currency {
        @NotNull
        @PositiveOrZero
        private Integer copper;

        @NotNull
        @PositiveOrZero
        private Integer silver;

        @NotNull
        @PositiveOrZero
        private Integer electrum;

        @NotNull
        @PositiveOrZero
        private Integer gold;

        @NotNull
        @PositiveOrZero
        private Integer platinum;
    }

    /** Потраченные ячейки одного круга; {@code pact} — ячейки магии договора. */
    @NoArgsConstructor
    @AllArgsConstructor
    @Getter
    @Setter
    public static class SpellSlot {
        @NotNull
        @Min(1)
        @Max(9)
        private Integer level;

        @NotNull
        @PositiveOrZero
        private Integer used;

        @NotNull
        @Pattern(regexp = "standard|pact")
        private String kind;
    }

    /** Оставшиеся кости хитов одного размера. */
    @NoArgsConstructor
    @AllArgsConstructor
    @Getter
    @Setter
    public static class HitDie {
        @NotNull
        @Min(4)
        @Max(20)
        private Integer die;

        @NotNull
        @PositiveOrZero
        private Integer current;
    }

    /** Текущие заряды ресурса. */
    @NoArgsConstructor
    @AllArgsConstructor
    @Getter
    @Setter
    public static class ClassResource {
        @NotBlank
        @Size(max = 300)
        private String id;

        @NotNull
        @PositiveOrZero
        private Integer current;
    }
}
