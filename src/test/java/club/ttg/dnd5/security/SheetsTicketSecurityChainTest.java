package club.ttg.dnd5.security;

import club.ttg.dnd5.config.SecurityConfig;
import club.ttg.dnd5.config.properties.InternalServiceProperties;
import club.ttg.dnd5.config.properties.RateLimitProperties;
import club.ttg.dnd5.config.properties.SecurityProperties;
import club.ttg.dnd5.domain.common.url.EntityUrlHistoryRegistry;
import club.ttg.dnd5.domain.vttg.rest.controller.VttgCharacterSheetController;
import club.ttg.dnd5.domain.vttg.service.VttgAccessService;
import club.ttg.dnd5.domain.vttg.service.VttgCharacterSheetService;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Справка в настоящей цепочке безопасности: порядок фильтров, роль контроллера и заголовки CORS
 * на отказе — без них страница мира не прочитала бы код ответа.
 */
@WebMvcTest(VttgCharacterSheetController.class)
@Import({SecurityConfig.class, JwtAuthFilter.class, JwtUtils.class, SheetsTicketAuthFilter.class,
        InternalServiceTokenFilter.class, InternalServiceProperties.class,
        SecurityProperties.class, RateLimitProperties.class})
@TestPropertySource(properties = {
        "security.ignored-paths[0]=/api/v2/**",
        "auth-service.jwt-secret=1234567890123456789012345678901234567890"
})
class SheetsTicketSecurityChainTest {
    private static final String LIST = "/api/v2/vttg/character-sheets";
    private static final String WORLD = "http://192.168.1.10:30501";
    private static final KeyPair KEY_PAIR = Jwts.SIG.RS256.keyPair().build();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IdentityTicketKeys keys;
    @MockitoBean
    private VttgAccessService accessService;
    @MockitoBean
    private VttgCharacterSheetService characterSheetService;
    @MockitoBean
    private EntityUrlHistoryRegistry urlHistoryRegistry;
    @MockitoBean(name = "jpaMappingContext")
    private JpaMetamodelMappingContext jpaMappingContext;
    @MockitoBean(name = "auditorAwareImpl")
    private AuditorAwareImpl auditorAware;

    @BeforeEach
    void setUp() {
        when(keys.find("key-1")).thenReturn(Optional.of((RSAPublicKey) KEY_PAIR.getPublic()));
        when(keys.isAvailable()).thenReturn(true);
        when(characterSheetService.findMine()).thenReturn(List.of());
    }

    @Test
    void ticketReadsSheetList() throws Exception {
        mockMvc.perform(get(LIST).header("Origin", WORLD).header("Authorization", "Bearer " + ticket(600)))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", WORLD));
    }

    @Test
    void expiredTicketAnswersUnauthorizedReadableFromWorldPage() throws Exception {
        mockMvc.perform(get(LIST).header("Origin", WORLD).header("Authorization", "Bearer " + ticket(-600)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", WORLD));
    }

    @Test
    void accessTokenStillWorks() throws Exception {
        String token = Jwts.builder().subject(UUID.randomUUID().toString()).claim("username", "master")
                .claim("roles", List.of("USER")).expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                        "1234567890123456789012345678901234567890".getBytes()))
                .compact();

        mockMvc.perform(get(LIST).header("Authorization", "Bearer " + token)).andExpect(status().isOk());
    }

    private static String ticket(long lifetimeSeconds) {
        return Jwts.builder().header().keyId("key-1").and()
                .issuer("ttg-auth").subject(UUID.randomUUID().toString())
                .audience().add(WORLD).and()
                .claim("username", "player").claim("purpose", "sheets-read")
                .expiration(Date.from(Instant.now().plusSeconds(lifetimeSeconds)))
                .signWith(KEY_PAIR.getPrivate(), Jwts.SIG.RS256).compact();
    }
}
