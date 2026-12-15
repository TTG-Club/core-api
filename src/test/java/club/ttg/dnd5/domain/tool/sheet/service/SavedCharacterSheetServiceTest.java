package club.ttg.dnd5.domain.tool.sheet.service;

import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheet;
import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheetEditor;
import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheetEditorStatus;
import club.ttg.dnd5.domain.tool.sheet.model.SavedCharacterSheet;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetEditorRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.SavedCharacterSheetRepository;
import club.ttg.dnd5.domain.tool.sheet.rest.dto.SavedCharacterSheetListResponse;
import club.ttg.dnd5.domain.tool.sheet.rest.dto.SavedCharacterSheetResponse;
import club.ttg.dnd5.domain.user.model.User;
import club.ttg.dnd5.exception.ApiException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Сохранение чужих листов по ссылке: лимит, свой лист, повторное сохранение и потеря доступа.
 */
class SavedCharacterSheetServiceTest {

    private static final SheetLimits FREE_LIMITS = new SheetLimits(8, 16, 20, 20);
    private static final SheetLimits SUBSCRIBER_LIMITS = new SheetLimits(20, 40, 30, 30);

    private final SavedCharacterSheetRepository savedRepository = mock(SavedCharacterSheetRepository.class);
    private final CharacterSheetRepository sheetRepository = mock(CharacterSheetRepository.class);
    private final CharacterSheetEditorRepository editorRepository = mock(CharacterSheetEditorRepository.class);
    private final CharacterSheetLimits sheetLimits = mock(CharacterSheetLimits.class);
    private final SavedCharacterSheetService service =
            new SavedCharacterSheetService(savedRepository, sheetRepository, editorRepository, sheetLimits);

    @BeforeEach
    void withoutSubscriptionByDefault() {
        when(sheetLimits.forUser(any())).thenReturn(FREE_LIMITS);
        when(sheetLimits.subscriberLimits()).thenReturn(SUBSCRIBER_LIMITS);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void saveStoresForeignSheetByShareToken() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        when(sheetRepository.findByShareTokenAndDeletedFalse(sheet.getShareToken()))
                .thenReturn(Optional.of(sheet));
        when(savedRepository.findByUserIdAndSheetId(viewer, sheet.getId())).thenReturn(Optional.empty());
        when(savedRepository.countByUserId(viewer)).thenReturn(0L);
        when(savedRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

        SavedCharacterSheetResponse response = service.save(sheet.getShareToken().toString());

        assertEquals(sheet.getId(), response.getSheetId());
        assertEquals(sheet.getShareToken(), response.getShareToken());
        assertEquals(sheet.getName(), response.getName());
        assertTrue(response.isAvailable());
    }

    @Test
    void saveOfOwnSheetIsRejected() {
        UUID owner = authenticate();
        CharacterSheet sheet = sharedSheet();
        sheet.setUserId(owner);
        when(sheetRepository.findByShareTokenAndDeletedFalse(sheet.getShareToken()))
                .thenReturn(Optional.of(sheet));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.save(sheet.getShareToken().toString()));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(savedRepository, never()).saveAndFlush(any());
    }

    @Test
    void saveOfAlreadySavedSheetRefreshesTokenInsteadOfDuplicating() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        SavedCharacterSheet existing = new SavedCharacterSheet();
        existing.setId(UUID.randomUUID());
        existing.setUserId(viewer);
        existing.setSheetId(sheet.getId());
        existing.setShareToken(UUID.randomUUID());
        existing.setName("Старое имя");
        when(sheetRepository.findByShareTokenAndDeletedFalse(sheet.getShareToken()))
                .thenReturn(Optional.of(sheet));
        when(savedRepository.findByUserIdAndSheetId(viewer, sheet.getId())).thenReturn(Optional.of(existing));
        when(savedRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

        SavedCharacterSheetResponse response = service.save(sheet.getShareToken().toString());

        assertEquals(existing.getId(), response.getId());
        assertEquals(sheet.getShareToken(), existing.getShareToken());
        assertEquals(sheet.getName(), existing.getName());
        // Лимит проверяется только для новых записей: освежить уже сохранённый лист можно всегда
        verify(savedRepository, never()).countByUserId(any());
    }

    @Test
    void saveOverLimitIsRejected() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        when(sheetRepository.findByShareTokenAndDeletedFalse(sheet.getShareToken()))
                .thenReturn(Optional.of(sheet));
        when(savedRepository.findByUserIdAndSheetId(viewer, sheet.getId())).thenReturn(Optional.empty());
        when(savedRepository.countByUserId(viewer)).thenReturn(16L);

        ApiException exception = assertThrows(ApiException.class,
                () -> service.save(sheet.getShareToken().toString()));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(savedRepository, never()).saveAndFlush(any());
    }

    @Test
    void subscriberSavesBeyondBaseLimit() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        when(sheetLimits.forUser(any())).thenReturn(SUBSCRIBER_LIMITS);
        when(sheetRepository.findByShareTokenAndDeletedFalse(sheet.getShareToken()))
                .thenReturn(Optional.of(sheet));
        when(savedRepository.findByUserIdAndSheetId(viewer, sheet.getId())).thenReturn(Optional.empty());
        when(savedRepository.countByUserId(viewer)).thenReturn(16L);
        when(savedRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

        SavedCharacterSheetResponse response = service.save(sheet.getShareToken().toString());

        assertEquals(sheet.getId(), response.getSheetId());
        verify(savedRepository).saveAndFlush(any());
    }

    @Test
    void saveWithMalformedTokenIsNotFoundInsteadOfServerError() {
        authenticate();

        assertThrows(EntityNotFoundException.class, () -> service.save("не-похоже-на-uuid"));

        verify(sheetRepository, never()).findByShareTokenAndDeletedFalse(any());
    }

    @Test
    void findMineMarksRevokedAndDeletedSheetsUnavailable() {
        UUID viewer = authenticate();
        CharacterSheet revoked = sharedSheet();
        SavedCharacterSheet savedRevoked = savedRecord(viewer, revoked);
        // Владелец отозвал доступ: токен листа обнулился, а сохранённый остался
        revoked.setShareToken(null);
        CharacterSheet alive = sharedSheet();
        SavedCharacterSheet savedAlive = savedRecord(viewer, alive);
        when(savedRepository.findAllByUserIdOrderByCreatedAtDesc(viewer))
                .thenReturn(List.of(savedRevoked, savedAlive));
        when(sheetRepository.findAllById(any())).thenReturn(List.of(revoked, alive));

        SavedCharacterSheetListResponse response = service.findMine();

        assertEquals(16, response.getLimit());
        // Лимит подписчика выше выданного — клиент покажет подсказку про подписку
        assertEquals(40, response.getSubscriberLimit());
        assertEquals(2, response.getCount());
        SavedCharacterSheetResponse first = response.getSheets().getFirst();
        assertFalse(first.isAvailable());
        assertNull(first.getData());
        // Название недоступного листа берётся из снимка — живое взять неоткуда
        assertEquals(savedRevoked.getName(), first.getName());
        assertTrue(response.getSheets().get(1).isAvailable());
    }

    @Test
    void updateHitPointsWritesOnlyCurrentValue() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        health(sheet, 27, 38);
        SavedCharacterSheet saved = savedRecord(viewer, sheet);
        when(savedRepository.findByIdAndUserId(saved.getId(), viewer)).thenReturn(Optional.of(saved));
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));

        service.updateHitPoints(saved.getId(), 12, null);

        JsonNode health = sheet.getData().get("health");
        assertEquals(12, health.get("current").asInt());
        // Максимум считает сам лист — трекер его не двигает
        assertEquals(38, health.get("max").asInt());
        assertEquals("Гимли", sheet.getData().get("name").asText());
        verify(sheetRepository).save(sheet);
    }

    @Test
    void updateHitPointsWritesTemporaryWithoutClamping() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        health(sheet, 27, 38);
        SavedCharacterSheet saved = savedRecord(viewer, sheet);
        when(savedRepository.findByIdAndUserId(saved.getId(), viewer)).thenReturn(Optional.of(saved));
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));

        // Временные хиты максимумом не ограничены
        service.updateHitPoints(saved.getId(), 17, 50);

        JsonNode health = sheet.getData().get("health");
        assertEquals(17, health.get("current").asInt());
        assertEquals(50, health.get("temporary").asInt());
        assertEquals(38, health.get("max").asInt());
        verify(sheetRepository).save(sheet);
    }

    @Test
    void updateHitPointsWithZeroTemporaryClearsIt() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        health(sheet, 27, 38);
        ((ObjectNode) sheet.getData().get("health")).put("temporary", 8);
        SavedCharacterSheet saved = savedRecord(viewer, sheet);
        when(savedRepository.findByIdAndUserId(saved.getId(), viewer)).thenReturn(Optional.of(saved));
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));

        service.updateHitPoints(saved.getId(), 27, 0);

        assertEquals(0, sheet.getData().get("health").get("temporary").asInt());
    }

    @Test
    void updateHitPointsWithoutTemporaryKeepsIt() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        health(sheet, 27, 38);
        ((ObjectNode) sheet.getData().get("health")).put("temporary", 8);
        SavedCharacterSheet saved = savedRecord(viewer, sheet);
        when(savedRepository.findByIdAndUserId(saved.getId(), viewer)).thenReturn(Optional.of(saved));
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));

        // Старый клиент шлёт только current — временные хиты листа остаются как были
        service.updateHitPoints(saved.getId(), 12, null);

        JsonNode health = sheet.getData().get("health");
        assertEquals(12, health.get("current").asInt());
        assertEquals(8, health.get("temporary").asInt());
    }

    @Test
    void updateHitPointsDoesNotClampToRecordedMaximum() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        // Записано 22, но с амулетом здоровья лист показывает больше — итоговый максимум считает фронт
        health(sheet, 10, 22);
        SavedCharacterSheet saved = savedRecord(viewer, sheet);
        when(savedRepository.findByIdAndUserId(saved.getId(), viewer)).thenReturn(Optional.of(saved));
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));

        service.updateHitPoints(saved.getId(), 38, null);

        JsonNode health = sheet.getData().get("health");
        assertEquals(38, health.get("current").asInt());
        assertEquals(22, health.get("max").asInt());
    }

    @Test
    void updateHitPointsOfRevokedLinkIsNotFound() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        health(sheet, 27, 38);
        SavedCharacterSheet saved = savedRecord(viewer, sheet);
        // Владелец отозвал доступ и выдал ссылку заново: прежний зритель хиты уже не правит
        sheet.setShareToken(UUID.randomUUID());
        when(savedRepository.findByIdAndUserId(saved.getId(), viewer)).thenReturn(Optional.of(saved));
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));

        assertThrows(EntityNotFoundException.class,
                () -> service.updateHitPoints(saved.getId(), 12, null));

        verify(sheetRepository, never()).save(any());
    }

    @Test
    void updateHitPointsOfForeignRecordIsNotFound() {
        UUID viewer = authenticate();
        UUID savedId = UUID.randomUUID();
        when(savedRepository.findByIdAndUserId(savedId, viewer)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.updateHitPoints(savedId, 12, null));

        verify(sheetRepository, never()).save(any());
    }

    @Test
    void updateHitPointsOfSheetWithoutHealthIsRejected() {
        UUID viewer = authenticate();
        CharacterSheet sheet = sharedSheet();
        SavedCharacterSheet saved = savedRecord(viewer, sheet);
        when(savedRepository.findByIdAndUserId(saved.getId(), viewer)).thenReturn(Optional.of(saved));
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));

        ApiException exception = assertThrows(ApiException.class,
                () -> service.updateHitPoints(saved.getId(), 12, null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(sheetRepository, never()).save(any());
    }

    @Test
    void deleteOfForeignRecordIsNotFound() {
        UUID viewer = authenticate();
        UUID savedId = UUID.randomUUID();
        when(savedRepository.findByIdAndUserId(savedId, viewer)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.delete(savedId));

        verify(savedRepository, never()).delete(any());
    }

    @Test
    void deleteDropsPendingOrApprovedEditRight() {
        UUID user = authenticate();
        CharacterSheet sheet = sharedSheet();
        SavedCharacterSheet saved = savedRecord(user, sheet);
        CharacterSheetEditor editor = editRight(sheet, user, CharacterSheetEditorStatus.APPROVED);
        when(savedRepository.findByIdAndUserId(saved.getId(), user)).thenReturn(Optional.of(saved));
        when(editorRepository.findBySheetIdAndUserId(sheet.getId(), user)).thenReturn(Optional.of(editor));

        service.delete(saved.getId());

        verify(editorRepository).delete(editor);
        verify(savedRepository).delete(saved);
    }

    @Test
    void deleteKeepsDeclineSoCooldownCannotBeBypassed() {
        UUID user = authenticate();
        CharacterSheet sheet = sharedSheet();
        SavedCharacterSheet saved = savedRecord(user, sheet);
        CharacterSheetEditor editor = editRight(sheet, user, CharacterSheetEditorStatus.DECLINED);
        when(savedRepository.findByIdAndUserId(saved.getId(), user)).thenReturn(Optional.of(saved));
        when(editorRepository.findBySheetIdAndUserId(sheet.getId(), user)).thenReturn(Optional.of(editor));

        service.delete(saved.getId());

        // Иначе «удалить и сохранить заново» обходило бы паузу до повторного запроса
        verify(editorRepository, never()).delete(any());
    }

    @Test
    void findMineReportsEditStatus() {
        UUID user = authenticate();
        CharacterSheet sheet = sharedSheet();
        SavedCharacterSheet saved = savedRecord(user, sheet);
        when(savedRepository.findAllByUserIdOrderByCreatedAtDesc(user)).thenReturn(List.of(saved));
        when(sheetRepository.findAllById(List.of(sheet.getId()))).thenReturn(List.of(sheet));
        when(editorRepository.findAllByUserIdAndSheetIdIn(user, List.of(sheet.getId())))
                .thenReturn(List.of(editRight(sheet, user, CharacterSheetEditorStatus.PENDING)));

        SavedCharacterSheetListResponse response = service.findMine();

        assertEquals(CharacterSheetEditorStatus.PENDING, response.getSheets().getFirst().getEditStatus());
    }

    private static CharacterSheetEditor editRight(CharacterSheet sheet, UUID userId,
                                                  CharacterSheetEditorStatus status) {
        CharacterSheetEditor editor = new CharacterSheetEditor();
        editor.setId(UUID.randomUUID());
        editor.setSheetId(sheet.getId());
        editor.setUserId(userId);
        editor.setStatus(status);
        return editor;
    }

    private static CharacterSheet sharedSheet() {
        CharacterSheet sheet = new CharacterSheet();
        sheet.setId(UUID.randomUUID());
        sheet.setUserId(UUID.randomUUID());
        sheet.setName("Гимли");
        sheet.setData(JsonNodeFactory.instance.objectNode().put("name", "Гимли"));
        sheet.setShareToken(UUID.randomUUID());
        return sheet;
    }

    /**
     * Дописывает в документ блок хитов — тот единственный, что правит мастер боя.
     */
    private static void health(CharacterSheet sheet, int current, int max) {
        ((ObjectNode) sheet.getData()).set("health", JsonNodeFactory.instance.objectNode()
                .put("current", current)
                .put("max", max)
                .put("temporary", 0));
    }

    private static SavedCharacterSheet savedRecord(UUID userId, CharacterSheet sheet) {
        SavedCharacterSheet saved = new SavedCharacterSheet();
        saved.setId(UUID.randomUUID());
        saved.setUserId(userId);
        saved.setSheetId(sheet.getId());
        saved.setShareToken(sheet.getShareToken());
        saved.setName(sheet.getName());
        return saved;
    }

    private static UUID authenticate() {
        User user = new User();
        user.setUuid(UUID.randomUUID());
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
        return user.getUuid();
    }
}
