package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheet;
import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheetEditor;
import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheetEditorStatus;
import club.ttg.dnd5.domain.tool.sheet.model.SavedCharacterSheet;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetEditorRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.SavedCharacterSheetRepository;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheet;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetSummary;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetSummary.Access;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgInventoryItem;
import club.ttg.dnd5.exception.ApiException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import club.ttg.dnd5.security.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Листы персонажа для модуля импорта в VTTG: модуль сам берёт лист с сайта, а не из JSON-файла.
 *
 * <p>Лист знает заклинания и предметы только ссылками; чтобы модуль не искал их в компендиуме
 * мира, ответ несёт их целиком, в форме компендиума VTTG ({@link VttgSpellLookupService},
 * {@link VttgItemLookupService}).</p>
 *
 * <p>Подписка проверяется здесь, на сервере. Без неё у контента вне SRD механика и активные
 * эффекты не отдаются — ни в записях, ни в самом документе: лист хранит снимок эффектов и
 * числовые бонусы каталожных предметов, и они вырезаются у предметов вне SRD. Экспорт листа в
 * JSON на сайте от этого не меняется — обрезка живёт только в ответе для VTTG.</p>
 *
 * <p>Брать можно не только свои листы: игроки присылают мастеру листы ссылкой «поделиться», он
 * сохраняет их на сайте и импортирует в мир сам. Поэтому доступ шире, чем у редактора листа:
 * свой лист, лист с правом редактирования и лист, сохранённый по живой ссылке. Живая — та, токен
 * которой совпадает с текущим токеном листа: отзыв ссылки владельцем закрывает и импорт.</p>
 */
@Service
@RequiredArgsConstructor
public class VttgCharacterSheetService {
    /** Приставка ссылок своего контента листа: его поля и так лежат в документе. */
    static final String CUSTOM_URL_PREFIX = "custom:";

    /** Категория магического предмета в инвентаре листа. */
    static final String MAGIC_ITEM_CATEGORY = "MAGIC_ITEM";

    /** Поля предмета инвентаря, которые несут механику каталожного предмета. */
    static final List<String> INVENTORY_MECHANICS_FIELDS = List.of("activeEffects", "bonuses");

    private final CharacterSheetRepository sheetRepository;
    private final CharacterSheetEditorRepository editorRepository;
    private final SavedCharacterSheetRepository savedRepository;
    private final VttgSpellLookupService spellLookupService;
    private final VttgItemLookupService itemLookupService;
    private final ObjectMapper objectMapper;

    /**
     * Адрес сайта: портрет листа лежит на нём относительным путём ({@code /s3/...}), а VTTG
     * открывает его со своего адреса и должен получить полную ссылку.
     */
    @Value("${app.url:https://ttg.club}")
    String appUrl = "https://ttg.club";

    /**
     * Листы, которые пользователь может импортировать: сначала свои, новые первыми, затем чужие в
     * порядке сохранения (новые первыми). Чужой лист в списке, пока он не удалён и ссылка, по
     * которой его сохранили, не отозвана.
     */
    @Transactional(readOnly = true)
    public List<VttgCharacterSheetSummary> findMine() {
        UUID userId = SecurityUtils.getUser().getUuid();
        Stream<VttgCharacterSheetSummary> own = sheetRepository
                .findAllByUserIdAndDeletedFalseOrderByCreatedAtDesc(userId).stream()
                .map(sheet -> toSummary(sheet, Access.OWNER));
        return Stream.concat(own, findShared(userId)).toList();
    }

    /**
     * Чужие листы, сохранённые пользователем по живой ссылке. Листы и права догружаются одним
     * запросом каждое — список не должен ходить в базу по разу на лист.
     */
    private Stream<VttgCharacterSheetSummary> findShared(UUID userId) {
        List<SavedCharacterSheet> saved = savedRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
        if (saved.isEmpty()) {
            return Stream.empty();
        }
        List<UUID> sheetIds = saved.stream().map(SavedCharacterSheet::getSheetId).toList();
        Map<UUID, CharacterSheet> sheets = sheetRepository.findAllById(sheetIds).stream()
                .collect(Collectors.toMap(CharacterSheet::getId, Function.identity()));
        Set<UUID> editable = editorRepository.findAllByUserIdAndSheetIdIn(userId, sheetIds).stream()
                .filter(editor -> editor.getStatus() == CharacterSheetEditorStatus.APPROVED)
                .map(CharacterSheetEditor::getSheetId)
                .collect(Collectors.toSet());
        return saved.stream()
                .map(savedSheet -> {
                    CharacterSheet sheet = sheets.get(savedSheet.getSheetId());
                    return isLive(savedSheet, sheet) ? sheet : null;
                })
                .filter(Objects::nonNull)
                .map(sheet -> toSummary(sheet,
                        editable.contains(sheet.getId()) ? Access.EDITOR : Access.SHARED));
    }

    /**
     * Лист для импорта: свой, с правом редактирования или сохранённый по живой ссылке.
     *
     * @param sheetId    id листа
     * @param automation объём автоматизации пользователя
     */
    @Transactional(readOnly = true)
    public VttgCharacterSheet findById(UUID sheetId, VttgAutomation automation) {
        CharacterSheet sheet = findReadable(sheetId, SecurityUtils.getUser().getUuid());
        JsonNode data = sheet.getData();

        List<Object> spells = spellLookupService.findByUrls(spellUrls(data), automation);
        List<VttgInventoryItem> items = itemLookupService.findByUrls(
                inventoryUrls(data, false), inventoryUrls(data, true), automation);
        boolean full = automation == VttgAutomation.FULL;

        JsonNode document = full ? data : withoutNonSrdItemMechanics(data, items);

        return new VttgCharacterSheet(sheet.getId(), sheet.getName(), sheet.getVersion(),
                sheet.getUpdatedAt(), full, withAbsoluteAvatar(document), spells, items);
    }

    /**
     * Активный лист, который пользователь может импортировать. Удалённый или несуществующий — 404,
     * чужой без доступа — 403, как у листов на сайте.
     */
    private CharacterSheet findReadable(UUID sheetId, UUID userId) {
        CharacterSheet sheet = sheetRepository.findById(sheetId)
                .filter(found -> !found.isDeleted())
                .orElseThrow(() -> new EntityNotFoundException(
                        String.format("Лист персонажа с id %s не существует", sheetId)));
        boolean readable = sheet.getUserId().equals(userId)
                || editorRepository.existsBySheetIdAndUserIdAndStatus(
                        sheetId, userId, CharacterSheetEditorStatus.APPROVED)
                || savedRepository.findByUserIdAndSheetId(userId, sheetId)
                        .filter(savedSheet -> isLive(savedSheet, sheet))
                        .isPresent();
        if (!readable) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Доступ к листу персонажа запрещен");
        }
        return sheet;
    }

    /**
     * Открыт ли лист по сохранённой ссылке: не удалён, и токен не отозван и не перевыпущен — то же
     * правило, что у списка сохранённых листов на сайте.
     */
    static boolean isLive(SavedCharacterSheet savedSheet, CharacterSheet sheet) {
        return sheet != null
                && !sheet.isDeleted()
                && savedSheet.getShareToken().equals(sheet.getShareToken());
    }

    private VttgCharacterSheetSummary toSummary(CharacterSheet sheet, Access access) {
        JsonNode data = sheet.getData();
        JsonNode level = data.path("level");
        List<VttgCharacterSheetSummary.ClassLevel> classes = Stream.concat(
                        Stream.of(data.path("characterClass")), stream(data.path("additionalClasses")))
                .filter(JsonNode::isObject)
                .map(entry -> new VttgCharacterSheetSummary.ClassLevel(
                        text(entry.path("name")), text(entry.path("subclassName")),
                        entry.path("level").asInt(0)))
                .filter(entry -> entry.name() != null)
                .toList();
        String avatarUrl = absoluteAvatarUrl(text(data.path("avatarUrl")));

        return new VttgCharacterSheetSummary(sheet.getId(), sheet.getName(),
                level.isNumber() ? level.asInt() : null, text(data.path("species").path("name")),
                classes,
                // Встроенная картинка (data:) весит сотни килобайт — в списке ей не место.
                avatarUrl != null && avatarUrl.startsWith("http") ? avatarUrl : null,
                sheet.getVersion(), sheet.getUpdatedAt(), access);
    }

    /**
     * Полная ссылка на портрет листа. Путь сайта ({@code /s3/...}) дополняется адресом сайта,
     * полная ссылка и встроенная картинка ({@code data:}) остаются как есть, всё прочее
     * (пустое значение, путь без ведущей косой черты) — {@code null}: открыть его не с чего.
     */
    String absoluteAvatarUrl(String avatarUrl) {
        if (avatarUrl == null || avatarUrl.isBlank()) {
            return null;
        }
        if (avatarUrl.startsWith("http://") || avatarUrl.startsWith("https://")
                || avatarUrl.startsWith("data:")) {
            return avatarUrl;
        }
        if (avatarUrl.startsWith("/") && !avatarUrl.startsWith("//")) {
            String site = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
            return site + avatarUrl;
        }
        return null;
    }

    /**
     * Документ листа с полной ссылкой на портрет. Если ссылка уже полная, отдаётся тот же
     * документ; иначе — копия, исходный документ не меняется.
     */
    JsonNode withAbsoluteAvatar(JsonNode data) {
        String avatarUrl = text(data.path("avatarUrl"));
        String absolute = absoluteAvatarUrl(avatarUrl);
        if (Objects.equals(avatarUrl, absolute) || !(data instanceof ObjectNode)) {
            return data;
        }
        ObjectNode copy = (ObjectNode) data.deepCopy();
        if (absolute == null) {
            copy.putNull("avatarUrl");
        } else {
            copy.put("avatarUrl", absolute);
        }
        return copy;
    }

    /**
     * Ссылки каталожных заклинаний листа: книга, врождённые заклинания вида и заклинания на
     * чертах. Открываются ли врождённые на текущем уровне, решает потребитель.
     */
    static Set<String> spellUrls(JsonNode data) {
        Stream<JsonNode> spells = Stream.of(
                        stream(data.path("spells")),
                        stream(data.path("species").path("innateSpells")).map(entry -> entry.path("spell")),
                        stream(data.path("features")).flatMap(feature -> stream(feature.path("spells"))))
                .flatMap(stream -> stream);
        return catalogUrls(spells);
    }

    /** Ссылки каталожных предметов инвентаря одного раздела. */
    static Set<String> inventoryUrls(JsonNode data, boolean magic) {
        return catalogUrls(stream(data.path("inventory"))
                .filter(item -> isMagic(item) == magic));
    }

    /**
     * Документ листа без механики каталожных предметов вне SRD. Предмет, которого в каталоге не
     * нашлось (скрыт, удалён), считается не-SRD: отдать его эффекты без подписки хуже, чем
     * потерять их.
     */
    JsonNode withoutNonSrdItemMechanics(JsonNode data, List<VttgInventoryItem> items) {
        Set<String> srd = items.stream()
                .filter(entry -> objectMapper.valueToTree(entry.item()).path("isSRD").asBoolean(false))
                .map(entry -> key(entry.origin(), entry.url()))
                .collect(Collectors.toSet());
        JsonNode copy = data.deepCopy();
        for (JsonNode item : iterable(copy.path("inventory"))) {
            String url = text(item.path("url"));
            if (item instanceof ObjectNode object && isCatalog(url)
                    && !srd.contains(key(isMagic(item) ? VttgInventoryItem.MAGIC_ITEM_ORIGIN
                    : VttgInventoryItem.ITEM_ORIGIN, url))) {
                object.remove(INVENTORY_MECHANICS_FIELDS);
            }
        }
        return copy;
    }

    private static Set<String> catalogUrls(Stream<JsonNode> entries) {
        return entries
                .map(entry -> text(entry.path("url")))
                .filter(VttgCharacterSheetService::isCatalog)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static boolean isCatalog(String url) {
        return url != null && !url.startsWith(CUSTOM_URL_PREFIX);
    }

    private static boolean isMagic(JsonNode item) {
        return MAGIC_ITEM_CATEGORY.equals(item.path("category").asText());
    }

    private static String key(String origin, String url) {
        return origin + ":" + url;
    }

    private static String text(JsonNode node) {
        return node.isTextual() && !node.asText().isBlank() ? node.asText().trim() : null;
    }

    private static Stream<JsonNode> stream(JsonNode node) {
        List<JsonNode> list = new ArrayList<>();
        iterable(node).forEach(list::add);
        return list.stream();
    }

    private static Iterable<JsonNode> iterable(JsonNode node) {
        return node.isArray() ? node : List.of();
    }
}
