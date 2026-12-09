package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.vttg.rest.dto.VttgDownloadStats;
import club.ttg.dnd5.exception.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VttgDownloadServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final VttgDownloadService service = new VttgDownloadService(jdbc);

    @Test
    void sinceAbsentOrEpochIsFullDownloadOtherwiseUpdate() {
        assertEquals(VttgDownloadService.Kind.FULL, VttgDownloadService.kindOf(null));
        assertEquals(VttgDownloadService.Kind.FULL, VttgDownloadService.kindOf(Instant.EPOCH));
        assertEquals(VttgDownloadService.Kind.UPDATE,
                VttgDownloadService.kindOf(Instant.parse("2026-12-01T00:00:00Z")));
    }

    @Test
    void recordWritesUsernameKindAndAutomation() {
        service.record("alice", Instant.EPOCH, VttgAutomation.FULL);

        verify(jdbc).update(contains("insert into vttg_compendium_download"), eq("alice"), eq("FULL"), eq("FULL"));
    }

    @Test
    void recordFailureDoesNotBreakDownload() {
        when(jdbc.update(anyString(), any(Object[].class)))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        assertDoesNotThrow(() -> service.record("bob", Instant.parse("2026-12-01T00:00:00Z"), VttgAutomation.SRD));
    }

    @Test
    void statsRejectsEmptyPeriod() {
        Instant at = Instant.parse("2026-12-01T00:00:00Z");

        ApiException error = assertThrows(ApiException.class, () -> service.stats(at, at));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        verifyNoInteractions(jdbc);
    }

    @Test
    @SuppressWarnings("unchecked")
    void statsSumsUsersAndPassesPeriodBounds() {
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-09T00:00:00Z");
        Instant last = Instant.parse("2026-12-05T10:00:00Z");
        List<VttgDownloadStats.UserDownloads> rows = List.of(
                new VttgDownloadStats.UserDownloads("alice", 3, 10, last, last),
                new VttgDownloadStats.UserDownloads("bob", 1, 0, last, last));
        when(jdbc.query(contains("group by username"), any(RowMapper.class),
                eq(Timestamp.from(from)), eq(Timestamp.from(to)))).thenReturn(rows);
        when(jdbc.queryForObject(contains("automation = 'FULL'"), eq(Long.class),
                eq(Timestamp.from(from)), eq(Timestamp.from(to)))).thenReturn(2L);

        VttgDownloadStats stats = service.stats(from, to);

        assertEquals(new VttgDownloadStats(from, to, 4, 2, 10, 2, rows), stats);
    }
}
