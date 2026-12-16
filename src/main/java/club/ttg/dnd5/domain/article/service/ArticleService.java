package club.ttg.dnd5.domain.article.service;

import club.ttg.dnd5.domain.article.model.Article;
import club.ttg.dnd5.domain.article.model.ArticleSorting;
import club.ttg.dnd5.domain.article.model.ArticleTags;
import club.ttg.dnd5.domain.article.model.ArticleType;
import club.ttg.dnd5.domain.article.repository.ArticleRepository;
import club.ttg.dnd5.domain.article.rest.dto.ArticleDetailedResponse;
import club.ttg.dnd5.domain.article.rest.dto.ArticleRequest;
import club.ttg.dnd5.domain.article.rest.dto.ArticleShortResponse;
import club.ttg.dnd5.domain.article.rest.mapper.ArticleMapper;
import club.ttg.dnd5.domain.common.rest.dto.rating.RatingResponse;
import club.ttg.dnd5.domain.common.service.RatingService;
import club.ttg.dnd5.domain.common.validation.VideoUrls;
import club.ttg.dnd5.domain.filter.rest.dto.FilterMetadataResponse;
import club.ttg.dnd5.domain.filter.rest.dto.SupportsConfig;
import club.ttg.dnd5.domain.revision.model.RevisionOperation;
import club.ttg.dnd5.domain.revision.service.EntityRevisionService;
import club.ttg.dnd5.exception.EntityExistException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@RequiredArgsConstructor
@Service
public class ArticleService {

    public static final String REVISION_ENTITY_TYPE = "article";

    /**
     * Раздел общей таблицы рейтинга для записей (тот же ключ шлёт виджет рейтинга на фронте).
     */
    public static final String RATING_SECTION = "articles";

    /**
     * Заглушка для {@code IN} без выбранных тегов: пустой список в запросе не передаём.
     */
    private static final List<String> NO_TAGS = List.of("");

    private static final int DEFAULT_SEARCH_SIZE = 10;

    /** Ключ группы тегов в фильтре листинга — совпадает с параметром {@code tags} поиска. */
    private static final String TAGS_FILTER_KEY = "tags";

    private final ArticleRepository articleRepository;
    private final ArticleMapper articleMapper;
    private final EntityRevisionService revisionService;
    private final RatingService ratingService;

    @Transactional
    public String save(ArticleRequest request) {
        validateUrlNonExistence(request.getUrl());

        Article toSave = articleMapper.toEntity(request);
        toSave.setVideoUrl(VideoUrls.normalize(request.getVideoUrl()));
        applyPublication(toSave, request);
        applyTags(toSave, request);

        Article saved = articleRepository.save(toSave);
        revisionService.record(REVISION_ENTITY_TYPE, saved.getUrl(), RevisionOperation.CREATE,
                findFormByUrl(saved.getUrl()));
        return saved.getUrl();
    }

    @Transactional
    public String update(String url, ArticleRequest request) {
        Article toUpdate = getByUrl(url);

        if (!url.equals(request.getUrl())) {
            validateUrlNonExistence(request.getUrl());
        }

        articleMapper.updateEntity(toUpdate, request);
        toUpdate.setVideoUrl(VideoUrls.normalize(request.getVideoUrl()));
        applyPublication(toUpdate, request);
        applyTags(toUpdate, request);

        // Занята под отправку или уже отправлена в канал (и всё ещё помечена к публикации) — пометить на
        // синхронизацию. Учитываем telegramPostedAt (claim), чтобы правка в окне ПЕРВОЙ отправки не потерялась:
        // тогда message_id ещё null, но claim уже стоит, и после отправки поллер синхронизирует свежий текст.
        boolean claimedOrPosted = toUpdate.getTelegramPostedAt() != null || toUpdate.getTelegramMessageId() != null;
        if (claimedOrPosted && toUpdate.isPublishToTelegram()) {
            toUpdate.setTelegramDirty(true);
        }

        // То же для Discord: занята под отправку или уже отправлена (и всё ещё помечена к публикации) —
        // пометить на синхронизацию. Независимо от Telegram.
        boolean discordClaimedOrPosted = toUpdate.getDiscordPostedAt() != null || toUpdate.getDiscordMessageId() != null;
        if (discordClaimedOrPosted && toUpdate.isPublishToDiscord()) {
            toUpdate.setDiscordDirty(true);
        }

        // То же для VK: занята под отправку или уже отправлена (и всё ещё помечена к публикации) —
        // пометить на синхронизацию. Независимо от Telegram и Discord.
        boolean vkClaimedOrPosted = toUpdate.getVkPostedAt() != null || toUpdate.getVkPostId() != null;
        if (vkClaimedOrPosted && toUpdate.isPublishToVk()) {
            toUpdate.setVkDirty(true);
        }

        String savedUrl = articleRepository.save(toUpdate).getUrl();
        revisionService.record(REVISION_ENTITY_TYPE, savedUrl, RevisionOperation.UPDATE, findFormByUrl(savedUrl));
        return savedUrl;
    }

    /**
     * Переносит теги из запроса в нормализованном виде. Коллекцию меняем на месте: Hibernate
     * отслеживает её как element collection управляемой сущности.
     */
    private void applyTags(Article article, ArticleRequest request) {
        article.getTags().clear();
        article.getTags().addAll(ArticleTags.normalize(request.getTags()));
    }

    /**
     * Переносит флаги публикации в поля сущности.
     * draft=true — черновик: не публична, не активна; дату можно сохранить на будущее.
     * draft=false — опубликована: active=true — активна (будущая дата = запланирована; если дата не задана
     * и её ещё нет — ставим «сейчас»); active=false — неактивна (снята с сайта, дату публикации не трогаем).
     * Черновик и активность/неактивность — независимые оси: неактивная запись остаётся опубликованной.
     */
    private void applyPublication(Article article, ArticleRequest request) {
        if (request.isDraft()) {
            article.setPublishToSite(!Boolean.FALSE.equals(request.getPublishToSite()));
            article.setDraft(true);
            article.setActive(false);
            article.setPublishDateTime(request.getPublishDateTime());
            return;
        }
        article.setDraft(false);
        article.setActive(request.isActive());
        article.setPublishToSite(!Boolean.FALSE.equals(request.getPublishToSite()));
        if (request.isActive()) {
            if (request.getPublishDateTime() != null) {
                article.setPublishDateTime(request.getPublishDateTime());
            } else if (article.getPublishDateTime() == null) {
                article.setPublishDateTime(Instant.now());
            }
        }
    }

    /**
     * Пытается занять запись под отправку в Telegram (см. {@link ArticleRepository#claimForTelegram}).
     * Короткая отдельная транзакция ДО сетевого вызова.
     *
     * @return {@code true}, если заняли (можно отправлять); {@code false}, если уже занята.
     */
    @Transactional
    public boolean claimTelegramPost(UUID id, Instant when) {
        return articleRepository.claimForTelegram(id, when) == 1;
    }

    /**
     * Освобождает ранее занятую запись после неуспешной отправки — чтобы повторить на следующем тике.
     */
    @Transactional
    public void releaseTelegramPost(UUID id) {
        articleRepository.releaseTelegramClaim(id);
    }

    /**
     * Фиксирует успешную отправку в Telegram: id первого поста в канале, id хвостовых сообщений (CSV,
     * {@code null} — пост в одно сообщение) и тип (фото/текст).
     */
    @Transactional
    public void markTelegramSent(UUID id, Long messageId, String tailMessageIds, boolean photo) {
        articleRepository.markTelegramSent(id, messageId, tailMessageIds, photo);
    }

    /**
     * Снимает флаг правки после синхронизации — только если запись не изменилась с момента загрузки
     * (updatedAt совпадает). Иначе правку, прилетевшую во время отправки, не теряем: флаг остаётся.
     */
    @Transactional
    public void clearTelegramDirty(UUID id, Instant updatedAt) {
        articleRepository.clearTelegramDirtyIfUnchanged(id, updatedAt);
    }

    /**
     * Сбрасывает состояние отправки в Telegram после удаления поста из канала.
     */
    @Transactional
    public void clearTelegramPost(UUID id) {
        articleRepository.clearTelegramPost(id);
    }

    /**
     * Пытается занять запись под отправку в Discord (см. {@link ArticleRepository#claimForDiscord}).
     * Короткая отдельная транзакция ДО сетевого вызова.
     *
     * @return {@code true}, если заняли (можно отправлять); {@code false}, если уже занята.
     */
    @Transactional
    public boolean claimDiscordPost(UUID id, Instant when) {
        return articleRepository.claimForDiscord(id, when) == 1;
    }

    /**
     * Освобождает ранее занятую запись после неуспешной отправки — чтобы повторить на следующем тике.
     */
    @Transactional
    public void releaseDiscordPost(UUID id) {
        articleRepository.releaseDiscordClaim(id);
    }

    /**
     * Фиксирует успешную отправку в Discord: id поста в канале.
     */
    @Transactional
    public void markDiscordSent(UUID id, String messageId) {
        articleRepository.markDiscordSent(id, messageId);
    }

    /**
     * Снимает флаг правки после синхронизации — только если запись не изменилась с момента загрузки
     * (updatedAt совпадает). Иначе правку, прилетевшую во время отправки, не теряем: флаг остаётся.
     */
    @Transactional
    public void clearDiscordDirty(UUID id, Instant updatedAt) {
        articleRepository.clearDiscordDirtyIfUnchanged(id, updatedAt);
    }

    /**
     * Сбрасывает состояние отправки в Discord после удаления поста из канала.
     */
    @Transactional
    public void clearDiscordPost(UUID id) {
        articleRepository.clearDiscordPost(id);
    }

    /**
     * Пытается занять запись под отправку в VK (см. {@link ArticleRepository#claimForVk}).
     * Короткая отдельная транзакция ДО сетевого вызова.
     *
     * @return {@code true}, если заняли (можно отправлять); {@code false}, если уже занята.
     */
    @Transactional
    public boolean claimVkPost(UUID id, Instant when) {
        return articleRepository.claimForVk(id, when) == 1;
    }

    /**
     * Освобождает ранее занятую запись после неуспешной отправки — чтобы повторить на следующем тике.
     */
    @Transactional
    public void releaseVkPost(UUID id) {
        articleRepository.releaseVkClaim(id);
    }

    /**
     * Фиксирует успешную отправку в VK: id поста на стене и строку вложения-обложки.
     */
    @Transactional
    public void markVkSent(UUID id, Long postId, String attachment) {
        articleRepository.markVkSent(id, postId, attachment);
    }

    /**
     * Сохраняет строку вложения-обложки, залитой при синхронизации правки (пост изначально ушёл текстом,
     * обложку добавили позже). Отдельная короткая транзакция; {@code updatedAt} не трогает — чтобы не сорвать
     * compare-and-clear флага {@code vkDirty}.
     */
    @Transactional
    public void saveVkAttachment(UUID id, String attachment) {
        articleRepository.updateVkAttachment(id, attachment);
    }

    /**
     * Помечает запись на синхронизацию поста ВК: пост ушёл на стену текстом, хотя обложка у записи есть —
     * следующий тик {@code syncEdited} дольёт её через {@code wall.edit}. Перманентный отказ ВК цикла не
     * создаёт: синхронизация завершится, и {@link #clearVkDirty} снимет флаг.
     */
    @Transactional
    public void markVkDirty(UUID id) {
        articleRepository.markVkDirty(id);
    }

    /**
     * Снимает флаг правки после синхронизации — только если запись не изменилась с момента загрузки
     * (updatedAt совпадает). Иначе правку, прилетевшую во время отправки, не теряем: флаг остаётся.
     */
    @Transactional
    public void clearVkDirty(UUID id, Instant updatedAt) {
        articleRepository.clearVkDirtyIfUnchanged(id, updatedAt);
    }

    /**
     * Сбрасывает состояние отправки в VK после удаления поста со стены.
     */
    @Transactional
    public void clearVkPost(UUID id) {
        articleRepository.clearVkPost(id);
    }

    public boolean existsByUrl(String url) {
        return articleRepository.existsByUrl(url);
    }

    public void validateUrlNonExistence(String url) {
        if (existsByUrl(url)) {
            throw new EntityExistException(String.format("Статья / новость с url %s уже существует", url));
        }
    }

    public void validateUrlExistence(String url) {
        if (!existsByUrl(url)) {
            throw new EntityNotFoundException(String.format("Статья / новость с url %s не существует", url));
        }
    }

    public Article getByUrl(String url) {
        return articleRepository.findByUrl(url)
                .orElseThrow(() -> new EntityNotFoundException(String.format("Статья / новость с url %s не существует", url)));
    }

    /**
     * Публичная выдача на сайте: возвращает запись только если она не удалена, уже опубликована и
     * показывается на сайте (запись «только в соцсетях» — лишь при включённом accessibleByLink).
     */
    public ArticleDetailedResponse findByUrl(String url) {
        Article article = articleRepository.findAccessibleOnSiteByUrl(url, Instant.now())
                .orElseThrow(() -> new EntityNotFoundException(String.format("Статья / новость с url %s не существует", url)));
        return articleMapper.toDetailedResponse(article);
    }

    public ArticleRequest findFormByUrl(String url) {
        return articleMapper.toRequest(getByUrl(url));
    }

    public ArticleDetailedResponse preview(ArticleRequest request) {
        Article entity = articleMapper.toEntity(request);
        entity.setVideoUrl(VideoUrls.normalize(request.getVideoUrl()));
        applyPublication(entity, request);
        applyTags(entity, request);
        Instant now = Instant.now();
        entity.setId(new UUID(0L, 0L));
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return articleMapper.toDetailedResponse(entity);
    }

    @Transactional
    public String delete(String url) {
        Article toDelete = getByUrl(url);
        toDelete.setDeleted(true);
        String savedUrl = articleRepository.save(toDelete).getUrl();
        revisionService.record(REVISION_ENTITY_TYPE, savedUrl, RevisionOperation.DELETE, findFormByUrl(savedUrl));
        return savedUrl;
    }


    /**
     * Публичная лента: фильтр по типу, подстроке заголовка и тегам (запись подходит, если у неё есть
     * хотя бы один из выбранных тегов), сортировка по дате выхода (по умолчанию), названию или рейтингу.
     * Каждой записи проставляется её рейтинг.
     */
    public List<ArticleShortResponse> searchPublished(Integer cnt, ArticleType type, String search,
                                                      Collection<String> tags, ArticleSorting sorting) {
        Set<String> normalizedTags = ArticleTags.normalize(tags);
        ArticleSorting effectiveSorting = sorting == null ? ArticleSorting.DATE : sorting;
        List<ArticleShortResponse> articles = articleMapper.toShortResponseList(
                articleRepository.findPublished(Instant.now(), type, toLikePattern(search),
                        !normalizedTags.isEmpty(), normalizedTags.isEmpty() ? NO_TAGS : normalizedTags,
                        effectiveSorting.name(), RATING_SECTION, toLimit(cnt)));

        Map<String, RatingResponse> ratings = ratingService.getRatings(RATING_SECTION,
                articles.stream().map(ArticleShortResponse::getUrl).toList());
        articles.forEach(article -> article.setRating(ratings.get(article.getUrl())));
        return articles;
    }

    /**
     * Теги опубликованных записей (опционально — одного типа), по алфавиту.
     */
    public List<String> findPublishedTags(ArticleType type) {
        return articleRepository.findPublishedTags(Instant.now(), type);
    }

    /**
     * Метаданные фильтра листинга в общем формате разделов: одна группа «Теги»
     * с тегами опубликованных записей. Ключ группы совпадает с параметром
     * {@code tags} поиска. Источников у записей нет, поэтому {@code sources} не заполняется.
     */
    public FilterMetadataResponse getFilterMetadata(ArticleType type) {
        List<String> tags = findPublishedTags(type);
        if (tags.isEmpty()) {
            return FilterMetadataResponse.builder().filters(List.of()).build();
        }
        FilterMetadataResponse.FilterGroupMeta tagGroup = FilterMetadataResponse.FilterGroupMeta.builder()
                .key(TAGS_FILTER_KEY)
                .name("Теги")
                .supports(SupportsConfig.builder().mode(false).union(false).build())
                .values(tags.stream()
                        .map(tag -> FilterMetadataResponse.FilterValueMeta.builder()
                                .id(tag)
                                .value(tag)
                                .name(tag)
                                .build())
                        .toList())
                .build();
        return FilterMetadataResponse.builder().filters(List.of(tagGroup)).build();
    }

    public List<ArticleShortResponse> searchUnpublished(Integer cnt, ArticleType type, String search) {
        return articleMapper.toShortResponseList(
                articleRepository.findUnpublished(Instant.now(), type, toLikePattern(search), toLimit(cnt)));
    }

    private Limit toLimit(Integer cnt) {
        return Optional.ofNullable(cnt)
                .map(Limit::of)
                .orElseGet(() -> Limit.of(DEFAULT_SEARCH_SIZE));
    }

    /**
     * Готовый LIKE-шаблон в нижнем регистре: "%" — без фильтра (совпадает со всеми заголовками),
     * иначе "%<текст>%". Всегда непустая строка, поэтому параметр биндится как varchar (не bytea).
     */
    private String toLikePattern(String search) {
        if (search == null || search.isBlank()) {
            return "%";
        }
        return "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
    }
}
