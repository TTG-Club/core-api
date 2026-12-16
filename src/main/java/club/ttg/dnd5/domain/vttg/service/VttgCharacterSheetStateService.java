package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheet;
import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheetEditorStatus;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetEditorRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.SavedCharacterSheetRepository;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateRequest;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateResponse;
import club.ttg.dnd5.exception.ApiException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import club.ttg.dnd5.security.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Обратная отправка из VTTG: модуль импорта пишет на лист состояние персонажа после игры.
 *
 * <p>Меняется только состояние — хиты, опыт, вдохновение, монеты, потраченные ячейки, кости хитов
 * и заряды ресурсов. Состав персонажа (предметы, заклинания, черты, уровни) этим путём не
 * меняется: на листе это ссылки на каталог, а в VTTG — записи системы, и обратно их однозначно не
 * сопоставить. Остальной документ сервер не разбирает и не трогает.</p>
 *
 * <p>Право то же, что у правки листа на сайте: владелец и одобренный редактор. Тот, кто сохранил
 * лист по ссылке, меняет только хиты — как мастер боя в трекере инициативы на сайте. Версия
 * проверяется, как у редактора: лист, изменённый после того, как модуль его прочитал, — 409.</p>
 */
@Service
@RequiredArgsConstructor
public class VttgCharacterSheetStateService {
    static final String VERSION_CONFLICT_MESSAGE =
            "Лист персонажа изменили на сайте — загрузите его заново и сравните ещё раз";
    static final String SHARED_HIT_POINTS_ONLY_MESSAGE =
            "Лист прислан вам ссылкой: с него можно менять только хиты";

    private static final String HEALTH_FIELD = "health";
    private static final String EXPERIENCE_FIELD = "experience";
    private static final String CURRENCY_FIELD = "currency";
    private static final String CURRENT_FIELD = "current";
    private static final String ID_FIELD = "id";
    private static final String DIE_FIELD = "die";

    private final CharacterSheetRepository sheetRepository;
    private final CharacterSheetEditorRepository editorRepository;
    private final SavedCharacterSheetRepository savedRepository;

    /**
     * Пишет состояние персонажа на лист.
     *
     * @param sheetId id листа
     * @param request состояние; не присланные поля не меняются
     * @return версия листа после записи
     */
    @Transactional
    public VttgCharacterSheetStateResponse updateState(UUID sheetId, VttgCharacterSheetStateRequest request) {
        UUID userId = SecurityUtils.getUser().getUuid();
        CharacterSheet sheet = sheetRepository.findById(sheetId)
                .filter(found -> !found.isDeleted())
                .orElseThrow(() -> new EntityNotFoundException(
                        String.format("Лист персонажа с id %s не существует", sheetId)));

        if (!canEdit(sheet, userId)) {
            if (!isSavedByLiveLink(sheet, userId)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Доступ к листу персонажа запрещен");
            }
            if (request.touchesMoreThanHitPoints()) {
                throw new ApiException(HttpStatus.FORBIDDEN, SHARED_HIT_POINTS_ONLY_MESSAGE);
            }
        }
        if (request.getVersion() != sheet.getVersion()) {
            throw new ApiException(HttpStatus.CONFLICT, VERSION_CONFLICT_MESSAGE);
        }

        sheet.setData(withState(sheet.getData(), request));
        // Флаш сразу: версию увеличивает Hibernate при UPDATE, а модулю нужна новая.
        CharacterSheet saved = sheetRepository.saveAndFlush(sheet);
        return new VttgCharacterSheetStateResponse(saved.getVersion(), saved.getUpdatedAt());
    }

    private boolean canEdit(CharacterSheet sheet, UUID userId) {
        return sheet.getUserId().equals(userId)
                || editorRepository.existsBySheetIdAndUserIdAndStatus(
                        sheet.getId(), userId, CharacterSheetEditorStatus.APPROVED);
    }

    private boolean isSavedByLiveLink(CharacterSheet sheet, UUID userId) {
        return savedRepository.findByUserIdAndSheetId(userId, sheet.getId())
                .filter(savedSheet -> VttgCharacterSheetService.isLive(savedSheet, sheet))
                .isPresent();
    }

    /**
     * Копия документа с новым состоянием. Именно копия: {@link JsonNode} изменяемый, и правка «на
     * месте» осталась бы для грязной проверки Hibernate тем же значением.
     */
    static JsonNode withState(JsonNode data, VttgCharacterSheetStateRequest request) {
        if (!(data.deepCopy() instanceof ObjectNode document)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Документ листа персонажа повреждён");
        }

        if (request.getHitPoints() != null) {
            ObjectNode health = objectField(document, HEALTH_FIELD);
            health.put(CURRENT_FIELD, request.getHitPoints().getCurrent());
            health.put("temporary", request.getHitPoints().getTemporary());
        }
        if (request.getExperience() != null) {
            objectField(document, EXPERIENCE_FIELD).put(CURRENT_FIELD, request.getExperience());
        }
        if (request.getInspiration() != null) {
            document.put("inspiration", request.getInspiration());
        }
        if (request.getCurrency() != null) {
            VttgCharacterSheetStateRequest.Currency coins = request.getCurrency();
            ObjectNode currency = objectField(document, CURRENCY_FIELD);
            currency.put("copper", coins.getCopper());
            currency.put("silver", coins.getSilver());
            currency.put("electrum", coins.getElectrum());
            currency.put("gold", coins.getGold());
            currency.put("platinum", coins.getPlatinum());
        }
        if (request.getSpellSlots() != null) {
            ArrayNode slots = document.putArray("spellSlots");
            request.getSpellSlots().forEach(slot -> slots.addObject()
                    .put("level", slot.getLevel())
                    .put("used", slot.getUsed())
                    .put("kind", slot.getKind()));
        }
        if (request.getHitDice() != null) {
            Map<Integer, Integer> remaining = request.getHitDice().stream().collect(Collectors.toMap(
                    VttgCharacterSheetStateRequest.HitDie::getDie,
                    VttgCharacterSheetStateRequest.HitDie::getCurrent, (first, second) -> second));
            updateEntries(document.path("hitDice"), entry -> entry.path(DIE_FIELD).isInt()
                    ? remaining.get(entry.path(DIE_FIELD).asInt()) : null);
        }
        if (request.getClassResources() != null) {
            Map<String, Integer> charges = request.getClassResources().stream().collect(Collectors.toMap(
                    VttgCharacterSheetStateRequest.ClassResource::getId,
                    VttgCharacterSheetStateRequest.ClassResource::getCurrent, (first, second) -> second));
            updateEntries(document.path("classResources"), entry -> entry.path(ID_FIELD).isTextual()
                    ? charges.get(entry.path(ID_FIELD).asText()) : null);
        }
        return document;
    }

    /** Пишет {@code current} записям списка, для которых нашлось значение; остальные не трогает. */
    private static void updateEntries(JsonNode list, Function<JsonNode, Integer> valueOf) {
        if (!list.isArray()) {
            return;
        }
        for (JsonNode entry : list) {
            Integer value = valueOf.apply(entry);
            if (value != null && entry instanceof ObjectNode object) {
                object.put(CURRENT_FIELD, value);
            }
        }
    }

    /** Объект-поле документа; нет его или там не объект — создаётся пустой. */
    private static ObjectNode objectField(ObjectNode parent, String name) {
        if (parent.get(name) instanceof ObjectNode existing) {
            return existing;
        }
        ObjectNode created = JsonNodeFactory.instance.objectNode();
        parent.set(name, created);
        return created;
    }
}
