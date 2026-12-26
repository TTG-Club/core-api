package club.ttg.dnd5.domain.beastiary.rest.mapper;

import club.ttg.dnd5.domain.beastiary.model.Creature;
import club.ttg.dnd5.domain.beastiary.rest.dto.LegendaryActionResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.mapstruct.Mapper;
import org.mapstruct.Named;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;

@Mapper(componentModel = "spring", uses = { ActionMapper.class })
public abstract class LegendaryMapper {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    @Autowired
    protected ActionMapper actionMapper;

    @Named("toLegendary")
    public LegendaryActionResponse toLegendary(Creature creature) {
        var response = new LegendaryActionResponse();

        if (creature.getLegendaryActions() != null) {
            response.setActions(
                    creature.getLegendaryActions().stream()
                            .map(actionMapper::toResponse)
                            .toList()
            );
        }

        var inLair = creature.getLegendaryActionInLair();
        var base = creature.getLegendaryAction();

        response.setCount(inLair > 0
                ? "%d (%d в логове)".formatted(base, inLair)
                : String.valueOf(base)
        );
        response.setDescription(toMarkup(creature.getLegendaryDescription()));
        return response;
    }

    /**
     * Приводит описание к разметке. Редактор хранит её JSON-массивом, а у старых записей в
     * колонке лежит обычный текст: в ответ без кавычек он сломал бы JSON.
     *
     * @param description описание из базы.
     * @return JSON-массив разметки или {@code null}, если описания нет.
     */
    private static String toMarkup(String description) {
        if (!StringUtils.hasText(description)) {
            return null;
        }
        try {
            if (OBJECT_MAPPER.readTree(description).isContainerNode()) {
                return description;
            }
        } catch (JsonProcessingException ignored) {
            // Не JSON — обычный текст старой записи.
        }
        return OBJECT_MAPPER.valueToTree(description.strip().split("\\R\\s*\\R")).toString();
    }
}
