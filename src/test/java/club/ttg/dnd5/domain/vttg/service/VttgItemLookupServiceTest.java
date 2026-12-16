package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.item.model.Item;
import club.ttg.dnd5.domain.item.repository.ItemRepository;
import club.ttg.dnd5.domain.magic.model.MagicItem;
import club.ttg.dnd5.domain.magic.model.MagicItemCategory;
import club.ttg.dnd5.domain.magic.repository.MagicItemRepository;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgInventoryItem;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VttgItemLookupServiceTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ItemRepository itemRepository = mock(ItemRepository.class);
    private final MagicItemRepository magicItemRepository = mock(MagicItemRepository.class);
    private final VttgItemMapper itemMapper = new VttgItemMapper(new VttgMarkupConverter(objectMapper),
            new VttgEquipmentMapper(new VttgMarkupConverter(objectMapper), mock(ItemRepository.class)));
    private final VttgItemLookupService service = new VttgItemLookupService(
            itemRepository,
            magicItemRepository,
            itemMapper,
            new VttgMagicItemMapper(new VttgMarkupConverter(objectMapper), itemRepository, itemMapper),
            new VttgAutomationStripper(objectMapper),
            objectMapper);

    /** Сначала обычные, потом магические — в порядке запроса; скрытых и пропавших нет. */
    @Test
    void keepsRequestOrderAndSkipsHiddenAndMissing() {
        Item hidden = item("hidden-phb", "5.2");
        hidden.setHiddenEntity(true);
        when(itemRepository.findAllForVttgExportByUrls(anyCollection()))
                .thenReturn(List.of(item("rope-phb", "5.2"), hidden, item("dagger-phb", "5.2")));
        when(magicItemRepository.findAllForVttgExportByUrls(anyCollection()))
                .thenReturn(List.of(magicItem("bag-of-holding-dmg", "5.2")));

        List<VttgInventoryItem> result = service.findByUrls(
                List.of("dagger-phb", "missing-phb", "hidden-phb", "rope-phb", "dagger-phb", " "),
                List.of("bag-of-holding-dmg", "missing-dmg"),
                VttgAutomation.SRD);

        assertEquals(List.of("item:dagger-phb", "item:rope-phb", "magic-item:bag-of-holding-dmg"),
                result.stream().map(entry -> entry.origin() + ":" + entry.url()).toList());
    }

    /** Пачка стрел в компендиум не идёт, но на листе она есть — отдаётся. */
    @Test
    void returnsItemsSkippedByCompendium() {
        when(itemRepository.findAllForVttgExportByUrls(anyCollection()))
                .thenReturn(List.of(item("arrows-phb", "5.2")));

        List<VttgInventoryItem> result = service.findByUrls(List.of("arrows-phb"), null, VttgAutomation.FULL);

        assertEquals(1, result.size());
        assertInstanceOf(Map.class, result.getFirst().item());
        assertEquals("arrows-phb", objectMapper.valueToTree(result.getFirst().item()).get("srcUrl").asText());
    }

    /** Без подписки у записей вне SRD вырезаются эффекты; SRD и подписка — целиком. */
    @Test
    void stripsEffectsOfNonSrdItemsWithoutSubscription() {
        when(itemRepository.findAllForVttgExportByUrls(anyCollection()))
                .thenReturn(List.of(item("homebrew-blade-phb", null), item("dagger-phb", "5.2")));

        List<VttgInventoryItem> srd = service.findByUrls(
                List.of("homebrew-blade-phb", "dagger-phb"), null, VttgAutomation.SRD);
        List<VttgInventoryItem> full = service.findByUrls(
                List.of("homebrew-blade-phb"), null, VttgAutomation.FULL);

        JsonNode stripped = objectMapper.valueToTree(srd.get(0).item());
        assertFalse(stripped.has("activeEffects"));
        assertFalse(stripped.get("automation").asBoolean());
        assertTrue(objectMapper.valueToTree(srd.get(1).item()).has("activeEffects"));
        assertTrue(objectMapper.valueToTree(full.getFirst().item()).has("activeEffects"));
    }

    @Test
    void emptyRequestDoesNotTouchDatabase() {
        assertTrue(service.findByUrls(null, null, VttgAutomation.FULL).isEmpty());
        assertTrue(service.findByUrls(List.of(), List.of(" "), VttgAutomation.FULL).isEmpty());
        verifyNoInteractions(itemRepository, magicItemRepository);
    }

    @Test
    void rejectsTooManyUrls() {
        List<String> urls = IntStream.rangeClosed(0, VttgItemLookupService.MAX_URLS / 2)
                .mapToObj(index -> "item-" + index)
                .toList();

        assertThrows(ResponseStatusException.class,
                () -> service.findByUrls(urls, urls.stream().map(url -> "magic-" + url).toList(),
                        VttgAutomation.FULL));
    }

    private Item item(String url, String srdVersion) {
        Item item = new Item();
        item.setUrl(url);
        item.setName(url);
        item.setDescription("");
        item.setSource(source("PHB"));
        item.setSrdVersion(srdVersion);
        ActiveEffect effect = new ActiveEffect();
        effect.setId("effect");
        item.setActiveEffects(List.of(effect));
        return item;
    }

    private MagicItem magicItem(String url, String srdVersion) {
        MagicItem item = new MagicItem();
        item.setUrl(url);
        item.setName(url);
        item.setCategory(MagicItemCategory.SUBJECT);
        item.setSource(source("DMG"));
        item.setSrdVersion(srdVersion);
        return item;
    }

    private Source source(String acronym) {
        Source source = new Source();
        source.setAcronym(acronym);
        return source;
    }
}
