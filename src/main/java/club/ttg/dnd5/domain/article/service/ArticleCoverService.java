package club.ttg.dnd5.domain.article.service;

import club.ttg.dnd5.domain.article.model.Article;
import club.ttg.dnd5.domain.article.repository.ArticleRepository;
import club.ttg.dnd5.domain.image.service.ImageConverter;
import club.ttg.dnd5.exception.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;

/**
 * Обложка записи в JPEG / PNG — для площадок, которые не понимают WebP.
 * <p>
 * Все картинки сайта лежат в S3 в WebP, а ВКонтакте карточку ссылки с WebP-картинкой не строит
 * (отвечает {@code link_photo_sizing_rule. No photo given}). Этот адрес сайт отдаёт в {@code og:image}
 * страницы записи — по нему ВК (и прочие соцсети) берут картинку для карточки ссылки.
 */
@Service
@RequiredArgsConstructor
public class ArticleCoverService {

    /** Качество JPEG обложки (как у прежней заливки фото в ВК). */
    private static final float JPEG_QUALITY = 0.9f;

    private final ArticleRepository articleRepository;
    private final ArticleImageSource imageSource;

    /**
     * Обложка записи, перекодированная в JPEG (PNG — если у картинки есть прозрачность). Видимость — как у
     * публичной выдачи: у черновика, отложенной и удалённой записи обложки нет.
     *
     * @throws EntityNotFoundException записи нет / она скрыта либо у неё нет обложки в S3
     */
    public ImageConverter.EncodedImage cover(String url) {
        Article article = articleRepository.findAccessibleByUrl(url, Instant.now())
                .orElseThrow(() -> notFound(url));
        byte[] bytes = imageSource.bytes(article.getPreviewImageUrl());
        if (bytes == null) {
            throw notFound(url);
        }
        try {
            return ImageConverter.toJpegOrPng(bytes, JPEG_QUALITY);
        } catch (IOException ex) {
            throw new UncheckedIOException("Не удалось перекодировать обложку " + url, ex);
        }
    }

    private static EntityNotFoundException notFound(String url) {
        return new EntityNotFoundException(String.format("Обложки у статьи / новости %s нет", url));
    }
}
