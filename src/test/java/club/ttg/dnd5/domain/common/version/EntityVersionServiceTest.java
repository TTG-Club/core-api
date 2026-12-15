package club.ttg.dnd5.domain.common.version;

import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.exception.ApiException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EntityVersionServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final EntityVersionService service = new EntityVersionService(jdbc);

    @Test
    void recordWithoutBaseIsNotChecked() {
        service.resolveBaseUrl(characterClass("paladin-wow", null));

        verifyNoInteractions(jdbc);
    }

    @Test
    void blankBaseFromFormMeansNoBase() {
        CharacterClass paladin = characterClass("paladin-wow", "  ");

        assertThat(paladin.getBaseUrl()).isNull();
    }

    @Test
    void recordBasedOnAnotherKeepsItsBase() {
        givenRecord("paladin-phb", null, false);
        CharacterClass paladin = characterClass("paladin-wow", "paladin-phb");

        service.resolveBaseUrl(paladin);

        assertThat(paladin.getBaseUrl()).isEqualTo("paladin-phb");
    }

    @Test
    void baseThatIsItselfAVersionIsReplacedByItsBase() {
        givenRecord("paladin-wow", "paladin-phb", false);
        CharacterClass paladin = characterClass("paladin-homebrew", "paladin-wow");

        service.resolveBaseUrl(paladin);

        assertThat(paladin.getBaseUrl()).isEqualTo("paladin-phb");
    }

    @Test
    void recordCannotBeAVersionOfItself() {
        assertBadRequest(characterClass("paladin-phb", "paladin-phb"));
    }

    @Test
    void missingBaseIsRejected() {
        assertBadRequest(characterClass("paladin-wow", "paladin-xyz"));
    }

    @Test
    void hiddenBaseIsRejected() {
        givenRecord("paladin-phb", null, true);

        assertBadRequest(characterClass("paladin-wow", "paladin-phb"));
    }

    @Test
    void recordCannotBeBasedOnItsOwnVersion() {
        givenRecord("paladin-wow", "paladin-phb", false);

        assertBadRequest(characterClass("paladin-phb", "paladin-wow"));
    }

    @Test
    void recordWithOwnVersionsCannotBecomeAVersion() {
        givenRecord("paladin-phb", null, false);
        when(jdbc.queryForObject(startsWith("select exists"), eq(Boolean.class), eq("paladin-wow")))
                .thenReturn(true);

        assertBadRequest(characterClass("paladin-wow", "paladin-phb"));
    }

    @Test
    void renameMovesVersionsToTheNewUrl() {
        when(jdbc.update(anyString(), eq("paladin-phb-2024"), eq("paladin-phb"))).thenReturn(2);

        service.moveVersions(characterClass("paladin-phb-2024", null), "paladin-phb");

        verify(jdbc).update("update \"class\" set base_url = ? where base_url = ?", "paladin-phb-2024", "paladin-phb");
    }

    @Test
    void renamedBaseWithVersionsCannotBecomeAVersion() {
        when(jdbc.update(anyString(), eq("paladin-phb-2024"), eq("paladin-phb"))).thenReturn(1);
        CharacterClass renamed = characterClass("paladin-phb-2024", "paladin-other");

        assertThatThrownBy(() -> service.moveVersions(renamed, "paladin-phb"))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void versionsAreSearchedInTheSectionTable() {
        EntityVersionResponse phb = new EntityVersionResponse("paladin-phb", null, null, true);
        EntityVersionResponse wow = new EntityVersionResponse("paladin-wow", null, null, false);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        when(jdbc.query(sql.capture(), ArgumentMatchers.<RowMapper<EntityVersionResponse>>any(), eq("paladin-wow")))
                .thenReturn(List.of(phb, wow));

        assertThat(service.findVersions("classes", "paladin-wow")).containsExactly(phb, wow);
        assertThat(sql.getValue()).contains("from \"class\" entity");
    }

    @Test
    void singleVersionIsNotShown() {
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<EntityVersionResponse>>any(), eq("paladin-phb")))
                .thenReturn(List.of(new EntityVersionResponse("paladin-phb", null, null, true)));

        assertThat(service.findVersions("classes", "paladin-phb")).isEmpty();
    }

    @Test
    void unknownSectionIsNotFound() {
        assertThatThrownBy(() -> service.findVersions("articles", "news"))
                .isInstanceOf(EntityNotFoundException.class);
    }

    private void assertBadRequest(CharacterClass entity) {
        assertThatThrownBy(() -> service.resolveBaseUrl(entity))
                .isInstanceOfSatisfying(ApiException.class,
                        exception -> assertThat(exception.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    /** Запись раздела в базе: её собственная основа и признак скрытия. */
    private void givenRecord(String url, String baseUrl, boolean hidden) {
        when(jdbc.query(startsWith("select base_url, is_hidden_entity"),
                ArgumentMatchers.<RowMapper<Object>>any(), eq(url)))
                .thenAnswer(invocation -> {
                    RowMapper<?> mapper = invocation.getArgument(1);
                    ResultSet resultSet = mock(ResultSet.class);
                    when(resultSet.getString("base_url")).thenReturn(baseUrl);
                    when(resultSet.getBoolean("is_hidden_entity")).thenReturn(hidden);
                    return List.of(mapper.mapRow(resultSet, 0));
                });
    }

    private static CharacterClass characterClass(String url, String baseUrl) {
        CharacterClass characterClass = new CharacterClass();
        characterClass.setUrl(url);
        characterClass.setBaseUrl(baseUrl);
        return characterClass;
    }
}
