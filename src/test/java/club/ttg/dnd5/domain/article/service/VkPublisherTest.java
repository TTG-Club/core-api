package club.ttg.dnd5.domain.article.service;

import club.ttg.dnd5.config.properties.VkProperties;
import club.ttg.dnd5.domain.article.model.Article;
import club.ttg.dnd5.domain.vttg.service.VttgMarkupConverter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Пост ВК при ключе сообщества: залить фото на стену ему нельзя (ошибка 27), и пост уходит текстом
 * (см. {@link VkPublisher}).
 */
class VkPublisherTest {

    private static final String API_URL = "https://api.vk.com/method";
    private static final String COVER_PATH = "/s3/articles/cover.webp";

    private static final String GROUP_AUTH_ERROR = "{\"error\":{\"error_code\":27,"
            + "\"error_msg\":\"Group authorization failed: method is unavailable with group auth.\"}}";
    private static final String POSTED = "{\"response\":{\"post_id\":2475}}";

    private final ObjectMapper objectMapper = new ObjectMapper();

    private MockRestServiceServer server;
    private ArticleImageSource imageSource;
    private VkPublisher publisher;

    @BeforeEach
    void setUp() throws IOException {
        RestClient.Builder restClientBuilder = RestClient.builder();
        server = MockRestServiceServer.bindTo(restClientBuilder).build();

        VkProperties properties = new VkProperties();
        properties.setAccessToken("vk1.a.test");
        properties.setGroupId("210872101");

        imageSource = mock(ArticleImageSource.class);
        when(imageSource.bytes(COVER_PATH)).thenReturn(jpeg());
        when(imageSource.filename(COVER_PATH)).thenReturn("cover.webp");

        publisher = new VkPublisher(restClientBuilder.build(), properties,
                new VkTextFormatter(new VttgMarkupConverter(objectMapper), objectMapper), imageSource);
    }

    @Test
    void groupKeyPostGoesOutAsTextWithoutFallbackUploads() {
        // Ключу сообщества ВК не даёт залить фото на стену (27). Обходы (альбом сообщений, ссылка-карточка)
        // ВК молча режет или отклоняет — поэтому после отказа сразу постим текстом, без лишних вызовов.
        server.expect(requestTo(API_URL + "/photos.getWallUploadServer"))
                .andRespond(withSuccess(GROUP_AUTH_ERROR, MediaType.APPLICATION_JSON));
        server.expect(requestTo(API_URL + "/wall.post"))
                .andExpect(content().string(not(containsString("attachments"))))
                .andRespond(withSuccess(POSTED, MediaType.APPLICATION_JSON));

        VkPublisher.PublishResult result = publisher.publish(article());

        assertEquals(VkPublisher.PublishResult.Status.POSTED, result.status());
        assertEquals(2475L, result.postId());
        server.verify();
    }

    private static Article article() {
        Article article = new Article();
        article.setUrl("bestiary-update");
        article.setTitle("Бестиарий пополнился");
        article.setContent("Полсотни новых существ.");
        article.setPreviewImageUrl(COVER_PATH);
        return article;
    }

    /** Маленькая JPEG-картинка: в ВК её не перекодируем, отдаём как есть. */
    private static byte[] jpeg() throws IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "jpg", out);
            return out.toByteArray();
        }
    }
}
