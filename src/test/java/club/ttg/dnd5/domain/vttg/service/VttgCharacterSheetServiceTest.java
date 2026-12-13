package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheet;
import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheetEditor;
import club.ttg.dnd5.domain.tool.sheet.model.CharacterSheetEditorStatus;
import club.ttg.dnd5.domain.tool.sheet.model.SavedCharacterSheet;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetEditorRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.CharacterSheetRepository;
import club.ttg.dnd5.domain.tool.sheet.repository.SavedCharacterSheetRepository;
import club.ttg.dnd5.domain.user.model.User;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheet;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetSummary;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetSummary.Access;
import club.ttg.dnd5.exception.ApiException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgInventoryItem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VttgCharacterSheetServiceTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CharacterSheetRepository sheetRepository = mock(CharacterSheetRepository.class);
    private final CharacterSheetEditorRepository editorRepository = mock(CharacterSheetEditorRepository.class);
    private final SavedCharacterSheetRepository savedRepository = mock(SavedCharacterSheetRepository.class);
    private final VttgSpellLookupService spellLookupService = mock(VttgSpellLookupService.class);
    private final VttgItemLookupService itemLookupService = mock(VttgItemLookupService.class);
    private final VttgCharacterSheetService service = new VttgCharacterSheetService(
            sheetRepository, editorRepository, savedRepository, spellLookupService, itemLookupService,
            objectMapper);

    private final User user = signedIn();

    private static final String SHEET_JSON = """
            {
              "name": "Ариэль",
              "level": 5,
              "avatarUrl": "https://img.ttg.club/a.webp",
              "species": {
                "name": "Эльф",
                "innateSpells": [{ "requiredLevel": 3, "spell": { "url": "faerie-fire-phb" } }]
              },
              "characterClass": { "name": "Волшебник", "subclassName": "Школа воплощения", "level": 4 },
              "additionalClasses": [{ "name": "Жрец", "subclassName": null, "level": 1 }],
              "spells": [
                { "url": "magic-missile-phb" },
                { "url": "custom:1" },
                { "url": "faerie-fire-phb" }
              ],
              "features": [{ "name": "Посвящённый магии", "spells": [{ "url": "hex-phb" }] }],
              "inventory": [
                { "url": "dagger-phb", "category": "WEAPON", "activeEffects": [{}], "bonuses": [{}] },
                { "url": "blade-xge", "category": "WEAPON", "activeEffects": [{}], "bonuses": [{}] },
                { "url": "cloak-of-protection-dmg", "category": "MAGIC_ITEM",
                  "activeEffects": [{}], "bonuses": [{}], "attuned": true },
                { "url": "custom:2", "category": "ITEM", "activeEffects": [{}], "bonuses": [{}] }
              ]
            }
            """;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    /** Ссылки собираются из книги, вида и черт; свой контент и повторы не идут. */
    @Test
    void collectsCatalogUrlsOfSheet() throws Exception {
        JsonNode data = objectMapper.readTree(SHEET_JSON);

        assertEquals(List.of("magic-missile-phb", "faerie-fire-phb", "hex-phb"),
                List.copyOf(VttgCharacterSheetService.spellUrls(data)));
        assertEquals(Set.of("dagger-phb", "blade-xge"), VttgCharacterSheetService.inventoryUrls(data, false));
        assertEquals(Set.of("cloak-of-protection-dmg"), VttgCharacterSheetService.inventoryUrls(data, true));
    }

    /** С подпиской документ отдаётся как есть, вместе с заклинаниями и предметами. */
    @Test
    void returnsSheetAsIsWithSubscription() throws Exception {
        CharacterSheet sheet = ownSheet(objectMapper.readTree(SHEET_JSON));
        when(spellLookupService.findByUrls(any(), eq(VttgAutomation.FULL))).thenReturn(List.of(Map.of("id", "x")));

        VttgCharacterSheet result = service.findById(sheet.getId(), VttgAutomation.FULL);

        assertTrue(result.automation());
        assertSame(sheet.getData(), result.sheet());
        assertEquals(1, result.spells().size());
        verify(itemLookupService).findByUrls(Set.of("dagger-phb", "blade-xge"),
                Set.of("cloak-of-protection-dmg"), VttgAutomation.FULL);
    }

    /**
     * Без подписки у каталожных предметов вне SRD из документа уходят эффекты и бонусы; у SRD и
     * своих предметов — остаются, состояние листа не трогается, исходный документ не меняется.
     */
    @Test
    void stripsNonSrdItemMechanicsFromSheetWithoutSubscription() throws Exception {
        CharacterSheet sheet = ownSheet(objectMapper.readTree(SHEET_JSON));
        when(itemLookupService.findByUrls(any(), any(), eq(VttgAutomation.SRD))).thenReturn(List.of(
                new VttgInventoryItem(VttgInventoryItem.ITEM_ORIGIN, "dagger-phb", Map.of("isSRD", true)),
                new VttgInventoryItem(VttgInventoryItem.ITEM_ORIGIN, "blade-xge", Map.of("isSRD", false)),
                // Магический предмет с той же ссылкой в другом разделе SRD не делает
                new VttgInventoryItem(VttgInventoryItem.ITEM_ORIGIN, "cloak-of-protection-dmg",
                        Map.of("isSRD", true))));

        VttgCharacterSheet result = service.findById(sheet.getId(), VttgAutomation.SRD);
        JsonNode inventory = result.sheet().path("inventory");

        assertFalse(result.automation());
        assertTrue(inventory.get(0).has("activeEffects"));
        assertTrue(inventory.get(0).has("bonuses"));
        assertFalse(inventory.get(1).has("activeEffects"));
        assertFalse(inventory.get(1).has("bonuses"));
        assertFalse(inventory.get(2).has("activeEffects"));
        assertTrue(inventory.get(2).path("attuned").asBoolean());
        assertTrue(inventory.get(3).has("activeEffects"));
        assertTrue(sheet.getData().path("inventory").get(1).has("activeEffects"));
    }

    /** Список: сводка без документа, встроенная картинка не отдаётся. */
    @Test
    void summarizesOwnSheets() throws Exception {
        CharacterSheet full = sheet(objectMapper.readTree(SHEET_JSON));
        CharacterSheet empty = sheet(objectMapper.readTree("{\"avatarUrl\": \"data:image/png;base64,AAAA\"}"));
        when(sheetRepository.findAllByUserIdAndDeletedFalseOrderByCreatedAtDesc(user.getUuid()))
                .thenReturn(List.of(full, empty));

        List<VttgCharacterSheetSummary> result = service.findMine();

        VttgCharacterSheetSummary first = result.get(0);
        assertEquals(5, first.level());
        assertEquals("Эльф", first.species());
        assertEquals(List.of(
                new VttgCharacterSheetSummary.ClassLevel("Волшебник", "Школа воплощения", 4),
                new VttgCharacterSheetSummary.ClassLevel("Жрец", null, 1)), first.classes());
        assertEquals("https://img.ttg.club/a.webp", first.avatarUrl());
        assertEquals(Access.OWNER, first.access());
        assertEquals(3, first.version());
        VttgCharacterSheetSummary second = result.get(1);
        assertNull(second.level());
        assertNull(second.species());
        assertTrue(second.classes().isEmpty());
        assertNull(second.avatarUrl());
    }

    /**
     * Портрет, загруженный на сайт, лежит в листе путём сайта: и список, и лист отдают его полной
     * ссылкой — VTTG открывает его со своего адреса. Исходный документ не меняется.
     */
    @Test
    void resolvesSitePathAvatarToAbsoluteUrl() throws Exception {
        service.appUrl = "https://dev.ttg.club/";
        CharacterSheet sheet = ownSheet(objectMapper.readTree(
                "{\"avatarUrl\": \"/s3/character-sheets/user/marta.webp\"}"));
        when(sheetRepository.findAllByUserIdAndDeletedFalseOrderByCreatedAtDesc(user.getUuid()))
                .thenReturn(List.of(sheet));

        String expected = "https://dev.ttg.club/s3/character-sheets/user/marta.webp";
        assertEquals(expected, service.findMine().get(0).avatarUrl());
        assertEquals(expected, service.findById(sheet.getId(), VttgAutomation.FULL)
                .sheet().path("avatarUrl").asText());
        assertEquals("/s3/character-sheets/user/marta.webp", sheet.getData().path("avatarUrl").asText());
    }

    /** Путь, который не открыть ни с какого адреса, не отдаётся вовсе; встроенная картинка — как есть. */
    @Test
    void dropsUnresolvableAvatarPath() {
        assertNull(service.absoluteAvatarUrl("marta.webp"));
        assertNull(service.absoluteAvatarUrl("//evil.example/a.webp"));
        assertNull(service.absoluteAvatarUrl(" "));
        assertEquals("data:image/png;base64,AAAA", service.absoluteAvatarUrl("data:image/png;base64,AAAA"));
    }

    /**
     * Присланные листы идут после своих: с правом редактирования и только на чтение. Отозванная
     * или перевыпущенная ссылка и удалённый лист в список не попадают.
     */
    @Test
    void listsSheetsSharedWithUserAfterOwn() throws Exception {
        CharacterSheet own = ownSheet(objectMapper.readTree("{}"));
        CharacterSheet edited = sharedSheet(objectMapper.readTree("{}"));
        CharacterSheet viewed = sharedSheet(objectMapper.readTree("{}"));
        CharacterSheet revoked = sharedSheet(objectMapper.readTree("{}"));
        CharacterSheet deleted = sharedSheet(objectMapper.readTree("{}"));
        deleted.setDeleted(true);
        SavedCharacterSheet revokedLink = saved(revoked);
        revoked.setShareToken(UUID.randomUUID());
        when(sheetRepository.findAllByUserIdAndDeletedFalseOrderByCreatedAtDesc(user.getUuid()))
                .thenReturn(List.of(own));
        when(savedRepository.findAllByUserIdOrderByCreatedAtDesc(user.getUuid()))
                .thenReturn(List.of(saved(edited), revokedLink, saved(viewed), saved(deleted)));
        when(sheetRepository.findAllById(anyCollection())).thenReturn(List.of(edited, viewed, revoked, deleted));
        when(editorRepository.findAllByUserIdAndSheetIdIn(eq(user.getUuid()), anyCollection()))
                .thenReturn(List.of(editor(edited, CharacterSheetEditorStatus.APPROVED),
                        editor(viewed, CharacterSheetEditorStatus.PENDING)));

        List<VttgCharacterSheetSummary> result = service.findMine();

        assertEquals(List.of(own.getId(), edited.getId(), viewed.getId()),
                result.stream().map(VttgCharacterSheetSummary::id).toList());
        assertEquals(List.of(Access.OWNER, Access.EDITOR, Access.SHARED),
                result.stream().map(VttgCharacterSheetSummary::access).toList());
    }

    /** Лист, сохранённый по живой ссылке, отдаётся и без права редактирования. */
    @Test
    void returnsSheetSavedByLiveLink() throws Exception {
        CharacterSheet sheet = sharedSheet(objectMapper.readTree(SHEET_JSON));
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));
        when(savedRepository.findByUserIdAndSheetId(user.getUuid(), sheet.getId()))
                .thenReturn(Optional.of(saved(sheet)));

        assertEquals(sheet.getId(), service.findById(sheet.getId(), VttgAutomation.FULL).id());
    }

    /** Чужой лист без доступа — 403, в том числе по отозванной ссылке; удалённый — 404. */
    @Test
    void refusesSheetWithoutAccess() throws Exception {
        CharacterSheet stranger = sharedSheet(objectMapper.readTree("{}"));
        CharacterSheet revoked = sharedSheet(objectMapper.readTree("{}"));
        SavedCharacterSheet revokedLink = saved(revoked);
        revoked.setShareToken(null);
        CharacterSheet deleted = ownSheet(objectMapper.readTree("{}"));
        deleted.setDeleted(true);
        when(sheetRepository.findById(stranger.getId())).thenReturn(Optional.of(stranger));
        when(sheetRepository.findById(revoked.getId())).thenReturn(Optional.of(revoked));
        when(savedRepository.findByUserIdAndSheetId(user.getUuid(), revoked.getId()))
                .thenReturn(Optional.of(revokedLink));

        assertThrows(ApiException.class, () -> service.findById(stranger.getId(), VttgAutomation.FULL));
        assertThrows(ApiException.class, () -> service.findById(revoked.getId(), VttgAutomation.FULL));
        assertThrows(EntityNotFoundException.class,
                () -> service.findById(deleted.getId(), VttgAutomation.FULL));
    }

    private static User signedIn() {
        User user = new User();
        user.setUuid(UUID.randomUUID());
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
        return user;
    }

    /** Свой лист, который находится по id. */
    private CharacterSheet ownSheet(JsonNode data) {
        CharacterSheet sheet = sheet(data);
        sheet.setUserId(user.getUuid());
        when(sheetRepository.findById(sheet.getId())).thenReturn(Optional.of(sheet));
        return sheet;
    }

    /** Чужой лист с выпущенной ссылкой «поделиться». */
    private CharacterSheet sharedSheet(JsonNode data) {
        CharacterSheet sheet = sheet(data);
        sheet.setUserId(UUID.randomUUID());
        sheet.setShareToken(UUID.randomUUID());
        return sheet;
    }

    /** Запись о листе, сохранённом по его текущей ссылке. */
    private SavedCharacterSheet saved(CharacterSheet sheet) {
        SavedCharacterSheet savedSheet = new SavedCharacterSheet();
        savedSheet.setUserId(user.getUuid());
        savedSheet.setSheetId(sheet.getId());
        savedSheet.setShareToken(sheet.getShareToken());
        savedSheet.setName(sheet.getName());
        return savedSheet;
    }

    private CharacterSheetEditor editor(CharacterSheet sheet, CharacterSheetEditorStatus status) {
        CharacterSheetEditor editor = new CharacterSheetEditor();
        editor.setSheetId(sheet.getId());
        editor.setUserId(user.getUuid());
        editor.setStatus(status);
        return editor;
    }

    private CharacterSheet sheet(JsonNode data) {
        CharacterSheet sheet = new CharacterSheet();
        sheet.setId(UUID.randomUUID());
        sheet.setName("Лист");
        sheet.setData(data);
        sheet.setVersion(3);
        sheet.setUpdatedAt(Instant.parse("2026-12-01T10:00:00Z"));
        return sheet;
    }
}
