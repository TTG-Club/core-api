package club.ttg.dnd5.domain.common.service;

import club.ttg.dnd5.config.properties.OnlineServiceProperties;
import club.ttg.dnd5.domain.common.model.OnlineType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Посредник к online-service. Сервис сам собирает HTTP-клиент со своими таймаутами, поэтому
 * вместо подмены клиента поднимаем на время теста настоящий локальный HTTP-сервер и смотрим,
 * что до него дошло.
 */
class OnlineUserServiceTest
{
    private static final String TOKEN = "online-secret";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicReference<String> receivedMethod = new AtomicReference<>();
    private final AtomicReference<String> receivedToken = new AtomicReference<>();
    private final AtomicReference<String> receivedBody = new AtomicReference<>();
    private final AtomicReference<String> receivedQuery = new AtomicReference<>();

    private HttpServer server;
    private OnlineUserService service;

    @BeforeEach
    void startOnlineService() throws IOException
    {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();

        OnlineServiceProperties properties = new OnlineServiceProperties();
        properties.setUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setApiToken(TOKEN);

        service = new OnlineUserService(properties, RestClient.builder());
    }

    @AfterEach
    void stopOnlineService()
    {
        server.stop(0);
    }

    @Test
    void usageIsForwardedWithSiteIdAndToken() throws IOException
    {
        respond("/api/v1/online/usage", 204, null);

        service.usage("dm-screen", "guest-uuid", OnlineType.GUEST, 60);

        assertEquals("POST", receivedMethod.get());
        assertEquals(TOKEN, receivedToken.get());

        JsonNode body = objectMapper.readTree(receivedBody.get());
        assertEquals(5, body.size());
        assertEquals("5e24", body.get("siteId").asText());
        assertEquals("dm-screen", body.get("feature").asText());
        assertEquals("guest-uuid", body.get("key").asText());
        assertEquals("GUEST", body.get("type").asText());
        assertEquals(60, body.get("activeSeconds").asInt());
    }

    @Test
    void usageKeepsClientErrorStatusOfOnlineService()
    {
        respond("/api/v1/online/usage", 400, null);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.usage("dm-screen", "guest-uuid", OnlineType.GUEST, 60));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }

    @Test
    void usageTurnsOnlineServiceFailureIntoBadGateway()
    {
        respond("/api/v1/online/usage", 500, null);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.usage("dm-screen", "guest-uuid", OnlineType.GUEST, 60));

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    void statsCarryUsageFromOnlineService()
    {
        respond("/api/v1/online/stats", 200, """
                {
                  "windowMinutes": 30,
                  "total": { "guests": 5, "registered": 2, "players": 1, "total": 7 },
                  "sites": [
                    {
                      "windowMinutes": 30, "siteId": "5e24",
                      "guests": 5, "registered": 2, "players": 1, "total": 7,
                      "preferences": [],
                      "usage": [
                        {
                          "feature": "dm-screen",
                          "periods": [
                            { "days": 1, "visitors": 40, "users": 18, "returning": 0,
                              "activeDays": 18, "activeMinutes": 1340 }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """);

        OnlineUserService.OnlineAdminStatsResponse stats = service.getStats();

        assertEquals(TOKEN, receivedToken.get());
        assertEquals(
                List.of(new OnlineUserService.FeatureUsageStats(
                        "dm-screen",
                        List.of(new OnlineUserService.UsagePeriodStats(1, 40, 18, 0, 18, 1340))
                )),
                stats.sites().getFirst().usage()
        );
    }

    @Test
    void statsWorkWhileOnlineServiceDoesNotSendUsageYet()
    {
        respond("/api/v1/online/stats", 200, """
                {
                  "windowMinutes": 30,
                  "total": { "guests": 5, "registered": 2, "players": 1, "total": 7 },
                  "sites": [
                    { "windowMinutes": 30, "siteId": "5e24",
                      "guests": 5, "registered": 2, "players": 1, "total": 7, "preferences": [] }
                  ]
                }
                """);

        OnlineUserService.OnlineStatsResponse site = service.getStats().sites().getFirst();

        assertEquals(7, site.total());
        assertNull(site.usage());
    }

    @Test
    void historyIsForwardedWithDaysAndTokenAndKeepsNulls()
    {
        respond("/api/v1/online/history", 200, """
                {
                  "zone": "Europe/Moscow", "from": "2026-11-15", "to": "2026-11-16",
                  "total": { "days": [
                    { "date": "2026-11-15", "visitors": null, "guests": null, "registered": null,
                      "peakOnline": null, "peakAt": null, "averageOnline": null, "peakPlayers": null },
                    { "date": "2026-11-16", "visitors": 812, "guests": 700, "registered": 112,
                      "peakOnline": 41, "peakAt": "2026-11-16T21:35:00+03:00",
                      "averageOnline": 17.3, "peakPlayers": 3 }
                  ] },
                  "sites": [ { "siteId": "5e14", "days": [] } ]
                }
                """);

        OnlineUserService.OnlineHistoryResponse history = service.getHistory(2);

        assertEquals("GET", receivedMethod.get());
        assertEquals("days=2", receivedQuery.get());
        assertEquals(TOKEN, receivedToken.get());
        assertEquals("Europe/Moscow", history.zone());
        assertEquals(
                new OnlineUserService.OnlineHistoryDay("2026-11-15", null, null, null, null, null, null, null),
                history.total().days().get(0)
        );
        assertEquals(
                new OnlineUserService.OnlineHistoryDay("2026-11-16", 812L, 700L, 112L, 41L,
                        "2026-11-16T21:35:00+03:00", 17.3, 3L),
                history.total().days().get(1)
        );
        assertEquals("5e14", history.sites().getFirst().siteId());
    }

    @Test
    void historyTurnsOnlineServiceFailureIntoBadGateway()
    {
        respond("/api/v1/online/history", 500, null);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getHistory(30));

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    @Test
    void downloadIsForwardedWithSiteIdAndToken() throws IOException
    {
        respond("/api/v1/online/downloads", 204, null);

        service.download("vttg", "windows-x64", "exe", "1.0.13", "guest-uuid");

        assertEquals("POST", receivedMethod.get());
        assertEquals(TOKEN, receivedToken.get());

        JsonNode body = objectMapper.readTree(receivedBody.get());
        assertEquals("5e24", body.get("siteId").asText());
        assertEquals("vttg", body.get("app").asText());
        assertEquals("windows-x64", body.get("build").asText());
        assertEquals("exe", body.get("format").asText());
        assertEquals("1.0.13", body.get("version").asText());
        assertEquals("guest-uuid", body.get("key").asText());
    }

    @Test
    void downloadsAreReadFromOnlineService()
    {
        respond("/api/v1/online/downloads", 200, """
                { "apps": [ { "app": "vttg", "total": 12,
                  "files": [ { "build": "windows-x64", "format": "exe", "total": 12 } ],
                  "versions": [ { "version": "1.0.13", "total": 12 } ],
                  "periods": [ { "days": 1, "downloads": 3, "people": 2 } ] } ] }
                """);

        OnlineUserService.DownloadStatsResponse response = service.getDownloads();

        assertEquals("GET", receivedMethod.get());
        assertEquals(TOKEN, receivedToken.get());
        assertEquals(
                new OnlineUserService.DownloadStatsResponse(List.of(new OnlineUserService.AppDownloadStats(
                        "vttg",
                        12,
                        List.of(new OnlineUserService.FileDownloads("windows-x64", "exe", 12)),
                        List.of(new OnlineUserService.VersionDownloads("1.0.13", 12)),
                        List.of(new OnlineUserService.DownloadPeriodStats(1, 3, 2))
                ))),
                response
        );
    }

    @Test
    void downloadsTurnOnlineServiceFailureIntoBadGateway()
    {
        respond("/api/v1/online/downloads", 500, null);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.getDownloads());

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatusCode());
    }

    private void respond(String path, int status, String json)
    {
        server.createContext(path, exchange -> {
            receivedMethod.set(exchange.getRequestMethod());
            receivedQuery.set(exchange.getRequestURI().getRawQuery());
            receivedToken.set(exchange.getRequestHeaders().getFirst("X-Online-Token"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));

            if (json == null)
            {
                exchange.sendResponseHeaders(status, -1);
            }
            else
            {
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }

            exchange.close();
        });
    }
}
