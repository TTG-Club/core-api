package club.ttg.dnd5.domain.beastiary.rest.dto;

import club.ttg.dnd5.dto.base.serializer.MarkupDescriptionSerializer;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

import java.util.Collection;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Getter
@Setter
public class LegendaryActionResponse {
    @Schema(description = "Легендарные действия")
    private Collection<ActionResponse> actions;
    @Schema(description ="Количество легендарных действий")
    private String count;
    @Schema(description ="Описание использования легендарных действий (если отличается от стандартного)")
    @JsonSerialize(using = MarkupDescriptionSerializer.class)
    private String description;
}
