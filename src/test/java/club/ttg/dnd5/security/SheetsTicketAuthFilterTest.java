package club.ttg.dnd5.security;

import club.ttg.dnd5.domain.user.model.User;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Jwks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Справка «чтение листов» открывает ровно два запроса на чтение и ничего больше.
 */
class SheetsTicketAuthFilterTest {
    private static final String LIST = "/api/v2/vttg/character-sheets";
    private static final String WORLD = "https://my-world.vttg.ttg.club";
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String KEY_ID = "key-1";

    private static KeyPair keyPair;
    private static KeyPair foreignKeyPair;

    private SheetsTicketAuthFilter filter;
    private MockRestServiceServer authService;

    @BeforeAll
    static void generateKeys() {
        keyPair = Jwts.SIG.RS256.keyPair().build();
        foreignKeyPair = Jwts.SIG.RS256.keyPair().build();
    }

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://auth.test");
        authService = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        filter = new SheetsTicketAuthFilter(new IdentityTicketKeys(builder.build()));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ticketOpensSheetListAndSingleSheet() throws Exception {
        publishKey(ExpectedCount.once());

        for (String path : new String[]{LIST, LIST + "/" + UUID.randomUUID()}) {
            Result result = send("GET", path, ticket().compact(), WORLD);

            assertEquals(200, result.status());
            assertNotNull(result.authentication());
            User user = (User) result.authentication().getPrincipal();
            assertEquals(USER_ID, user.getUuid());
            assertEquals("player", user.getUsername());
            assertEquals("[USER]", result.authentication().getAuthorities().toString());
        }

        // Ключи берутся из кэша: второй запрос в auth-service не ходит.
        authService.verify();
    }

    @ParameterizedTest
    @CsvSource({
            "POST,/api/v2/vttg/character-sheets",
            "DELETE,/api/v2/vttg/character-sheets/3f2504e0-4f89-11d3-9a0c-0305e82c3301",
            "GET,/api/v2/tools/character-sheet",
            "GET,/api/v2/vttg/character-sheets/../../user",
            "GET,/api/v2/vttg/character-sheets/shared/secret"
    })
    void ticketDoesNothingElsewhere(String method, String path) throws Exception {
        Result result = send(method, path, ticket().compact(), WORLD);

        assertNull(result.authentication());
    }

    @Test
    void worldLoginTicketIsRejected() throws Exception {
        assertRejected(ticket().claim("purpose", "world-login").compact(), WORLD);
    }

    @Test
    void expiredTicketIsRejected() throws Exception {
        assertRejected(ticket().expiration(Date.from(Instant.now().minusSeconds(5))).compact(), WORLD);
    }

    @Test
    void ticketWithoutExpirationIsRejected() throws Exception {
        assertRejected(ticket().expiration(null).compact(), WORLD);
    }

    @Test
    void ticketSignedByForeignKeyIsRejected() throws Exception {
        assertRejected(ticket().signWith(foreignKeyPair.getPrivate(), Jwts.SIG.RS256).compact(), WORLD);
    }

    @Test
    void ticketSignedWithPublicKeyAsSharedSecretIsRejected() throws Exception {
        String header = encode("{\"alg\":\"HS256\",\"kid\":\"" + KEY_ID + "\"}");

        assertRejected(header + "." + encode("{\"purpose\":\"sheets-read\"}") + ".AAAA", WORLD);
    }

    @Test
    void ticketOfAnotherWorldIsRejected() throws Exception {
        assertRejected(ticket().compact(), "https://evil.example");
    }

    @Test
    void unavailableAuthServiceIsNotAnExpiredLogin() throws Exception {
        authService.expect(ExpectedCount.once(), requestTo("https://auth.test" + IdentityTicketKeys.KEYS_PATH))
                .andRespond(withServerError());

        assertEquals(503, send("GET", LIST, ticket().compact(), WORLD).status());
        // Сразу повторно в упавший сервис не ходим.
        assertEquals(503, send("GET", LIST, ticket().compact(), WORLD).status());
        authService.verify();
    }

    private void assertRejected(String ticket, String origin) throws Exception {
        publishKey(ExpectedCount.between(0, 1));
        // Первый верный запрос наполняет кэш ключей.
        assertEquals(200, send("GET", LIST, ticket().compact(), WORLD).status());

        Result result = send("GET", LIST, ticket, origin);

        assertEquals(401, result.status());
        assertNull(result.authentication());
    }

    private void publishKey(ExpectedCount count) {
        String jwk = Jwks.UNSAFE_JSON(Jwks.builder()
                .key((RSAPublicKey) keyPair.getPublic()).id(KEY_ID).build());

        authService.expect(count, requestTo("https://auth.test" + IdentityTicketKeys.KEYS_PATH))
                .andRespond(withSuccess("{\"keys\":[" + jwk + "]}", MediaType.APPLICATION_JSON));
    }

    private static JwtBuilder ticket() {
        return Jwts.builder()
                .header().keyId(KEY_ID).and()
                .issuer("ttg-auth")
                .subject(USER_ID.toString())
                .audience().add(WORLD).and()
                .claim("username", "player")
                .claim("purpose", "sheets-read")
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(keyPair.getPrivate(), Jwts.SIG.RS256);
    }

    private static String encode(String part) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(part.getBytes(StandardCharsets.UTF_8));
    }

    private Result send(String method, String path, String ticket, String origin) throws Exception {
        SecurityContextHolder.clearContext();
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.addHeader("Authorization", "Bearer " + ticket);
        request.addHeader("Origin", origin);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Authentication> seen = new AtomicReference<>();

        filter.doFilter(request, response, (ignoredRequest, ignoredResponse) ->
                seen.set(SecurityContextHolder.getContext().getAuthentication()));

        return new Result(response.getStatus(), seen.get());
    }

    private record Result(int status, Authentication authentication) {
    }
}
