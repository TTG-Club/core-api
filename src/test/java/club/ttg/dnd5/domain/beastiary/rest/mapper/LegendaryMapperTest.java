package club.ttg.dnd5.domain.beastiary.rest.mapper;

import club.ttg.dnd5.domain.beastiary.model.Creature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LegendaryMapperTest {

    private final LegendaryMapper mapper = new LegendaryMapperImpl();
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Обычный текст старой записи уходит в ответ разметкой, а не ломает JSON. */
    @Test
    void plainTextDescriptionBecomesMarkup() throws Exception {
        assertEquals(objectMapper.readTree("[\"3 действия, \\\"особые\\\".\", \"Второй абзац\"]"),
                description("3 действия, \"особые\".\n\nВторой абзац"));
        assertEquals(objectMapper.readTree("[\"{@b Жирный} текст\"]"), description("{@b Жирный} текст"));
    }

    @Test
    void markupDescriptionIsKeptAsIs() throws Exception {
        assertEquals(objectMapper.readTree("[\"{@b Жирный} текст\"]"), description("[\"{@b Жирный} текст\"]"));
    }

    @Test
    void emptyDescriptionIsOmitted() throws Exception {
        assertNull(description(null));
        assertNull(description(""));
    }

    private JsonNode description(String stored) throws Exception {
        Creature creature = new Creature();
        creature.setLegendaryDescription(stored);

        return objectMapper.readTree(objectMapper.writeValueAsString(mapper.toLegendary(creature)))
                .get("description");
    }
}
