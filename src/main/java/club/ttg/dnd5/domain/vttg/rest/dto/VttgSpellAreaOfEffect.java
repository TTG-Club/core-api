package club.ttg.dnd5.domain.vttg.rest.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class VttgSpellAreaOfEffect {
    private String shape;
    private int size;
    private Integer width;
    /** Высота области; нет поля — высота неизвестна либо следует из самой фигуры. */
    private Integer height;
    private String unit;
    /**
     * Какая фигура стоит за кругом: {@code sphere}, {@code cylinder} или {@code emanation}.
     * У остальных форм поля нет — там фигуру называет сама {@code shape}.
     */
    private String figure;
}
