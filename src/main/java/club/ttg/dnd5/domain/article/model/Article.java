package club.ttg.dnd5.domain.article.model;

import club.ttg.dnd5.domain.common.model.Timestamped;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;


@Getter
@Setter
@NoArgsConstructor
@Entity
// UPDATE только по реально изменённым колонкам: правка новости не должна затирать telegram_*/discord_*/vk_*
// поля, которыми асинхронно владеют планировщики публикации (claim / message_id / dirty).
@DynamicUpdate
@Table(name = "article",
        indexes = {
                @Index(name = "article_url_index", columnList = "url", unique = true)
        })
public class Article extends Timestamped {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String url;

    private String title;

    private String previewImageUrl;

    /**
     * Ссылка на ролик YouTube или ВК Видео. На сайте плеер показывается вместо обложки,
     * обложка ({@code previewImageUrl}) остаётся его заставкой. NULL — видео нет.
     */
    @Column(length = 512)
    private String videoUrl;

    @Column(columnDefinition = "TEXT")
    private String content;

    private Instant publishDateTime;

    @Column(columnDefinition = "TEXT")
    private String preview;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ArticleType type;

    @Column(nullable = false)
    private boolean deleted;

    /**
     * Черновик: никогда не публиковалась. Не видна на сайте, по ссылке недоступна.
     */
    @Column(nullable = false)
    private boolean draft;

    /**
     * Флаг публикации (активности): для опубликованной записи — включена ли она
     * в общий доступ. false = снята с публикации (неактивна).
     */
    @Column(nullable = false)
    private boolean active;

    /**
     * Доступность по прямой ссылке: если true, запись можно открыть по url,
     * даже когда она не в общем доступе (актуально для неактивной записи).
     */
    @Column(nullable = false)
    private boolean accessibleByLink;

    /**
     * Показывать ли запись на сайте (лента, страница новости). false — запись живёт только в
     * соцсетях (Telegram, Discord, VK): уходит туда по своим галочкам как обычно, но в ленту сайта
     * не попадает и по адресу на сайте не открывается (если не включён {@code accessibleByLink}).
     * По умолчанию true.
     */
    @Column(nullable = false)
    private boolean publishToSite = true;

    /**
     * Пожелание автора отправить запись в Telegram-канал. Управляется галочкой в админке.
     * Постится только при publishToTelegram=true И включённой глобально интеграции, один раз
     * при попадании записи в общий доступ (см. {@code telegramPostedAt}).
     */
    @Column(nullable = false)
    private boolean publishToTelegram;

    /**
     * Момент отправки записи в Telegram-канал. NULL — ещё не отправлена.
     * Служит флагом идемпотентности: планировщик постит запись один раз и проставляет время,
     * поэтому повторное сохранение/редактирование или снятие-и-возврат публикации не дублируют пост.
     */
    private Instant telegramPostedAt;

    /**
     * id сообщения в Telegram-канале. Заполняется после успешной отправки, нужен для правки поста
     * при редактировании новости. NULL — пост в канал ещё не ушёл.
     */
    private Long telegramMessageId;

    /**
     * id хвостовых сообщений многочастного поста (CSV): когда длинная новость не влезла в одно сообщение,
     * продолжение уходит отдельными сообщениями. Нужны, чтобы при удалении новости убрать из канала ВЕСЬ
     * пост, а не только первое (с картинкой). NULL/пусто — пост уместился в одно сообщение.
     */
    private String telegramTailMessageIds;

    /**
     * Пост в канале отправлен как фото (с обложкой). Тогда при синхронизации правим caption,
     * иначе — text (Telegram различает editMessageCaption и editMessageText).
     */
    @Column(nullable = false)
    private boolean telegramPhoto;

    /**
     * Новость изменена после отправки в канал — планировщик синхронизирует пост (editMessage) и снимет флаг.
     */
    @Column(nullable = false)
    private boolean telegramDirty;

    /**
     * Вид поста в Telegram-канале: карточка Instant View или полный текст (как было раньше).
     * Управляется выбором в админке. NULL (записи до миграции) читается как
     * {@link TelegramPostFormat#INSTANT_VIEW} — вид как прежде определяет только конфиг.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private TelegramPostFormat telegramFormat;

    /**
     * Добавить к компактному посту ({@link TelegramPostFormat#INSTANT_VIEW}) короткое описание —
     * выжимку новости под карточкой. Управляется галочкой в админке. При {@code false} пост уходит
     * как прежде: одна карточка без текста. В виде {@link TelegramPostFormat#FULL_TEXT} не учитывается —
     * там весь текст и так в посте.
     */
    @Column(nullable = false)
    private boolean telegramSummaryEnabled;

    /**
     * Текст короткой выжимки под карточкой Instant View. Хранится как разметка новости
     * (те же {@code {@...}}-маркеры), в пост уходит Telegram-HTML. Учитывается только при
     * {@code telegramSummaryEnabled=true} и виде {@link TelegramPostFormat#INSTANT_VIEW}.
     */
    @Column(columnDefinition = "TEXT")
    private String telegramSummary;

    /**
     * Пожелание автора отправить запись в Discord-канал. Управляется галочкой в админке.
     * Постится только при publishToDiscord=true И включённой глобально интеграции (задан webhook),
     * один раз при попадании записи в общий доступ (см. {@code discordPostedAt}). Независима от Telegram.
     */
    @Column(nullable = false)
    private boolean publishToDiscord;

    /**
     * Момент отправки записи в Discord-канал. NULL — ещё не отправлена.
     * Служит флагом идемпотентности: планировщик постит запись один раз и проставляет время,
     * поэтому повторное сохранение/редактирование или снятие-и-возврат публикации не дублируют пост.
     */
    private Instant discordPostedAt;

    /**
     * id сообщения в Discord-канале (снежинка). Заполняется после успешной отправки, нужен для правки
     * и удаления поста. Строка, а не число: снежинка приходит строкой в JSON и используется как сегмент
     * пути вебхука ({@code /messages/{id}}). NULL — пост в канал ещё не ушёл.
     */
    @Column(length = 32)
    private String discordMessageId;

    /**
     * Новость изменена после отправки в канал — планировщик синхронизирует пост (editMessage) и снимет флаг.
     */
    @Column(nullable = false)
    private boolean discordDirty;

    /**
     * Пинг участников канала при публикации в Discord. Управляется выбором в админке.
     * NULL (записи до миграции) читается как {@link DiscordMention#NONE} — без пинга.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private DiscordMention discordMention;

    /**
     * Компактный пост в Discord: вместо анонса / текста новости уходит {@code discordCompactText}, а в конце
     * поста — ссылка «Подробнее читайте на сайте». Управляется переключателем в админке. При {@code false}
     * пост уходит как прежде — полным текстом.
     */
    @Column(nullable = false)
    private boolean discordCompact;

    /**
     * Текст компактного поста в Discord. Обычный текст (в админке — текстовое поле): переносы строк
     * сохраняются, работают markdown-выделение и маркеры {@code {@...}}. Учитывается только при
     * {@code discordCompact=true}; пустой — в посте останутся заголовок и ссылка на сайт.
     */
    @Column(columnDefinition = "TEXT")
    private String discordCompactText;

    /**
     * Пожелание автора отправить запись на стену сообщества ВКонтакте. Управляется галочкой в админке.
     * Постится только при publishToVk=true И включённой глобально интеграции (заданы токен и id сообщества),
     * один раз при попадании записи в общий доступ (см. {@code vkPostedAt}). Независима от Telegram и Discord.
     */
    @Column(nullable = false)
    private boolean publishToVk;

    /**
     * Момент отправки записи на стену VK. NULL — ещё не отправлена.
     * Служит флагом идемпотентности: планировщик постит запись один раз и проставляет время,
     * поэтому повторное сохранение/редактирование или снятие-и-возврат публикации не дублируют пост.
     */
    private Instant vkPostedAt;

    /**
     * id поста на стене сообщества (числовой post_id). Заполняется после успешной отправки, нужен для правки
     * ({@code wall.edit}) и удаления ({@code wall.delete}) поста. NULL — пост на стену ещё не ушёл.
     */
    private Long vkPostId;

    /**
     * Строка вложения-обложки поста ({@code photo<owner_id>_<id>}). Заполняется, если пост ушёл с обложкой:
     * пере-передаётся в {@code wall.edit}, чтобы правка текста не убрала фото. NULL — пост без обложки.
     */
    @Column(length = 64)
    private String vkAttachment;

    /**
     * Новость изменена после отправки на стену — планировщик синхронизирует пост (wall.edit) и снимет флаг.
     */
    @Column(nullable = false)
    private boolean vkDirty;

    /**
     * Теги записи (лор, механика, местность и т.д.) — произвольный набор для фильтрации в листинге.
     * Хранятся нормализованными (см. {@link ArticleTags#normalize}), отдаются по алфавиту.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "article_tag", joinColumns = @JoinColumn(name = "article_id"))
    @Column(name = "tag", length = ArticleTags.MAX_LENGTH, nullable = false)
    @OrderBy
    @BatchSize(size = 50)
    private Set<String> tags = new LinkedHashSet<>();

    /**
     * Вычисляемый статус: черновик / запланирована / активна / только в соцсетях / неактивна.
     */
    @Transient
    public ArticleStatus getStatus() {
        if (draft) {
            return ArticleStatus.DRAFT;
        }
        if (!active) {
            return ArticleStatus.INACTIVE;
        }
        if (publishDateTime != null && publishDateTime.isAfter(Instant.now())) {
            return ArticleStatus.SCHEDULED;
        }
        if (!publishToSite) {
            return ArticleStatus.SOCIAL_ONLY;
        }
        return ArticleStatus.ACTIVE;
    }
}
