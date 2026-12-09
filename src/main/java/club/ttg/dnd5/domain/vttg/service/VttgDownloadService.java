package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.vttg.rest.dto.VttgDownloadStats;
import club.ttg.dnd5.exception.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Журнал скачиваний компендиума VTTG ({@code vttg_compendium_download}) и статистика по нему.
 *
 * <p>Скачивание отмечается в контроллере до обращения к {@link VttgChangesService#changes}:
 * полная выгрузка кэшируется, и повторное скачивание из кэша тоже должно попасть в счёт.
 * Полное скачивание — то же условие, что у кэша: {@code since} не задан или не позже эпохи
 * (лаунчер VTTG шлёт «начало времён» одним запросом при первой синхронизации и пересборке);
 * остальное — скачивание обновлений.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VttgDownloadService {
    private final JdbcTemplate jdbc;

    /** Вид скачивания. */
    public enum Kind {
        /** Компендиум целиком. */
        FULL,
        /** Только изменения с курсора клиента. */
        UPDATE
    }

    /** Полное ли это скачивание при таком курсоре {@code since}. */
    public static Kind kindOf(Instant since) {
        return since == null || since.toEpochMilli() <= 0 ? Kind.FULL : Kind.UPDATE;
    }

    /**
     * Отмечает скачивание. Сбой записи не обрывает само скачивание — только пишется в лог.
     *
     * @param username   кто скачивает
     * @param since      курсор из запроса
     * @param automation с какой автоматизацией отдаётся выгрузка
     */
    public void record(String username, Instant since, VttgAutomation automation) {
        try {
            jdbc.update("insert into vttg_compendium_download (username, kind, automation) values (?, ?, ?)",
                    username, kindOf(since).name(), automation.name());
        } catch (RuntimeException failure) {
            log.warn("Не удалось отметить скачивание компендиума VTTG пользователем {}: {}",
                    username, failure.toString());
        }
    }

    /**
     * Статистика за период {@code [from, to)}; любая граница может отсутствовать.
     *
     * @throws ApiException 400, если {@code from} не раньше {@code to}
     */
    public VttgDownloadStats stats(Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Начало периода должно быть раньше конца");
        }

        StringBuilder where = new StringBuilder(" where true");
        List<Object> args = new ArrayList<>();
        if (from != null) {
            where.append(" and downloaded_at >= ?");
            args.add(Timestamp.from(from));
        }
        if (to != null) {
            where.append(" and downloaded_at < ?");
            args.add(Timestamp.from(to));
        }

        List<VttgDownloadStats.UserDownloads> byUser = jdbc.query("""
                        select username,
                               count(*) filter (where kind = 'FULL')         as full_downloads,
                               count(*) filter (where kind = 'UPDATE')       as updates,
                               max(downloaded_at) filter (where kind = 'FULL') as last_full_at,
                               max(downloaded_at)                            as last_download_at
                        from vttg_compendium_download""" + where + """
                         group by username
                         order by full_downloads desc, last_download_at desc, username""",
                (rs, row) -> new VttgDownloadStats.UserDownloads(
                        rs.getString("username"),
                        rs.getLong("full_downloads"),
                        rs.getLong("updates"),
                        instant(rs, "last_full_at"),
                        instant(rs, "last_download_at")),
                args.toArray());

        long fullWithSubscription = jdbc.queryForObject(
                "select count(*) from vttg_compendium_download" + where
                        + " and kind = 'FULL' and automation = 'FULL'",
                Long.class, args.toArray());

        long full = byUser.stream().mapToLong(VttgDownloadStats.UserDownloads::fullDownloads).sum();
        long updates = byUser.stream().mapToLong(VttgDownloadStats.UserDownloads::updates).sum();
        return new VttgDownloadStats(from, to, full, fullWithSubscription, updates, byUser.size(), byUser);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
