package club.ttg.dnd5.domain.article.service;

import club.ttg.dnd5.config.properties.DiscordProperties;
import club.ttg.dnd5.domain.article.model.Article;
import club.ttg.dnd5.domain.article.model.DiscordMention;
import club.ttg.dnd5.domain.common.validation.VideoUrls;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Отправляет и синхронизирует пост статьи / новости в Discord-канале через входящий вебхук.
 * <p>
 * Ничего не знает про БД и транзакции — только строит текст/пейлоад и делает HTTP-вызов. Пост — обычное
 * сообщение (не embed): жирный заголовок + текст в Discord-markdown (см. {@link DiscordMarkdownFormatter}),
 * обложку прикрепляем файлом из S3 (см. {@link ArticleImageSource}). Длинный пост не обрезается: первый кусок
 * (≤2000) идёт первым сообщением, остаток досылается отдельными сообщениями (≤2000), а обложка едет с
 * ПОСЛЕДНИМ из них — так картинка закрывает пост, а не разрывает текст в середине.
 * <p>
 * Пинг ({@link DiscordMention}) — выбор автора в админке: строка {@code @everyone} / упоминания роли идёт
 * первой строкой КАЖДОГО сообщения поста (хвост длинной новости читают отдельно от «шапки», поэтому звеним
 * в каждом), и ровно она разрешается в {@code allowed_mentions}. Всё остальное
 * ({@code @everyone}, роли и юзеры, случайно попавшие в текст новости) не звенит никогда.
 * <p>
 * Компактный пост ({@code discordCompact}) — выбор автора в админке: вместо анонса / текста новости уходит
 * отдельный короткий текст ({@code discordCompactText}), а последней строкой поста — ссылка на новость на
 * сайте. Пинг, заголовок и обложка — как у обычного поста.
 * <p>
 * Отправляем с {@code ?wait=true}, чтобы получить id сообщения (снежинку) — он нужен для правки
 * ({@code PATCH /messages/{id}}) и удаления ({@code DELETE /messages/{id}}). Итог отправки — явный статус,
 * чтобы планировщик отличал «повторить» (временный сбой) от «сдаться» (перманентный отказ Discord).
 */
@Slf4j
@RequiredArgsConstructor
@Component
public class DiscordPublisher {

    /** Лимит длины сообщения Discord (символы; считается по сырому тексту, включая markdown). */
    private static final int MESSAGE_LIMIT = 2000;

    /** Подпись ссылки на новость на сайте, которой заканчивается компактный пост. */
    private static final String READ_MORE_LABEL = "Подробнее читайте на сайте";

    /** Подпись перед ссылкой на ролик новости. */
    private static final String VIDEO_LABEL = "🎬 Видео:";

    /** Пустая строка между абзацами текста компактного поста. */
    private static final Pattern BLANK_LINE = Pattern.compile("\\R\\s*\\R");

    /** Итог одного вызова вебхука. */
    private enum SendResult {
        /** 2xx — отправлено. */
        SENT,
        /** 4xx (кроме 429) — запрос неверен навсегда (битая картинка/чат/сообщение удалено): повтор бесполезен. */
        REJECTED,
        /** 429/5xx/сеть/таймаут — временно: имеет смысл повторить. */
        TRANSIENT
    }

    /** Итог отправки нового поста (messageId — id ПЕРВОГО сообщения). */
    public record PublishResult(Status status, String messageId) {
        public enum Status { POSTED, RETRY, GIVE_UP }

        static PublishResult posted(String messageId) {
            return new PublishResult(Status.POSTED, messageId);
        }

        static PublishResult retry() {
            return new PublishResult(Status.RETRY, null);
        }

        static PublishResult giveUp() {
            return new PublishResult(Status.GIVE_UP, null);
        }
    }

    /** Итог синхронизации правки / удаления поста. */
    public enum EditResult { SYNCED, RETRY, GIVE_UP }

    private final RestClient discordRestClient;
    private final DiscordProperties properties;
    private final DiscordMarkdownFormatter formatter;
    private final ArticleImageSource imageSource;
    private final ObjectMapper objectMapper;

    /**
     * Отправляет новый пост в канал (при необходимости — несколькими сообщениями).
     */
    public PublishResult publish(Article article) {
        // Компактному посту есть что отправить всегда — его закрывает ссылка на сайт.
        if (!article.isDiscordCompact() && !StringUtils.hasText(article.getTitle())
                && !StringUtils.hasText(formatter.toPlain(description(article)))) {
            log.warn("Пустой заголовок и текст — пропускаю отправку {} в Discord", article.getUrl());
            return PublishResult.giveUp();
        }

        DiscordMention mention = effectiveMention(article);
        List<String> messages = buildMessages(article, mention);
        if (messages.isEmpty()) {
            // Ни заголовка, ни текста после рендера — постить нечего (страховка; обычно отсекается проверкой выше).
            return PublishResult.giveUp();
        }

        int last = messages.size() - 1;

        // Обложку читаем ДО первой отправки: временный сбой чтения из S3 пробрасывается наружу (планировщик
        // освободит запись и повторит), и пост не окажется отправленным наполовину и без картинки.
        // null — обложки нет (это не S3-путь или объекта нет): пост уйдёт текстом.
        byte[] cover = StringUtils.hasText(article.getPreviewImageUrl())
                ? imageSource.bytes(article.getPreviewImageUrl())
                : null;
        String coverName = cover != null ? imageSource.filename(article.getPreviewImageUrl()) : null;

        // Первое сообщение: именно его id мы храним (правка/удаление). Обложка едет с последним сообщением,
        // поэтому файлом первое уходит только тогда, когда оно же и последнее (пост из одного сообщения).
        SendOutcome first = null;
        if (cover != null && last == 0) {
            SendOutcome sent = sendMessageWithImage(messages.get(0), cover, coverName, mention);
            if (sent.result() == SendResult.TRANSIENT) {
                // Временный сбой (загрузка файла/сеть) — не теряем обложку, повторим весь пост.
                return PublishResult.retry();
            }
            if (sent.result() == SendResult.SENT) {
                first = sent;
            } else {
                log.info("Отправка обложки отклонена Discord для {} — отправляю текстом", article.getUrl());
            }
        }
        if (first == null) {
            first = sendMessage(messages.get(0), mention);
        }

        if (first.result() != SendResult.SENT) {
            return first.result() == SendResult.TRANSIENT ? PublishResult.retry() : PublishResult.giveUp();
        }
        String firstId = first.messageId();

        // Хвост — отдельными сообщениями (best-effort: если не ушло, пост неполный, но первое не дублируем).
        // Пинг звенит в каждом сообщении, обложка прикрепляется к последнему.
        for (int i = 1; i <= last; i++) {
            boolean withCover = cover != null && i == last;
            SendOutcome outcome = withCover
                    ? sendMessageWithImage(messages.get(i), cover, coverName, mention)
                    : sendMessage(messages.get(i), mention);
            if (withCover && outcome.result() == SendResult.REJECTED) {
                // Discord отверг именно файл (битая/слишком большая обложка) — досылаем последний кусок
                // текстом. На TRANSIENT так не делаем: сообщение могло уйти, а ответ потеряться — был бы дубль.
                log.info("Отправка обложки отклонена Discord для {} — досылаю последнее сообщение текстом",
                        article.getUrl());
                outcome = sendMessage(messages.get(i), mention);
            }
            if (outcome.result() != SendResult.SENT) {
                log.warn("Не отправлено хвостовое сообщение {}/{} для {} — пост неполный",
                        i, last, article.getUrl());
            }
        }
        return PublishResult.posted(firstId);
    }

    /**
     * Синхронизирует пост с обновлённой новостью: правит content ПЕРВОГО сообщения на месте. Вложение
     * (обложку) не трогаем — поле {@code attachments} не передаём, и Discord сохраняет уже загруженный файл.
     * Хвостовые сообщения многочастного поста правка тоже не трогает (правится только первое) — в том числе
     * последнее, к которому прикреплена обложка.
     */
    public EditResult editPost(Article article) {
        // Строку пинга в тексте сохраняем (иначе правка «съела» бы её из поста), но звенеть правке
        // не даём: allowed_mentions гасим полностью. Discord на PATCH разбирает упоминания заново и,
        // по своей же документации, без оглядки на исходный запрос — без явного запрета синхронизация
        // правки могла бы пингануть канал второй раз.
        List<String> messages = buildMessages(article, effectiveMention(article));
        if (messages.isEmpty()) {
            // Правка сделала запись пустой — пустой content Discord отвергнет, корректной альтернативы нет:
            // прекращаем попытки (планировщик снимет флаг dirty).
            return EditResult.GIVE_UP;
        }
        Map<String, Object> payload = messagePayload(messages.get(0), DiscordMention.NONE);
        return switch (send(HttpMethod.PATCH, messageUri(article.getDiscordMessageId()), payload,
                MediaType.APPLICATION_JSON).result()) {
            case SENT -> EditResult.SYNCED;
            case TRANSIENT -> EditResult.RETRY;
            // 4xx: сообщение удалено/нельзя изменить — прекращаем попытки.
            case REJECTED -> EditResult.GIVE_UP;
        };
    }

    /** Удаляет пост из канала (для удалённой с сайта новости). */
    public EditResult deletePost(Article article) {
        return switch (send(HttpMethod.DELETE, messageUri(article.getDiscordMessageId()), null, null).result()) {
            case SENT -> EditResult.SYNCED;
            case TRANSIENT -> EditResult.RETRY;
            // «Unknown Message» / нельзя удалить — считаем обработанным (больше не пытаемся).
            case REJECTED -> EditResult.GIVE_UP;
        };
    }

    /**
     * Собирает список сообщений: первое включает пинг (если выбран), жирный заголовок и первый кусок
     * описания (≤ MESSAGE_LIMIT), остальные — пинг и продолжение описания (≤ MESSAGE_LIMIT). У компактного
     * поста последнее сообщение закрывает ссылка на новость на сайте.
     */
    private List<String> buildMessages(Article article, DiscordMention mention) {
        String title = nullToEmpty(article.getTitle());
        // Заголовок — литеральный текст: экранируем markdown-метасимволы (в т.ч. `[`/`]`, чтобы `[текст](url)`
        // в названии не стал ссылкой), чтобы разметка в названии не ломала жирную «шапку» поста (тело,
        // наоборот, несёт намеренную разметку и не экранируется).
        String titleLine = StringUtils.hasText(title) ? "**" + escapeMarkdown(title) + "**" : "";
        // Пинг — отдельной строкой над текстом; в первом сообщении вместе с заголовком он образует «шапку».
        String mentionLine = mentionText(mention);
        // Ссылка на ролик — под заголовком и без <>: Discord сам развернёт под постом плеер/превью YouTube.
        String video = VideoUrls.normalize(article.getVideoUrl());
        String videoLine = video == null ? "" : VIDEO_LABEL + " " + video;
        String head = Stream.of(mentionLine, titleLine, videoLine)
                .filter(StringUtils::hasText)
                .collect(Collectors.joining("\n\n"));
        // Ссылка на сайт у компактного поста дописывается к последнему сообщению. Какой кусок окажется
        // последним, заранее не известно, поэтому место под неё оставляем в лимите каждого.
        // Записи нет на сайте — ссылка «подробнее на сайте» вела бы в пустоту.
        String readMore = article.isDiscordCompact() && isOnSite(article) ? readMoreLine(article) : "";
        int firstBodyLimit = Math.max(0, MESSAGE_LIMIT - headLength(head) - headLength(readMore));
        // «Шапка» хвостовых сообщений — один пинг, и под него тоже нужно оставить место в лимите.
        int restBodyLimit = Math.max(0, MESSAGE_LIMIT - headLength(mentionLine) - headLength(readMore));
        List<String> bodyChunks = formatter.toMarkdownChunks(description(article), firstBodyLimit, restBodyLimit);

        List<String> messages = new ArrayList<>();
        String firstBody = bodyChunks.isEmpty() ? "" : bodyChunks.get(0);
        String first = withHead(head, firstBody);
        // Пустое первое сообщение не шлём (Discord отвергнет content=""): если заголовок пуст и первый
        // кусок описания «отложен» (пустой), пост начнётся с первого непустого куска.
        if (StringUtils.hasText(first)) {
            messages.add(first);
        }
        for (int i = 1; i < bodyChunks.size(); i++) {
            if (StringUtils.hasText(bodyChunks.get(i))) {
                messages.add(withHead(mentionLine, bodyChunks.get(i)));
            }
        }
        if (StringUtils.hasText(readMore)) {
            int last = messages.size() - 1;
            if (last < 0) {
                messages.add(readMore);
            } else {
                messages.set(last, messages.get(last) + "\n\n" + readMore);
            }
        }
        return messages;
    }

    /**
     * Строка, которой заканчивается компактный пост: подпись и адрес новости на сайте. Адрес — в {@code <>}:
     * Discord не разворачивает под постом карточку-превью страницы (обложка у поста и так прикреплена).
     */
    private static boolean isOnSite(Article article) {
        return article.isPublishToSite() || article.isAccessibleByLink();
    }

    private String readMoreLine(Article article) {
        return READ_MORE_LABEL + ": <" + formatter.articleUrl(article.getUrl()) + ">";
    }

    /** «Шапка» и текст сообщения через пустую строку; пустая часть просто выпадает. */
    private static String withHead(String head, String body) {
        if (!StringUtils.hasText(head)) {
            return body;
        }
        return StringUtils.hasText(body) ? head + "\n\n" + body : head;
    }

    /** Сколько символов лимита съедает «шапка» — вместе с пустой строкой под ней. */
    private static int headLength(String head) {
        return StringUtils.hasText(head) ? head.length() + 2 : 0;
    }

    private SendOutcome sendMessageWithImage(String content, byte[] image, String filename, DiscordMention mention) {
        MultipartBodyBuilder builder = new MultipartBodyBuilder();
        // Текст и настройки — JSON-частью payload_json, картинка — отдельным файлом (files[0]).
        builder.part("payload_json", toJson(messagePayload(content, mention)), MediaType.APPLICATION_JSON);
        builder.part("files[0]", new ByteArrayResource(image) {
            @Override
            public String getFilename() {
                return filename;
            }
        });
        return send(HttpMethod.POST, sendUri(), builder.build(), MediaType.MULTIPART_FORM_DATA);
    }

    private SendOutcome sendMessage(String content, DiscordMention mention) {
        return send(HttpMethod.POST, sendUri(), messagePayload(content, mention), MediaType.APPLICATION_JSON);
    }

    private Map<String, Object> messagePayload(String content, DiscordMention mention) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("content", content);
        payload.put("allowed_mentions", allowedMentions(mention));
        return payload;
    }

    /**
     * Кому разрешено звенеть. По умолчанию — никому: {@code parse: []} гасит {@code @everyone}/{@code @here}
     * и роли, случайно попавшие в текст новости. Разрешаем ровно то, что выбрано в админке: либо
     * {@code @everyone}, либо одну конкретную роль (её id — явным списком, прочие роли в тексте молчат).
     */
    private Map<String, Object> allowedMentions(DiscordMention mention) {
        if (mention == DiscordMention.EVERYONE) {
            return Map.of("parse", List.of("everyone"));
        }
        if (mention == DiscordMention.SERVER) {
            // "roles" в parse и явный список ролей взаимоисключающи — поэтому parse пустой.
            return Map.of("parse", List.of(), "roles", List.of(properties.getServerRoleId()));
        }
        return Map.of("parse", List.of());
    }

    /**
     * Пинг, который реально отправим: выбранный в админке, но {@code SERVER} без настроенного id роли
     * деградирует до «без пинга» — публикацию из-за этого не роняем и не звеним не тем.
     */
    private DiscordMention effectiveMention(Article article) {
        DiscordMention mention = article.getDiscordMention();
        if (mention == null) {
            return DiscordMention.NONE;
        }
        if (mention == DiscordMention.SERVER && !isRoleId(properties.getServerRoleId())) {
            // Не задан или задан не снежинкой (напр. вписали название роли): Discord отверг бы запрос
            // целиком (400), и новость не ушла бы вовсе — лучше опубликовать без пинга.
            log.warn("Для {} выбран пинг роли, но discord.server-role-id пуст или не id роли — публикую без пинга",
                    article.getUrl());
            return DiscordMention.NONE;
        }
        return mention;
    }

    /** id роли Discord — снежинка (только цифры). */
    private static boolean isRoleId(String value) {
        return StringUtils.hasText(value) && value.chars().allMatch(Character::isDigit);
    }

    /** Текст пинга в начале первого сообщения поста. Пусто — без пинга. */
    private String mentionText(DiscordMention mention) {
        return switch (mention) {
            case EVERYONE -> "@everyone";
            case SERVER -> "<@&" + properties.getServerRoleId() + ">";
            case NONE -> "";
        };
    }

    private SendOutcome send(HttpMethod method, URI uri, Object body, MediaType contentType) {
        try {
            RestClient.RequestBodySpec request = discordRestClient.method(method).uri(uri);
            RestClient.ResponseSpec response = body != null
                    ? request.contentType(contentType).body(body).retrieve()
                    : request.retrieve();
            JsonNode json = response.body(JsonNode.class);
            // Discord возвращает id сообщения строкой (снежинка) — на POST ?wait=true и на PATCH.
            String messageId = json != null ? json.path("id").asText(null) : null;
            return new SendOutcome(SendResult.SENT, messageId);
        } catch (RestClientResponseException ex) {
            log.warn("Discord {} вернул {}: {}", method, ex.getStatusCode(), ex.getResponseBodyAsString());
            boolean retriable = ex.getStatusCode().value() == 429 || ex.getStatusCode().is5xxServerError();
            return new SendOutcome(retriable ? SendResult.TRANSIENT : SendResult.REJECTED, null);
        } catch (RestClientException ex) {
            // Сеть/таймаут (в т.ч. потерянный ответ на уже доставленный запрос) — считаем временным.
            // Логируем причину (IOException), а НЕ ex.getMessage(): RestClient вшивает в него полный URL
            // запроса, а весь URL вебхука (вместе с токеном) — это целиком секрет доступа к каналу.
            Throwable cause = ex.getCause();
            log.warn("Не удалось вызвать Discord {}: {}", method,
                    cause != null ? cause.getMessage() : ex.getClass().getSimpleName());
            return new SendOutcome(SendResult.TRANSIENT, null);
        }
    }

    /** Адрес отправки нового сообщения: сам вебхук с {@code ?wait=true} (чтобы вернулся id сообщения). */
    private URI sendUri() {
        return URI.create(properties.getWebhookUrl() + "?wait=true");
    }

    /** Адрес правки/удаления конкретного сообщения вебхука. */
    private URI messageUri(String messageId) {
        return URI.create(properties.getWebhookUrl() + "/messages/" + messageId);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Не удалось сериализовать пейлоад Discord", ex);
        }
    }

    /**
     * Разметка описания: у компактного поста — его отдельный текст; иначе превью, если оно даёт непустой
     * текст, либо основной текст.
     */
    private String description(Article article) {
        if (article.isDiscordCompact()) {
            return compactMarkup(article.getDiscordCompactText());
        }
        return StringUtils.hasText(formatter.toPlain(article.getPreview()))
                ? article.getPreview()
                : article.getContent();
    }

    /**
     * Текст компактного поста (обычный текст из поля в админке) → хранимая форма разметки: JSON-массив
     * абзацев, разделённых пустой строкой. Строкой как есть форматтеру его не отдаём: текст, который
     * начинается с фразы в кавычках ({@code "Бестиарий" обновлён…}), разбирается как JSON-строка и
     * урезается до этой фразы. {@code null} — текста нет.
     */
    private String compactMarkup(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        List<String> paragraphs = BLANK_LINE.splitAsStream(text.strip())
                .map(String::strip)
                .filter(StringUtils::hasText)
                .toList();
        return toJson(paragraphs);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    /**
     * Экранирует markdown-метасимволы Discord обратным слэшем — для литерального текста (заголовок),
     * который не должен интерпретироваться как разметка. Аналог {@code escape()} в TelegramPublisher.
     */
    private static String escapeMarkdown(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' || c == '*' || c == '_' || c == '~' || c == '|' || c == '`' || c == '>'
                    || c == '[' || c == ']') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /** Итог вызова вебхука: результат и id сообщения (при успехе отправки). */
    private record SendOutcome(SendResult result, String messageId) {
    }
}
