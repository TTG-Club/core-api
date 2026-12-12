package club.ttg.dnd5.domain.user.service;

import club.ttg.dnd5.domain.user.model.UserDisplayName;
import club.ttg.dnd5.domain.user.repository.UserDisplayNameRepository;
import club.ttg.dnd5.domain.user.rest.dto.DisplayNameByUserIdResponse;
import club.ttg.dnd5.exception.EntityNotFoundException;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Пользователь по нику: мастер каталога игр зовёт игрока по имени, которое видит на
 * сайте, или по логину.
 */
class DisplayNameServiceFindByNicknameTest {
    private final UserDisplayNameRepository repository = mock(UserDisplayNameRepository.class);
    private final DisplayNameService service =
            new DisplayNameService(repository, mock(DisplayNameGenerator.class));

    @Test
    void findsByDisplayNameFirst() {
        UUID userId = UUID.randomUUID();
        when(repository.findFirstByDisplayNameIgnoreCase("Тихий Друид"))
                .thenReturn(Optional.of(entity(userId, "Тихий Друид")));

        DisplayNameByUserIdResponse found = service.findByNickname("  Тихий Друид ");

        assertEquals(new DisplayNameByUserIdResponse(userId, "Тихий Друид", null), found);
        verify(repository, never()).findFirstByUsernameIgnoreCase(anyString());
    }

    @Test
    void fallsBackToLogin() {
        UUID userId = UUID.randomUUID();
        when(repository.findFirstByDisplayNameIgnoreCase("druid")).thenReturn(Optional.empty());
        when(repository.findFirstByUsernameIgnoreCase("druid"))
                .thenReturn(Optional.of(entity(userId, "Тихий Друид")));

        assertEquals(userId, service.findByNickname("druid").userId());
    }

    @Test
    void unknownOrBlankNicknameIsNotFound() {
        when(repository.findFirstByDisplayNameIgnoreCase("nobody")).thenReturn(Optional.empty());
        when(repository.findFirstByUsernameIgnoreCase("nobody")).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> service.findByNickname("nobody"));
        assertThrows(EntityNotFoundException.class, () -> service.findByNickname("   "));
    }

    private static UserDisplayName entity(UUID userId, String displayName) {
        UserDisplayName entity = new UserDisplayName();
        entity.setUserId(userId);
        entity.setUsername("login-" + userId);
        entity.setDisplayName(displayName);
        return entity;
    }
}
