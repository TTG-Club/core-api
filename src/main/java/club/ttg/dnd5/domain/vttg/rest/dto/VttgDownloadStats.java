package club.ttg.dnd5.domain.vttg.rest.dto;

import java.time.Instant;
import java.util.List;

/**
 * Статистика скачиваний компендиума VTTG для админки.
 *
 * @param from                        начало периода включительно ({@code null} — с начала журнала)
 * @param to                          конец периода не включительно ({@code null} — по сей момент)
 * @param fullDownloads               полных скачиваний компендиума за период
 * @param fullDownloadsWithSubscription из них с подпиской (с эффектами у всех записей)
 * @param updates                     скачиваний обновлений (только изменённые записи)
 * @param users                       сколько разных пользователей что-либо скачивали
 * @param byUser                      по пользователям: больше полных скачиваний — выше
 */
public record VttgDownloadStats(Instant from, Instant to,
                                long fullDownloads, long fullDownloadsWithSubscription, long updates,
                                int users, List<UserDownloads> byUser) {

    /**
     * Скачивания одного пользователя за период.
     *
     * @param username       логин
     * @param fullDownloads  полных скачиваний компендиума
     * @param updates        скачиваний обновлений
     * @param lastFullAt     последнее полное скачивание ({@code null} — не было)
     * @param lastDownloadAt последнее скачивание любого вида
     */
    public record UserDownloads(String username, long fullDownloads, long updates,
                                Instant lastFullAt, Instant lastDownloadAt) {
    }
}
