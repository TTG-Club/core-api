package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheet;
import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheetEditorStatus;
import club.ttg.dnd5.domain.tool.sheet.model.SavedCharacterSheet;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetEditorRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.SavedCharacterSheetRepository;
import club.ttg.dnd5.domain.user.model.User;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateRequest;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateRequest.ClassResource;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateRequest.Currency;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateRequest.HitDie;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateRequest.HitPoints;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateRequest.SpellSlot;
import club.ttg.dnd5.exception.ApiException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VttgCharacterSheetStateServiceTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CharacterSheetRepository sheetRepository = mock(CharacterSheetRepository.class);
    private final CharacterSheetEditorRepository editorRepository = mock(CharacterSheetEditorRepository.class);
    private final SavedCharacterSheetRepository savedRepository = mock(SavedCharacterSheetRepository.class);
    private final VttgCharacterSheetStateService service =
            new VttgCharacterSheetStateService(sheetRepository, editorRepository, savedRepository);

    private final User user = signedIn();

    private static final String SHEET_JSON = """
            {
              "name": "Марта",
              "level": 7,
              "health": { "current": 45, "max": 45, "temporary": 0, "exhaustion": 0 },
              "experience": { "current": 23000 },
              "inspiration": false,
              "currency": { "copper": 1, "silver": 2, "electrum": 0, "gold": 30, "platinum": 0 },
              "customCurrencies": [{ "id": "gem", "name": "Самоцвет", "amount": 2 }],
              "spellSlots": [{ "level": 1, "used": 1, "kind": "standard" }],
              "hitDice": [{ "die": 8, "current": 7, "max": 7 }, { "die": 10, "current": 1, "max": 1 }],
              "classResources": [
                { "id": "class:res:cleric:channel-divinity", "name": "Канал", "current": 2, "max": 2 },
                { "id": "feat:res:feat:lucky-phb:luck-points", "name": "Удача", "current": 3, "max": 3 }
              ],
              "inventory": [{ "url": "mace-phb", "quantity": 1 }]
            }
            """;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    /** Владелец пишет всё состояние; состав персонажа и прочие поля не меняются. */
    @Test
    void ownerWritesWholeStateAndKeepsTheRest() throws Exception {
        CharacterSheet sheet = sheet(user.getUuid());
        JsonNode before = sheet.getData().deepCopy();

        service.updateState(sheet.getId(), fullRequest(3));

        JsonNode data = sheet.getData();
        assertEquals(28, data.path("health").path("current").asInt());
        assertEquals(5, data.path("health").path("temporary").asInt());
        assertEquals(45, data.path("health").path("max").asInt());
        assertEquals(24000, data.path("experience").path("current").asInt());
        assertTrue(data.path("inspiration").asBoolean());
        assertEquals(12, data.path("currency").path("gold").asInt());
        assertEquals(before.path("customCurrencies"), data.path("customCurrencies"));
        assertEquals(2, data.path("spellSlots").size());
        assertEquals("pact", data.path("spellSlots").get(1).path("kind").asText());
        assertEquals(4, data.path("hitDice").get(0).path("current").asInt());
        assertEquals(1, data.path("hitDice").get(1).path("current").asInt());
        assertEquals(0, data.path("classResources").get(0).path("current").asInt());
        assertEquals(3, data.path("classResources").get(1).path("current").asInt());
        assertEquals(before.path("inventory"), data.path("inventory"));
        assertEquals(45, before.path("health").path("current").asInt(), "исходный документ не меняется");
    }

    /** Не присланные поля не меняются. */
    @Test
    void writesOnlySentFields() throws Exception {
        CharacterSheet sheet = sheet(user.getUuid());
        VttgCharacterSheetStateRequest request = new VttgCharacterSheetStateRequest();
        request.setVersion(3L);
        request.setInspiration(true);

        service.updateState(sheet.getId(), request);

        assertTrue(sheet.getData().path("inspiration").asBoolean());
        assertEquals(45, sheet.getData().path("health").path("current").asInt());
        assertEquals(1, sheet.getData().path("spellSlots").size());
    }

    /** Лист изменили после того, как модуль его прочитал, — 409, лист не пишется. */
    @Test
    void staleVersionIsConflict() throws Exception {
        CharacterSheet sheet = sheet(user.getUuid());

        ApiException error = assertThrows(ApiException.class,
                () -> service.updateState(sheet.getId(), fullRequest(2)));

        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(sheetRepository, never()).saveAndFlush(any());
    }

    /** Одобренный редактор пишет всё состояние, как владелец. */
    @Test
    void approvedEditorWritesState() throws Exception {
        CharacterSheet sheet = sheet(UUID.randomUUID());
        when(editorRepository.existsBySheetIdAndUserIdAndStatus(
                sheet.getId(), user.getUuid(), CharacterSheetEditorStatus.APPROVED)).thenReturn(true);

        service.updateState(sheet.getId(), fullRequest(3));

        assertEquals(28, sheet.getData().path("health").path("current").asInt());
    }

    /** Сохранивший лист по ссылке меняет только хиты; остальное — 403. */
    @Test
    void sharedSheetAcceptsOnlyHitPoints() throws Exception {
        CharacterSheet sheet = sheet(UUID.randomUUID());
        sheet.setShareToken(UUID.randomUUID());
        when(savedRepository.findByUserIdAndSheetId(user.getUuid(), sheet.getId()))
                .thenReturn(Optional.of(saved(sheet)));

        ApiException error = assertThrows(ApiException.class,
                () -> service.updateState(sheet.getId(), fullRequest(3)));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());

        VttgCharacterSheetStateRequest hitPointsOnly = new VttgCharacterSheetStateRequest();
        hitPointsOnly.setVersion(3L);
        hitPointsOnly.setHitPoints(new HitPoints(10, 0));
        service.updateState(sheet.getId(), hitPointsOnly);

        assertEquals(10, sheet.getData().path("health").path("current").asInt());
    }

    /** Чужой лист без доступа — 403, удалённый — 404. */
    @Test
    void rejectsStrangerAndDeletedSheets() throws Exception {
        CharacterSheet stranger = sheet(UUID.randomUUID());
        CharacterSheet deleted = sheet(user.getUuid());
        deleted.setDeleted(true);

        assertThrows(ApiException.class, () -> service.updateState(stranger.getId(), fullRequest(3)));
        assertThrows(EntityNotFoundException.class, () -> service.updateState(deleted.getId(), fullRequest(3)));
    }

    /** Без объектов хитов и опыта на листе они создаются. */
    @Test
    void createsMissingObjects() throws Exception {
        JsonNode data = objectMapper.readTree("{ \"name\": \"Пустой\" }");

        JsonNode result = VttgCharacterSheetStateService.withState(data, fullRequest(3));

        assertEquals(28, result.path("health").path("current").asInt());
        assertEquals(24000, result.path("experience").path("current").asInt());
        assertFalse(data.has("health"));
    }

    private VttgCharacterSheetStateRequest fullRequest(long version) {
        return new VttgCharacterSheetStateRequest(version, new HitPoints(28, 5), 24000, true,
                new Currency(0, 0, 0, 12, 1),
                List.of(new SpellSlot(1, 2, "standard"), new SpellSlot(2, 1, "pact")),
                List.of(new HitDie(8, 4), new HitDie(12, 9)),
                List.of(new ClassResource("class:res:cleric:channel-divinity", 0),
                        new ClassResource("unknown", 5)));
    }

    private CharacterSheet sheet(UUID ownerId) throws Exception {
        CharacterSheet sheet = new CharacterSheet();
        sheet.setId(UUID.randomUUID());
        sheet.setUserId(ownerId);
        sheet.setName("Марта");
        sheet.setData(objectMapper.readTree(SHEET_JSON));
        sheet.setVersion(3);
        sheet.setUpdatedAt(Instant.parse("2026-12-01T10:00:00Z"));
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));
        when(sheetRepository.saveAndFlush(sheet)).thenReturn(sheet);
        return sheet;
    }

    private SavedCharacterSheet saved(CharacterSheet sheet) {
        SavedCharacterSheet savedSheet = new SavedCharacterSheet();
        savedSheet.setUserId(user.getUuid());
        savedSheet.setSheetId(sheet.getId());
        savedSheet.setShareToken(sheet.getShareToken());
        savedSheet.setName(sheet.getName());
        return savedSheet;
    }

    private static User signedIn() {
        User user = new User();
        user.setUuid(UUID.randomUUID());
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
        return user;
    }
}
