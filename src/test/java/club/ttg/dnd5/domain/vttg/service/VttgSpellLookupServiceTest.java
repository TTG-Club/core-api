package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.common.model.ActiveEffect;
import club.ttg.dnd5.domain.spell.model.Spell;
import club.ttg.dnd5.domain.spell.model.SpellSchool;
import club.ttg.dnd5.domain.spell.model.enums.MagicSchool;
import club.ttg.dnd5.domain.spell.repository.SpellRepository;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgSpell;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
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

class VttgSpellLookupServiceTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SpellRepository spellRepository = mock(SpellRepository.class);
    private final VttgSpellLookupService service = new VttgSpellLookupService(
            spellRepository,
            new VttgSpellMapper(new VttgMarkupConverter(objectMapper),
                    new VttgSpellMechanicsExtractor(), new VttgSpellScalingExtractor()),
            new VttgAutomationStripper(objectMapper));

    @Test
    void keepsRequestOrderAndSkipsHiddenAndMissing() {
        Spell hidden = spell("hidden-phb", "5.2");
        hidden.setHiddenEntity(true);
        when(spellRepository.findAllForVttgExportByUrls(anyCollection()))
                .thenReturn(List.of(spell("b-phb", "5.2"), hidden, spell("a-phb", "5.2")));

        List<Object> result = service.findByUrls(
                List.of("a-phb", "missing-phb", "hidden-phb", "b-phb", "a-phb", " "), VttgAutomation.SRD);

        assertEquals(List.of("a-phb", "b-phb"), result.stream().map(this::id).toList());
    }

    @Test
    void stripsEffectsOfNonSrdSpellWithoutSubscription() {
        when(spellRepository.findAllForVttgExportByUrls(anyCollection()))
                .thenReturn(List.of(spell("hex-phb", null)));

        JsonNode stripped = assertInstanceOf(JsonNode.class,
                service.findByUrls(List.of("hex-phb"), VttgAutomation.SRD).getFirst());

        assertFalse(stripped.has("activeEffects"));
        assertFalse(stripped.get("automation").asBoolean());
    }

    @Test
    void keepsEffectsWithSubscriptionAndForSrd() {
        when(spellRepository.findAllForVttgExportByUrls(anyCollection()))
                .thenReturn(List.of(spell("hex-phb", null), spell("bless-phb", "5.2")));

        List<Object> full = service.findByUrls(List.of("hex-phb"), VttgAutomation.FULL);
        List<Object> srd = service.findByUrls(List.of("bless-phb"), VttgAutomation.SRD);

        assertFalse(assertInstanceOf(VttgSpell.class, full.getFirst()).getActiveEffects().isEmpty());
        assertFalse(assertInstanceOf(VttgSpell.class, srd.getFirst()).getActiveEffects().isEmpty());
    }

    @Test
    void emptyRequestDoesNotTouchDatabase() {
        assertTrue(service.findByUrls(null, VttgAutomation.FULL).isEmpty());
        assertTrue(service.findByUrls(List.of(), VttgAutomation.FULL).isEmpty());
        verifyNoInteractions(spellRepository);
    }

    @Test
    void rejectsTooManyUrls() {
        List<String> urls = new ArrayList<>(IntStream.rangeClosed(0, VttgSpellLookupService.MAX_URLS)
                .mapToObj(index -> "spell-" + index)
                .toList());

        assertThrows(ResponseStatusException.class, () -> service.findByUrls(urls, VttgAutomation.FULL));
    }

    private String id(Object payload) {
        return payload instanceof VttgSpell spell ? spell.getId() : ((JsonNode) payload).get("id").asText();
    }

    private Spell spell(String url, String srdVersion) {
        Spell spell = new Spell();
        spell.setUrl(url);
        spell.setName(url);
        spell.setLevel(1L);
        spell.setSchool(SpellSchool.builder().school(MagicSchool.ENCHANTMENT).build());
        spell.setDescription("Описание");
        spell.setSrdVersion(srdVersion);
        ActiveEffect effect = new ActiveEffect();
        effect.setId("effect");
        spell.setActiveEffects(List.of(effect));
        return spell;
    }
}
