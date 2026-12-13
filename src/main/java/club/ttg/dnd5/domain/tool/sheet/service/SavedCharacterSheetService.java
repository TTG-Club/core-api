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
import club.ttg.dnd5.security.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Nullable;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Чужие листы персонажей, сохранённые по ссылке «поделиться»: список, сохранение и удаление.
 * Хранится только ссылка — документ остаётся у владельца листа, а сохранивший видит его на чтение
 * той же публичной ручкой. Своей копией листа заведует {@link CharacterSheetService}.
 */
@RequiredArgsConstructor
@Service
public class SavedCharacterSheetService {

    private static final String NOT_FOUND_MESSAGE = "Сохранённый лист персонажа не найден";
    private static final String HEALTH_MISSING_MESSAGE = "В листе персонажа нет блока хитов";
    private static final String HEALTH_FIELD = "health";
    private static final String CURRENT_FIELD = "current";
    private static final String TEMPORARY_FIELD = "temporary";

    private final SavedCharacterSheetRepository savedRepository;
    private final CharacterSheetRepository sheetRepository;
    private final CharacterSheetEditorRepository editorRepository;
    private final CharacterSheetLimits sheetLimits;

    /**
     * Сохранённые ссылки пользователя, новые первее, с лимитом и числом записей (для «N из M»
     * на клиенте). Листы догружаются одним запросом: у доступных отдаётся живое название и документ,
     * у остальных — снимок названия и {@code data = null}.
     */
    public SavedCharacterSheetListResponse findMine() {
        User user = SecurityUtils.getUser();
        List<SavedCharacterSheet> saved = savedRepository.findAllByUserIdOrderByCreatedAtDesc(user.getUuid());
        List<UUID> sheetIds = saved.stream().map(SavedCharacterSheet::getSheetId).toList();
        Map<UUID, CharacterSheet> sheets = sheetRepository
                .findAllById(sheetIds)
                .stream()
                .collect(Collectors.toMap(CharacterSheet::getId, Function.identity()));
        Map<UUID, CharacterSheetEditorStatus> editStatuses = sheetIds.isEmpty()
                ? Map.of()
                : editorRepository.findAllByUserIdAndSheetIdIn(user.getUuid(), sheetIds).stream()
                        .collect(Collectors.toMap(CharacterSheetEditor::getSheetId, CharacterSheetEditor::getStatus));
        List<SavedCharacterSheetResponse> responses = saved.stream()
                .map(savedSheet -> toResponse(savedSheet, sheets.get(savedSheet.getSheetId()),
                        editStatuses.get(savedSheet.getSheetId())))
                .toList();
        return new SavedCharacterSheetListResponse(sheetLimits.forUser(user).savedSheets(),
                sheetLimits.subscriberLimits().savedSheets(), responses.size(), responses);
    }

    /**
     * Сохраняет чужой лист по токену ссылки. Неизвестный, отозванный или битый токен — 404, как и
     * при просмотре по ссылке. Свой лист сохранять незачем: он и так в списке. Повторное сохранение
     * того же листа не плодит записей — у существующей обновляются токен и название, поэтому
     * присланная заново ссылка просто «оживляет» карточку.
     */
    @Transactional
    public SavedCharacterSheetResponse save(String shareToken) {
        User user = SecurityUtils.getUser();
        UUID token = CharacterSheetService.parseShareToken(shareToken);
        CharacterSheet sheet = sheetRepository.findByShareTokenAndDeletedFalse(token)
                .orElseThrow(() -> new EntityNotFoundException(CharacterSheetService.SHARED_NOT_FOUND_MESSAGE));
        if (sheet.getUserId().equals(user.getUuid())) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Это ваш лист персонажа — он уже есть в списке ваших персонажей");
        }
        SavedCharacterSheet savedSheet = savedRepository.findByUserIdAndSheetId(user.getUuid(), sheet.getId())
                .orElseGet(() -> newSavedSheet(user, sheet));
        savedSheet.setShareToken(token);
        savedSheet.setName(sheet.getName());
        // Флаш сразу: id новой записи генерируется при INSERT, без него в ответе был бы null,
        // а клиент по нему сразу убирает запись из списка.
        CharacterSheetEditorStatus editStatus = editorRepository
                .findBySheetIdAndUserId(sheet.getId(), user.getUuid())
                .map(CharacterSheetEditor::getStatus)
                .orElse(null);
        return toResponse(savedRepository.saveAndFlush(savedSheet), sheet, editStatus);
    }

    /**
     * Текущие и временные хиты чужого листа. Правит их мастер боя: урон, лечение и временные хиты
     * он отмечает в трекере инициативы, и лист игрока должен их видеть. Меняются ровно
     * {@code health.current} и {@code health.temporary} (последний — только если прислан; {@code 0}
     * снимает временные хиты) — максимум лист считает сам, а остального документа правка не касается:
     * он принадлежит владельцу листа.
     * <p>
     * Право на запись даёт сохранённая ссылка, а не сам токен: запись в {@code saved} привязана к
     * пользователю, поэтому хиты правит тот, кому лист прислали, а не любой, кто увидел ссылку.
     * Отозванная ссылка или удалённый лист — 404, как и при просмотре.
     */
    @Transactional
    public void updateHitPoints(UUID savedId, int current, @Nullable Integer temporary) {
        User user = SecurityUtils.getUser();
        SavedCharacterSheet savedSheet = savedRepository.findByIdAndUserId(savedId, user.getUuid())
                .orElseThrow(() -> new EntityNotFoundException(NOT_FOUND_MESSAGE));
        CharacterSheet sheet = sheetRepository.findById(savedSheet.getSheetId())
                .filter(found -> !found.isDeleted() && savedSheet.getShareToken().equals(found.getShareToken()))
                .orElseThrow(() -> new EntityNotFoundException(CharacterSheetService.SHARED_NOT_FOUND_MESSAGE));
        sheet.setData(withHitPoints(sheet.getData(), current, temporary));
        sheetRepository.save(sheet);
    }

    /**
     * Копия документа с новыми текущими (и, если прислано, временными) хитами. Именно копия:
     * {@link JsonNode} изменяемый, и правка «на месте» осталась бы для грязной проверки Hibernate
     * тем же значением. Текущие хиты зажимаются только снизу: записанный {@code health.max} — не
     * итоговый максимум листа (тот считает фронт с Телосложением под эффектами и прибавками
     * предметов), и обрезка по нему отнимала бы хиты, которые лист показывает. Сверху значение
     * ограничивает максимум участника в трекере, взятый из того же итогового расчёта.
     * Временные хиты максимумом не зажимаются: по правилам они ему не подчиняются.
     * Формат документа сервер по-прежнему не разбирает: читаются только хиты, которые он и пишет.
     */
    private static JsonNode withHitPoints(JsonNode data, int current, @Nullable Integer temporary) {
        JsonNode document = data.deepCopy();
        if (!(document instanceof ObjectNode sheetDocument)
                || !(sheetDocument.get(HEALTH_FIELD) instanceof ObjectNode health)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, HEALTH_MISSING_MESSAGE);
        }
        health.put(CURRENT_FIELD, Math.max(0, current));
        if (temporary != null) {
            health.put(TEMPORARY_FIELD, Math.max(0, temporary));
        }
        return sheetDocument;
    }

    /**
     * Убирает сохранённую ссылку. Чужая запись, как и несуществующая, — 404.
     * <p>
     * Ждущий запрос и право на редактирование уходят вместе со ссылкой: запросить их можно только
     * из сохранённого листа, и без него они висели бы у владельца без хозяина. Отказ остаётся —
     * иначе пересохранение листа обходило бы паузу до повторного запроса.
     */
    @Transactional
    public void delete(UUID savedId) {
        User user = SecurityUtils.getUser();
        SavedCharacterSheet savedSheet = savedRepository.findByIdAndUserId(savedId, user.getUuid())
                .orElseThrow(() -> new EntityNotFoundException(NOT_FOUND_MESSAGE));
        editorRepository.findBySheetIdAndUserId(savedSheet.getSheetId(), user.getUuid())
                .filter(editor -> editor.getStatus() != CharacterSheetEditorStatus.DECLINED)
                .ifPresent(editorRepository::delete);
        savedRepository.delete(savedSheet);
    }

    private void validateLimit(User user) {
        int limit = sheetLimits.forUser(user).savedSheets();
        if (savedRepository.countByUserId(user.getUuid()) >= limit) {
            throw new ApiException(HttpStatus.BAD_REQUEST, String.format(
                    "Достигнут лимит сохранённых листов: %d. Уберите один из сохранённых", limit));
        }
    }

    /**
     * Заготовка новой записи. Лимит проверяется здесь, а не в начале сохранения: освежить уже
     * сохранённый лист новой ссылкой можно и при исчерпанном лимите — записей от этого не прибавится.
     */
    private SavedCharacterSheet newSavedSheet(User user, CharacterSheet sheet) {
        validateLimit(user);
        SavedCharacterSheet savedSheet = new SavedCharacterSheet();
        savedSheet.setUserId(user.getUuid());
        savedSheet.setSheetId(sheet.getId());
        return savedSheet;
    }

    /**
     * Доступность записи: лист есть, не удалён и открыт по тому же токену. Совпадение токена
     * обязательно — отзыв доступа владельцем должен гасить сохранённую ссылку, иначе выпущенная
     * позже ссылка для кого-то другого молча вернула бы доступ прежнему зрителю.
     */
    private SavedCharacterSheetResponse toResponse(SavedCharacterSheet savedSheet, CharacterSheet sheet,
                                                   CharacterSheetEditorStatus editStatus) {
        boolean available = sheet != null
                && !sheet.isDeleted()
                && savedSheet.getShareToken().equals(sheet.getShareToken());
        return new SavedCharacterSheetResponse(
                savedSheet.getId(),
                savedSheet.getSheetId(),
                savedSheet.getShareToken(),
                available ? sheet.getName() : savedSheet.getName(),
                available ? sheet.getData() : null,
                available,
                editStatus);
    }
}
