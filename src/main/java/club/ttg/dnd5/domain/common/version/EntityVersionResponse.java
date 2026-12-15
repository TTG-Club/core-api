package club.ttg.dnd5.domain.common.version;

import club.ttg.dnd5.domain.common.rest.dto.NameResponse;
import club.ttg.dnd5.dto.base.SourceResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Одна версия записи для переключателя в шапке: паладин из PHB, паладин из WoW.
 *
 * @param url    адрес версии в том же разделе
 * @param name   название версии
 * @param source источник версии: его метка и группа рисуются бейджем
 * @param base   это основа, на которой сделаны остальные версии
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Версия записи")
public record EntityVersionResponse(
        @Schema(description = "адрес версии", requiredMode = Schema.RequiredMode.REQUIRED)
        String url,
        @Schema(description = "название версии", requiredMode = Schema.RequiredMode.REQUIRED)
        NameResponse name,
        @Schema(description = "источник версии")
        SourceResponse source,
        @Schema(description = "основа, на которой сделаны остальные версии", requiredMode = Schema.RequiredMode.REQUIRED)
        boolean base) {
}
