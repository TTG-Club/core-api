package club.ttg.dnd5.domain.vttg.rest.controller;

import club.ttg.dnd5.domain.user.model.User;
import club.ttg.dnd5.domain.vttg.service.VttgAccessService;
import club.ttg.dnd5.domain.vttg.service.VttgAutomation;
import club.ttg.dnd5.domain.vttg.service.VttgChangesService;
import club.ttg.dnd5.domain.vttg.service.VttgDownloadService;
import club.ttg.dnd5.domain.vttg.service.VttgItemLookupService;
import club.ttg.dnd5.domain.vttg.service.VttgSpellLookupService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VttgControllerTest {

    private final VttgAccessService accessService = mock(VttgAccessService.class);
    private final VttgChangesService changesService = mock(VttgChangesService.class);
    private final VttgDownloadService downloadService = mock(VttgDownloadService.class);
    private final VttgSpellLookupService spellLookupService = mock(VttgSpellLookupService.class);
    private final VttgItemLookupService itemLookupService = mock(VttgItemLookupService.class);
    private final VttgController controller = new VttgController(
            accessService, changesService, downloadService, spellLookupService, itemLookupService);

    @BeforeEach
    void signIn() {
        User user = new User();
        user.setUsername("alice");
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void downloadIsRecordedBeforeExportSoCachedDownloadsCountToo() {
        when(accessService.access()).thenReturn(new VttgAccessService.VttgAccess(VttgAutomation.SRD));

        controller.getChanges(Instant.EPOCH, null, null);

        var order = inOrder(downloadService, changesService);
        order.verify(downloadService).record("alice", Instant.EPOCH, VttgAutomation.SRD);
        order.verify(changesService).changes(Instant.EPOCH, null, null, VttgAutomation.SRD);
    }

    /** Заклинания для экспорта листа — по подписке, но не скачивание компендиума. */
    @Test
    void spellsUseSubscriptionAutomationAndAreNotCountedAsDownload() {
        when(accessService.access()).thenReturn(new VttgAccessService.VttgAccess(VttgAutomation.SRD));

        controller.getSpells(List.of("fireball-phb"));

        verify(spellLookupService).findByUrls(List.of("fireball-phb"), VttgAutomation.SRD);
        verifyNoInteractions(downloadService);
    }

    /** Предметы для экспорта листа — по подписке, но не скачивание компендиума. */
    @Test
    void itemsUseSubscriptionAutomationAndAreNotCountedAsDownload() {
        when(accessService.access()).thenReturn(new VttgAccessService.VttgAccess(VttgAutomation.FULL));

        controller.getItems(List.of("dagger-phb"), List.of("bag-of-holding-dmg"));

        verify(itemLookupService).findByUrls(List.of("dagger-phb"), List.of("bag-of-holding-dmg"),
                VttgAutomation.FULL);
        verifyNoInteractions(downloadService);
    }
}
