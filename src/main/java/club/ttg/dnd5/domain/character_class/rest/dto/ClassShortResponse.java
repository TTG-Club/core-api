package club.ttg.dnd5.domain.character_class.rest.dto;

import club.ttg.dnd5.domain.common.model.ImageFrame;
import club.ttg.dnd5.domain.common.rest.dto.ShortResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class ClassShortResponse extends ShortResponse {
    @Schema(description = "Ссылка на изображение бэкграунда")
    private String image;

    @Schema(description = "Кадр обложки; null — не настроен")
    private ImageFrame imageFrame;

    @Schema(description = "Имеет ли подклассы")
    private boolean hasSubclasses;

    /**
     * Подкласс в списке класса привязан к нему дополнительной связью, а не свой: ссылка
     * на него несёт контекст класса ({@code ?class=}). Только в списке подклассов класса.
     */
    @Schema(description = "Подкласс привязан к классу дополнительной связью, а не свой")
    private boolean linked;
}
