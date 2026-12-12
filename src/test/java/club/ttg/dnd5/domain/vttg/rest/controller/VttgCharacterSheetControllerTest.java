package club.ttg.dnd5.domain.vttg.rest.controller;

import club.ttg.dnd5.domain.vttg.service.VttgAccessService;
import club.ttg.dnd5.domain.vttg.service.VttgAutomation;
import club.ttg.dnd5.domain.vttg.service.VttgCharacterSheetService;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VttgCharacterSheetControllerTest {
    private final VttgAccessService accessService = mock(VttgAccessService.class);
    private final VttgCharacterSheetService characterSheetService = mock(VttgCharacterSheetService.class);
    private final VttgCharacterSheetController controller =
            new VttgCharacterSheetController(accessService, characterSheetService);

    /** Объём автоматизации листа — из подписки текущего пользователя. */
    @Test
    void sheetUsesSubscriptionAutomation() {
        UUID id = UUID.randomUUID();
        when(accessService.access()).thenReturn(new VttgAccessService.VttgAccess(VttgAutomation.SRD));

        controller.findById(id);

        verify(characterSheetService).findById(id, VttgAutomation.SRD);
    }
}
