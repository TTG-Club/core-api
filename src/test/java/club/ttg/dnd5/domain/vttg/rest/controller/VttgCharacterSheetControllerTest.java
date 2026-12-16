package club.ttg.dnd5.domain.vttg.rest.controller;

import club.ttg.dnd5.domain.vttg.service.VttgAccessService;
import club.ttg.dnd5.domain.vttg.service.VttgAutomation;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateRequest;
import club.ttg.dnd5.domain.vttg.service.VttgCharacterSheetService;
import club.ttg.dnd5.domain.vttg.service.VttgCharacterSheetStateService;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VttgCharacterSheetControllerTest {
    private final VttgAccessService accessService = mock(VttgAccessService.class);
    private final VttgCharacterSheetService characterSheetService = mock(VttgCharacterSheetService.class);
    private final VttgCharacterSheetStateService characterSheetStateService =
            mock(VttgCharacterSheetStateService.class);
    private final VttgCharacterSheetController controller =
            new VttgCharacterSheetController(accessService, characterSheetService, characterSheetStateService);

    /** Объём автоматизации листа — из подписки текущего пользователя. */
    @Test
    void sheetUsesSubscriptionAutomation() {
        UUID id = UUID.randomUUID();
        when(accessService.access()).thenReturn(new VttgAccessService.VttgAccess(VttgAutomation.SRD));

        controller.findById(id);

        verify(characterSheetService).findById(id, VttgAutomation.SRD);
    }

    /** Состояние из VTTG уходит в сервис записи как есть. */
    @Test
    void stateGoesToStateService() {
        UUID id = UUID.randomUUID();
        VttgCharacterSheetStateRequest request = new VttgCharacterSheetStateRequest();

        controller.updateState(id, request);

        verify(characterSheetStateService).updateState(id, request);
    }
}
