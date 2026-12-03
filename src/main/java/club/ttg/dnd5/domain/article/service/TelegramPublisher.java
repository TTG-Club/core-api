package club.ttg.dnd5.domain.article.service;

import club.ttg.dnd5.config.properties.TelegramProperties;
import club.ttg.dnd5.domain.article.model.Article;
import club.ttg.dnd5.domain.article.model.TelegramPostFormat;
import club.ttg.dnd5.domain.common.validation.VideoUrls;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Отправляет и синхронизирует пост статьи / новости в Telegram-канале через Bot API.
 * <p>
 * Ничего не знает про БД и транзакции — только строит текст/пейлоад и делает HTTP-вызов.
 * <p>
 * Основной режим — Instant View: пост уходит ОДНИМ сообщением, где весь смысл несёт карточка превью
 * ссылки {@code t.me/iv?url=…&rhash=…} — обложку, заголовок и анонс Telegram берёт из og-разметки нашей
 * страницы {@code /iv/articles/<slug>} (см. {@link ArticleInstantViewService}), а по кнопке на карточке
 * текст статьи открывается нативно. Сам текст сообщения — невидимый символ-заглушка: под карточкой не
 * должно быть ни одной лишней строки. Исключение — включённое в админке короткое описание
 * ({@code telegramSummaryEnabled}): тогда вместо заглушки под карточкой идёт выжимка новости.
 * Ни лимит 4096, ни заливка картинки в этом режиме не при чём.
 * Новость с роликом ({@code videoUrl}) — особый случай в обоих режимах: карточкой поста становится сам
 * ролик (плеер YouTube / ВК Видео), а в режиме Instant View заголовок и ссылка на статью в IV уходят в текст.
 * Режим включается, когда задан {@code telegram.instant-view-rhash} (шаблон создан на
 * instantview.telegram.org, см. {@code docs/telegram-instant-view.md}), а у записи выбран вид
 * {@link TelegramPostFormat#INSTANT_VIEW} (по умолчанию).
 * <p>
 * Когда rhash не задан (локально, шаблон ещё не создан) ИЛИ автор выбрал в админке вид
 * {@link TelegramPostFormat#FULL_TEXT}, работает прежний режим: длинный пост не обрезается —
 * он уходит одним текстовым сообщением (≤4096) с обложкой, показанной превью-ссылкой НАД текстом
 * ({@code link_preview_options.show_above_text}), а остаток досылается отдельными сообщениями (≤4096). Если
 * публичный URL обложки собрать нельзя ({@code app.url} не публичный) — фоллбэк на фото с подписью (≤1024).
 * Текст поста — Telegram-HTML (см. {@link TelegramHtmlFormatter}), обложку для фото-фоллбэка заливаем файлом
 * из S3 (см. {@link ArticleImageSource}). Итог отправки — явный статус, чтобы планировщик отличал «повторить»
 * (временный сбой) от «сдаться» (перманентный отказ Telegram).
 */
@Slf4j
@RequiredArgsConstructor
@Component
public class TelegramPublisher {

    /** Лимиты Bot API: подпись к фото и обычное сообщение (в символах). */
    private static final int CAPTION_LIMIT = 1024;
    private static final int MESSAGE_LIMIT = 4096;

    /**
     * Текст поста с Instant View: невидимый символ-заглушка (U+2060 WORD JOINER). Заголовок, анонс и
     * обложку показывает карточка превью, полный текст открывается кнопкой на ней — писать под карточкой
     * нечего, но и пустым текст быть не может: Bot API требует непустой {@code text}. Пробел не годится
     * (Telegram обрезает его и считает сообщение пустым), а word joiner не отображается ничем.
     */
    private static final String INSTANT_VIEW_TEXT = "\u2060";

    /** \u041f\u043e\u0434\u043f\u0438\u0441\u044c \u043f\u0435\u0440\u0435\u0434 \u0441\u0441\u044b\u043b\u043a\u043e\u0439 \u043d\u0430 \u0440\u043e\u043b\u0438\u043a \u043d\u043e\u0432\u043e\u0441\u0442\u0438. */
    private static final String VIDEO_LABEL = "\ud83c\udfac \u0412\u0438\u0434\u0435\u043e:";

    /** Итог одного вызова Bot API. */
    private enum SendResult {
        /** 2xx — отправлено. */
        SENT,
        /** 4xx (кроме 429) — запрос неверен навсегда (битая картинка/разметка/чат/«не изменено»): повтор бесполезен. */
        REJECTED,
        /** 429/5xx/сеть/таймаут — временно: имеет смысл повторить. */
        TRANSIENT
    }

    /**
     * Итог отправки нового поста: {@code messageId} — id ПЕРВОГО сообщения (фото/основного),
     * {@code tailMessageIds} — id хвостовых сообщений многочастного поста (для удаления всего поста).
     */
    public record PublishResult(Status status, Long messageId, boolean photo, List<Long> tailMessageIds) {
        public enum Status { POSTED, RETRY, GIVE_UP }

        static PublishResult posted(Long messageId, boolean photo, List<Long> tailMessageIds) {
            return new PublishResult(Status.POSTED, messageId, photo, tailMessageIds);
        }

        static PublishResult retry() {
            return new PublishResult(Status.RETRY, null, false, List.of());
        }

        static PublishResult giveUp() {
            return new PublishResult(Status.GIVE_UP, null, false, List.of());
        }

        /** Хвостовые id → CSV для хранения ({@code null}, если хвоста нет). */
        public String tailMessageIdsCsv() {
            return tailMessageIds == null || tailMessageIds.isEmpty()
                    ? null
                    : tailMessageIds.stream().map(String::valueOf).collect(Collectors.joining(","));
        }
    }

    /** Итог синхронизации правки поста. */
    public enum EditResult { SYNCED, RETRY, GIVE_UP }

    private final RestClient telegramRestClient;
    private final TelegramProperties properties;
    private final TelegramHtmlFormatter formatter;
    private final ArticleImageSource imageSource;

    /** Публичный адрес сайта: база страницы Instant View и обложки в превью-режиме (см. {@link #publicBase}). */
    @Value("${app.url:https://ttg.club}")
    private String appUrl;

    /**
     * Отправляет новый пост в канал: одним сообщением со ссылкой Instant View, а без неё —
     * прежним способом (при необходимости несколькими сообщениями).
     */
    public PublishResult publish(Article article) {
        if (!StringUtils.hasText(article.getTitle()) && !StringUtils.hasText(formatter.toPlain(description(article)))) {
            log.warn("Пустой заголовок и текст — пропускаю отправку {} в Telegram", article.getUrl());
            return PublishResult.giveUp();
        }

        // Instant View: короткий пост со ссылкой на нашу IV-страницу — весь текст читается в Telegram,
        // обложку карточки Telegram берёт из og-разметки страницы. Одно сообщение, без хвоста и заливки фото.
        String instantViewUrl = instantViewUrl(article);
        if (instantViewUrl != null) {
            SendOutcome sent = send("sendMessage",
                    linkPreviewPayload(instantViewText(article, instantViewUrl),
                            cardUrl(article, instantViewUrl)));
            if (sent.result() == SendResult.REJECTED || sent.retryAfterSeconds() != null) {
                // Карточку собрать не удалось (страница ещё не отдаётся роботу, битый rhash) — новость
                // всё равно должна уйти. Сюда же попадает 429, не снятый паузой: так Telegram отвечает,
                // когда сам не смог приготовить превью ссылки, и ждать тут бесполезно — отказ повторяется
                // на каждом тике. Без карточки пустой текст-заглушка оставил бы в канале пустое
                // сообщение, поэтому в фоллбэке пишем заголовок и ссылку на статью.
                log.warn("Telegram не принял пост с превью Instant View для {} — отправляю без карточки",
                        article.getUrl());
                sent = send("sendMessage", messagePayload(noPreviewText(article)));
            }
            if (sent.result() != SendResult.SENT) {
                return sent.result() == SendResult.TRANSIENT ? PublishResult.retry() : PublishResult.giveUp();
            }
            return PublishResult.posted(sent.messageId(), false, List.of());
        }

        // Обложку показываем превью-ссылкой НАД текстом (link_preview_options.show_above_text): пост уходит
        // одним текстовым сообщением (первый кусок — до 4096, а не 1024 как в подписи к фото). Требует
        // публичного URL обложки — Telegram качает её сам. Если URL не публичный — фоллбэк на фото ниже.
        // У новости с роликом карточкой над текстом идёт сам ролик (плеер), а не обложка — как на сайте.
        String cover = cardUrl(article, versioned(coverUrl(article), article));
        if (cover != null) {
            List<String> messages = buildMessages(article, MESSAGE_LIMIT - 1);
            SendOutcome first = send("sendMessage", linkPreviewPayload(withHiddenLink(messages.get(0), cover), cover));
            if (first.result() != SendResult.SENT) {
                return first.result() == SendResult.TRANSIENT ? PublishResult.retry() : PublishResult.giveUp();
            }
            List<Long> tailIds = sendTail(article, messages);
            // photo=false: пост текстовый (правку делаем editMessageText), обложка — превью ссылки, не фото.
            return PublishResult.posted(first.messageId(), false, tailIds);
        }
        if (StringUtils.hasText(article.getPreviewImageUrl())) {
            // Обложка есть, но публичный URL не собрать (app.url не публичный — напр. локально localhost):
            // превью не сработает (Telegram не скачает картинку) — уходим на фото с подписью ниже.
            log.info("Публичный URL обложки не собран для {} (app.url не публичный?) — отправляю фото с подписью ≤{}",
                    article.getUrl(), CAPTION_LIMIT);
        }

        boolean wantPhoto = StringUtils.hasText(article.getPreviewImageUrl());
        List<String> messages = buildMessages(article, wantPhoto ? CAPTION_LIMIT : MESSAGE_LIMIT);

        // Первое сообщение: фото с подписью либо текст.
        SendOutcome first = null;
        boolean photo = false;
        if (wantPhoto) {
            SendOutcome sent = trySendPhoto(article, messages.get(0));
            if (sent != null) {
                if (sent.result() == SendResult.SENT) {
                    first = sent;
                    photo = true;
                } else if (sent.result() == SendResult.TRANSIENT) {
                    // Временный сбой (фото/S3) — не теряем обложку, повторим весь пост.
                    return PublishResult.retry();
                } else {
                    log.info("sendPhoto отклонён Telegram для {} — отправляю текстом", article.getUrl());
                }
            }
        }
        if (first == null) {
            // Фото не отправляли (нет/отклонено) — текстом; лимит первого сообщения теперь 4096.
            messages = buildMessages(article, MESSAGE_LIMIT);
            first = send("sendMessage", messagePayload(messages.get(0)));
        }

        if (first.result() != SendResult.SENT) {
            return first.result() == SendResult.TRANSIENT ? PublishResult.retry() : PublishResult.giveUp();
        }

        List<Long> tailIds = sendTail(article, messages);
        return PublishResult.posted(first.messageId(), photo, tailIds);
    }

    /**
     * Досылает хвост многочастного поста отдельными сообщениями (best-effort: если кусок не ушёл, пост
     * неполный, но первое сообщение не дублируем). Возвращает id успешно отправленных хвостовых
     * сообщений — их сохраняем, чтобы при удалении новости убрать из канала ВЕСЬ пост.
     */
    private List<Long> sendTail(Article article, List<String> messages) {
        List<Long> ids = new ArrayList<>();
        for (int i = 1; i < messages.size(); i++) {
            SendOutcome outcome = send("sendMessage", messagePayload(messages.get(i)));
            if (outcome.result() == SendResult.SENT) {
                if (outcome.messageId() != null) {
                    ids.add(outcome.messageId());
                }
            } else {
                log.warn("Не отправлено хвостовое сообщение {}/{} для {} — пост неполный",
                        i, messages.size() - 1, article.getUrl());
            }
        }
        return ids;
    }

    /**
     * Ссылка на статью в Instant View ({@code t.me/iv?url=…&rhash=…}) — по ней Telegram показывает нашу
     * страницу нативной статьёй. {@code null} — режим выключен: для записи выбран прежний вид поста
     * ({@link TelegramPostFormat#FULL_TEXT}), не задан rhash шаблона либо {@code app.url} не публичный
     * (локальная разработка), и робот Telegram до страницы не дойдёт.
     */
    private String instantViewUrl(Article article) {
        if (article.getTelegramFormat() == TelegramPostFormat.FULL_TEXT) {
            // Автор выбрал в админке прежний вид: полный текст в самом посте, без карточки IV.
            return null;
        }
        String rhash = properties.getInstantViewRhash();
        if (!StringUtils.hasText(rhash) || !StringUtils.hasText(article.getUrl())) {
            return null;
        }
        String base = publicBase();
        if (base == null) {
            return null;
        }
        String page = base + "/iv/articles/" + article.getUrl() + pageVersion(article);
        return "https://t.me/iv?url=" + URLEncoder.encode(page, StandardCharsets.UTF_8)
                + "&rhash=" + rhash.trim();
    }

    /**
     * Версия страницы в адресе ({@code ?v=<момент последней правки>}). Telegram запоминает результат разбора
     * страницы по её адресу — в том числе неудачный: если карточку однажды собрать не вышло (например,
     * из-за обложки), по тому же адресу он отказывает и после исправления новости. Правка меняет адрес,
     * и Telegram читает страницу заново; заодно карточка поста обновляется при синхронизации правки.
     */
    private static String pageVersion(Article article) {
        return article.getUpdatedAt() == null ? "" : "?v=" + article.getUpdatedAt().getEpochSecond();
    }

    /**
     * Текст сообщения с карточкой Instant View: короткое описание (выжимка), если автор включил его в
     * админке, иначе — невидимая заглушка {@link #INSTANT_VIEW_TEXT}. Заголовок и обложку в текст не
     * дублируем — их показывает сама карточка.
     */
    private String instantViewText(Article article, String instantViewUrl) {
        String summary = summaryHtml(article);
        String video = videoLineHtml(article);
        if (video == null) {
            return summary == null ? INSTANT_VIEW_TEXT : summary;
        }
        // Новость с роликом: карточку занимает плеер (см. cardUrl), поэтому заголовок пишем в тексте сами,
        // а статью в Instant View открывает ссылка в конце — карточки IV у такого поста нет.
        StringBuilder text = new StringBuilder();
        String title = nullToEmpty(article.getTitle());
        if (StringUtils.hasText(title)) {
            text.append("<b>").append(escape(title)).append("</b>\n\n");
        }
        if (summary != null) {
            text.append(summary).append("\n\n");
        }
        return text.append(video).append("\n\n")
                .append("<a href=\"").append(escape(instantViewUrl)).append("\">Читать новость →</a>")
                .toString();
    }

    /**
     * Адрес, по которому Telegram строит карточку поста. У новости с роликом это сам ролик: только так
     * в канале появляется плеер (YouTube / ВК Видео), а не простая ссылка под чужой карточкой — на сайте
     * ролик тоже стоит вместо обложки. Без ролика — {@code fallback} (страница Instant View либо обложка).
     */
    private static String cardUrl(Article article, String fallback) {
        String video = VideoUrls.normalize(article.getVideoUrl());
        return video == null ? fallback : video;
    }

    /**
     * Строка со ссылкой на ролик новости (Telegram-HTML). {@code null} — видео у записи нет.
     */
    private String videoLineHtml(Article article) {
        String video = VideoUrls.normalize(article.getVideoUrl());
        return video == null ? null : VIDEO_LABEL + " <a href=\"" + escape(video) + "\">" + escape(video) + "</a>";
    }

    /**
     * Короткое описание под карточкой Instant View → Telegram-HTML. {@code null} — описание выключено
     * галочкой либо пусто: тогда под карточкой не должно быть ни одной лишней строки, как и раньше.
     * <p>
     * Выжимка по смыслу короткая, но если автор всё же не уложился в сообщение — берём первый кусок:
     * хвост отдельными сообщениями рядом с карточкой смотрелся бы обрывком. Обрезку пишем в лог.
     */
    private String summaryHtml(Article article) {
        if (!article.isTelegramSummaryEnabled() || !StringUtils.hasText(article.getTelegramSummary())) {
            return null;
        }
        List<String> chunks = formatter.toHtmlChunks(article.getTelegramSummary(), MESSAGE_LIMIT, MESSAGE_LIMIT);
        String html = chunks.isEmpty() ? "" : chunks.get(0);
        if (!StringUtils.hasText(html)) {
            return null;
        }
        if (chunks.size() > 1) {
            log.warn("Короткое описание {} длиннее {} символов — в пост вошёл только первый кусок из {}",
                    article.getUrl(), MESSAGE_LIMIT, chunks.size());
        }
        return html;
    }

    /**
     * Запасной текст поста, когда карточку Instant View показать не удалось: заголовок, короткое описание
     * (если включено) и ссылка на статью на сайте. Нужен только для этого случая — с карточкой в сообщении
     * стоит {@link #INSTANT_VIEW_TEXT} либо одна выжимка, а без карточки пост из невидимого символа
     * выглядел бы в канале пустым.
     */
    private String noPreviewText(Article article) {
        String link = "<a href=\"" + escape(siteUrl(article)) + "\">Читать на сайте →</a>";
        StringBuilder text = new StringBuilder();
        String title = nullToEmpty(article.getTitle());
        if (StringUtils.hasText(title)) {
            text.append("<b>").append(escape(title)).append("</b>\n\n");
        }
        String summary = summaryHtml(article);
        if (summary != null) {
            text.append(summary).append("\n\n");
        }
        String video = videoLineHtml(article);
        if (video != null) {
            text.append(video).append("\n\n");
        }
        return text.append(link).toString();
    }

    /** Адрес статьи на сайте; без публичной базы — сама база (ссылка всё равно должна быть валидной). */
    private String siteUrl(Article article) {
        String base = publicBase();
        return base == null ? "https://ttg.club" : base + "/articles/" + article.getUrl();
    }

    /**
     * Синхронизирует пост с обновлённой новостью: правит text одиночного поста с Instant View либо (в
     * прежнем режиме) caption поста с фото / text ПЕРВОГО сообщения. Картинку в посте не трогаем — при
     * смене обложки её меняют вручную. Хвостовые сообщения многочастного поста правка тоже не трогает.
     */
    public EditResult editPost(Article article) {
        // Одиночный текстовый пост правим как пост с Instant View: даже если его отправили до включения
        // режима, текст уступит место карточке (заголовок, анонс и обложку она возьмёт из og-разметки).
        // Пост с фото и многочастный пост оставляем на прежнем пути: фото правкой в текст не превратить,
        // а короткий текст вместо первого сообщения оставил бы хвостовые висеть в канале обрывками.
        String instantViewUrl = instantViewUrl(article);
        if (instantViewUrl != null && !article.isTelegramPhoto()
                && !StringUtils.hasText(article.getTelegramTailMessageIds())) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("chat_id", properties.getChatId());
            payload.put("message_id", article.getTelegramMessageId());
            payload.put("text", instantViewText(article, instantViewUrl));
            payload.put("parse_mode", properties.getParseMode());
            payload.put("link_preview_options", linkPreviewOptions(cardUrl(article, instantViewUrl)));
            return switch (send("editMessageText", payload).result()) {
                case SENT -> EditResult.SYNCED;
                case TRANSIENT -> EditResult.RETRY;
                case REJECTED -> EditResult.GIVE_UP;
            };
        }

        boolean photo = article.isTelegramPhoto();
        String cover = photo ? null : cardUrl(article, versioned(coverUrl(article), article));
        List<String> messages = buildMessages(article,
                photo ? CAPTION_LIMIT : cover != null ? MESSAGE_LIMIT - 1 : MESSAGE_LIMIT);
        if (messages.size() > 1) {
            // Правка трогает только ПЕРВОЕ сообщение (см. javadoc): остаток длинного текста в канал не
            // досылается. Актуально и при переключении уже опубликованного поста на вид «полный текст».
            log.warn("Правка поста {} в прежнем виде: в сообщение вошёл только первый кусок из {} — "
                    + "остаток текста в канал не досылается", article.getUrl(), messages.size());
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("chat_id", properties.getChatId());
        payload.put("message_id", article.getTelegramMessageId());
        payload.put(photo ? "caption" : "text", cover != null ? withHiddenLink(messages.get(0), cover) : messages.get(0));
        payload.put("parse_mode", properties.getParseMode());

        // Текстовый пост с обложкой-превью: пере-передаём link_preview_options, иначе editMessageText потеряет
        // картинку над текстом. Для поста без обложки (cover == null) ключ не добавляем — поведение прежнее.
        if (cover != null) {
            payload.put("link_preview_options", linkPreviewOptions(cover));
        }

        return switch (send(photo ? "editMessageCaption" : "editMessageText", payload).result()) {
            case SENT -> EditResult.SYNCED;
            case TRANSIENT -> EditResult.RETRY;
            // 4xx: «message is not modified» (уже синхронно), пост удалён и т.п. — прекращаем попытки.
            case REJECTED -> EditResult.GIVE_UP;
        };
    }

    /**
     * Удаляет пост из канала (для удалённой с сайта новости) — целиком: первое сообщение (с картинкой)
     * плюс все хвостовые сообщения многочастного поста. Идемпотентно: уже удалённое сообщение Telegram
     * отвергает 4xx («message to delete not found») — для нас это «уже готово». Пока есть хоть один
     * временный сбой, возвращаем RETRY и повторяем ВЕСЬ проход на следующем тике (маркер снимет
     * планировщик лишь после не-RETRY, а повторное удаление уже убранных сообщений безопасно).
     */
    public EditResult deletePost(Article article) {
        List<Long> ids = new ArrayList<>();
        if (article.getTelegramMessageId() != null) {
            ids.add(article.getTelegramMessageId());
        }
        ids.addAll(parseTailIds(article.getTelegramTailMessageIds()));

        boolean anyTransient = false;
        for (Long id : ids) {
            // SENT (удалили) и REJECTED (сообщения уже нет / нельзя удалить) одинаково считаем обработанными;
            // повтор нужен только на временных сбоях (429/5xx/сеть).
            if (send("deleteMessage", deletePayload(id)).result() == SendResult.TRANSIENT) {
                anyTransient = true;
            }
        }
        return anyTransient ? EditResult.RETRY : EditResult.SYNCED;
    }

    /** Разбирает CSV хвостовых id сообщений; мусор/пустые значения пропускает, чтобы не ломать удаление. */
    private static List<Long> parseTailIds(String csv) {
        if (!StringUtils.hasText(csv)) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                try {
                    ids.add(Long.parseLong(trimmed));
                } catch (NumberFormatException ignored) {
                    // битое значение в CSV не должно мешать удалить остальные сообщения
                }
            }
        }
        return ids;
    }

    private Map<String, Object> deletePayload(Long messageId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("chat_id", properties.getChatId());
        payload.put("message_id", messageId);
        return payload;
    }

    /**
     * Собирает список сообщений: первое включает жирный заголовок и первый кусок описания (≤ firstLimit),
     * остальные — продолжение описания (≤ MESSAGE_LIMIT).
     */
    private List<String> buildMessages(Article article, int firstLimit) {
        String title = nullToEmpty(article.getTitle());
        String video = VideoUrls.normalize(article.getVideoUrl());
        String head = "<b>" + escape(title) + "</b>";
        int headLength = title.length();
        if (video != null) {
            // Ссылка на ролик — сразу под заголовком: при длинном тексте она не уедет в хвост поста.
            head += "\n\n" + videoLineHtml(article);
            headLength += 2 + VIDEO_LABEL.length() + 1 + video.length();
        }
        int firstBodyLimit = Math.max(0, firstLimit - headLength - 2);
        List<String> bodyChunks = formatter.toHtmlChunks(description(article), firstBodyLimit, MESSAGE_LIMIT);

        List<String> messages = new ArrayList<>();
        String firstBody = bodyChunks.isEmpty() ? "" : bodyChunks.get(0);
        messages.add(StringUtils.hasText(firstBody) ? head + "\n\n" + firstBody : head);
        for (int i = 1; i < bodyChunks.size(); i++) {
            if (StringUtils.hasText(bodyChunks.get(i))) {
                messages.add(bodyChunks.get(i));
            }
        }
        return messages;
    }

    /**
     * Пытается отправить первое сообщение с обложкой. Обложку из S3 заливаем файлом; для внешнего
     * абсолютного URL отдаём ссылку. {@code null} — обложки нет (уходим в текст).
     */
    private SendOutcome trySendPhoto(Article article, String caption) {
        String url = article.getPreviewImageUrl();
        if (!StringUtils.hasText(url)) {
            return null;
        }
        byte[] bytes = imageSource.bytes(url);
        if (bytes != null) {
            return sendPhotoBytes(bytes, imageSource.filename(url), caption);
        }
        if (url.startsWith("http://") || url.startsWith("https://")) {
            return send("sendPhoto", photoUrlPayload(url, caption));
        }
        return null;
    }

    private SendOutcome sendPhotoBytes(byte[] image, String filename, String caption) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        builder.part("chat_id", properties.getChatId());
        if (StringUtils.hasText(caption)) {
            builder.part("caption", caption);
            builder.part("parse_mode", properties.getParseMode());
        }
        builder.part("photo", new ByteArrayResource(image) {
            @Override
            public String getFilename() {
                return filename;
            }
        });
        return sendBody("sendPhoto", builder.build(), MediaType.MULTIPART_FORM_DATA);
    }

    private Map<String, Object> photoUrlPayload(String url, String caption) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("chat_id", properties.getChatId());
        payload.put("photo", url);
        payload.put("caption", caption);
        payload.put("parse_mode", properties.getParseMode());
        return payload;
    }

    private Map<String, Object> messagePayload(String text) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("chat_id", properties.getChatId());
        payload.put("text", text);
        payload.put("parse_mode", properties.getParseMode());
        return payload;
    }

    /** Пейлоад текстового поста с обложкой-превью НАД текстом ({@code link_preview_options.show_above_text}). */
    private Map<String, Object> linkPreviewPayload(String text, String coverUrl) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("chat_id", properties.getChatId());
        payload.put("text", text);
        payload.put("parse_mode", properties.getParseMode());
        payload.put("link_preview_options", linkPreviewOptions(coverUrl));
        return payload;
    }

    /**
     * Невидимая ссылка на обложку в начале текста ({@link #INSTANT_VIEW_TEXT} внутри {@code <a>}). Одного
     * {@code link_preview_options.url} Telegram стало мало: если этой ссылки нет в самом тексте, превью
     * порой не строится и пост уходит без картинки. Ссылка занимает один невидимый символ.
     */
    private static String withHiddenLink(String text, String url) {
        return "<a href=\"" + escape(url) + "\">" + INSTANT_VIEW_TEXT + "</a>" + text;
    }

    /**
     * Адрес обложки с версией последней правки ({@code ?v=…}): Telegram запоминает результат разбора ссылки
     * по адресу, в том числе неудачный — новый адрес заставляет его скачать картинку заново.
     */
    private static String versioned(String url, Article article) {
        if (url == null || article.getUpdatedAt() == null) {
            return url;
        }
        return url + (url.contains("?") ? "&" : "?") + "v=" + article.getUpdatedAt().getEpochSecond();
    }

    /** {@code link_preview_options}: показать превью обложки крупным медиа и НАД текстом (Bot API 7.0+). */
    private Map<String, Object> linkPreviewOptions(String coverUrl) {
        Map<String, Object> options = new LinkedHashMap<>();
        options.put("url", coverUrl);
        options.put("prefer_large_media", true);
        options.put("show_above_text", true);
        return options;
    }

    /**
     * Абсолютный публичный URL обложки для превью-ссылки: Telegram для превью сам качает картинку по ссылке.
     * Обложка из S3 ({@code /s3/<key>}) лежит в WebP, а превью по WebP-ссылке Telegram не строит — пост
     * уходил без картинки (декабрь 2026). Поэтому отдаём её JPEG-адресом записи
     * ({@code /api/v2/articles/<url>/cover}, см. {@link ArticleCoverService}). Внешний абсолютный URL — как есть.
     * {@code null} — обложки нет либо {@code app.url} не публичный (localhost/без схемы): тогда превью не
     * применяем, уходим на фото с подписью.
     */
    private String coverUrl(Article article) {
        String previewImageUrl = article.getPreviewImageUrl();
        if (!StringUtils.hasText(previewImageUrl)) {
            return null;
        }
        if (previewImageUrl.startsWith("http://") || previewImageUrl.startsWith("https://")) {
            return previewImageUrl;
        }
        String base = publicBase();
        if (base == null || !StringUtils.hasText(article.getUrl())) {
            return null;
        }
        return base + "/api/v2/articles/" + article.getUrl() + "/cover";
    }

    /**
     * Публичная база адресов сайта ({@code app.url}, в проде {@code https://new.ttg.club}): с неё Telegram
     * сам качает и обложку {@code /s3/<key>}, и страницу Instant View. {@code null} — база не публичная
     * (localhost/без схемы, локальная разработка), туда робот Telegram не дойдёт.
     */
    private String publicBase() {
        String base = appUrl == null ? "" : appUrl.trim();
        if (!(base.startsWith("http://") || base.startsWith("https://")) || base.contains("localhost")) {
            return null;
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private SendOutcome send(String method, Map<String, Object> payload) {
        return sendBody(method, payload, MediaType.APPLICATION_JSON);
    }

    /**
     * Вызов Bot API с одним повтором при 429. Telegram в отказе сам называет паузу ({@code retry_after},
     * секунды) — если она короткая, пережидаем её и повторяем тут же. Ждать следующего тика нельзя
     * полагаться: при посте с карточкой ссылки Telegram отвечает 429, пока сам готовит превью страницы,
     * и к следующему тику (через минуту) всё начинается заново — новость так и не уходит.
     */
    private SendOutcome sendBody(String method, Object body, MediaType contentType) {
        SendOutcome outcome = sendOnce(method, body, contentType);
        Integer retryAfter = outcome.retryAfterSeconds();
        if (retryAfter == null || retryAfter > properties.getMaxRetryAfter().toSeconds()) {
            return outcome;
        }
        try {
            // +1 с запаса: retry_after целочисленный, ровно на границе Telegram ещё может отказать.
            Thread.sleep(retryAfter == 0 ? 0 : (retryAfter + 1) * 1000L);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return outcome;
        }
        return sendOnce(method, body, contentType);
    }

    private SendOutcome sendOnce(String method, Object body, MediaType contentType) {
        try {
            JsonNode response = telegramRestClient.post()
                    // Токен — часть пути (…/bot<token>/method). В шаблон не оборачиваем,
                    // чтобы ':' в токене не был percent-энкоднут.
                    .uri("/bot" + properties.getBotToken() + "/" + method)
                    .contentType(contentType)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            Long messageId = response != null ? response.path("result").path("message_id").asLong() : null;
            return new SendOutcome(SendResult.SENT, messageId, null);
        } catch (RestClientResponseException ex) {
            log.warn("Telegram {} вернул {}: {}", method, ex.getStatusCode(), ex.getResponseBodyAsString());
            if (ex.getStatusCode().value() == 429) {
                return new SendOutcome(SendResult.TRANSIENT, null, retryAfterSeconds(ex));
            }
            boolean retriable = ex.getStatusCode().is5xxServerError();
            return new SendOutcome(retriable ? SendResult.TRANSIENT : SendResult.REJECTED, null, null);
        } catch (RestClientException ex) {
            // Сеть/таймаут (в т.ч. потерянный ответ на уже доставленный запрос) — считаем временным.
            // Логируем причину (IOException), а НЕ ex.getMessage(): RestClient вшивает в него полный URL
            // запроса, а в пути — токен бота (…/bot<token>/…). Причина URL не содержит.
            Throwable cause = ex.getCause();
            log.warn("Не удалось вызвать Telegram {}: {}", method,
                    cause != null ? cause.getMessage() : ex.getClass().getSimpleName());
            return new SendOutcome(SendResult.TRANSIENT, null, null);
        }
    }

    /** Пауза из отказа 429 ({@code parameters.retry_after}, секунды); {@code null} — Telegram её не назвал. */
    private static Integer retryAfterSeconds(RestClientResponseException ex) {
        try {
            JsonNode retryAfter = ex.getResponseBodyAs(JsonNode.class).path("parameters").path("retry_after");
            return retryAfter.isInt() ? Math.max(0, retryAfter.asInt()) : null;
        } catch (RuntimeException parseFailure) {
            return null;
        }
    }

    /** Разметка описания: превью, если оно даёт непустой текст; иначе основной текст. */
    private String description(Article article) {
        return StringUtils.hasText(formatter.toPlain(article.getPreview()))
                ? article.getPreview()
                : article.getContent();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /**
     * Итог вызова Bot API: результат, id сообщения (при успехе отправки) и пауза, названная Telegram
     * в отказе 429 ({@code null} — отказа не было либо пауза не названа).
     */
    private record SendOutcome(SendResult result, Long messageId, Integer retryAfterSeconds) {
    }
}
