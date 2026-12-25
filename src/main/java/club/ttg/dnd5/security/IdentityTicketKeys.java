package club.ttg.dnd5.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.Jwk;
import io.jsonwebtoken.security.Jwks;
import io.jsonwebtoken.security.RsaPublicJwk;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Открытые ключи, которыми auth-service подписывает справки о личности.
 * <p>
 * Набор кэшируется. Незнакомый ключ — повод перечитать набор (сервис мог сменить ключ), но не
 * чаще {@link #REFETCH_INTERVAL}: иначе поток справок с выдуманным ключом стал бы потоком
 * запросов к сервису. При сбое сервиса остаются прежние ключи.
 */
@Slf4j
@Component
public class IdentityTicketKeys {
    static final String KEYS_PATH = "/api/auth/identity-ticket/keys";
    static final Duration CACHE_TTL = Duration.ofMinutes(10);
    static final Duration REFETCH_INTERVAL = Duration.ofSeconds(30);

    private final RestClient restClient;

    private Map<String, RSAPublicKey> keys = Map.of();
    private Instant fetchedAt = Instant.EPOCH;

    public IdentityTicketKeys(RestClient authServiceRestClient) {
        this.restClient = authServiceRestClient;
    }

    /**
     * Ключ по его идентификатору из заголовка справки.
     *
     * @return ключ или {@code Optional.empty()}, если auth-service такого не публикует
     */
    public synchronized Optional<RSAPublicKey> find(String keyId) {
        Duration age = Duration.between(fetchedAt, Instant.now());
        boolean unknown = !keys.containsKey(keyId);

        if (age.compareTo(CACHE_TTL) > 0 || unknown && age.compareTo(REFETCH_INTERVAL) > 0) {
            refresh();
        }

        return Optional.ofNullable(keys.get(keyId));
    }

    /** Есть ли хоть один ключ: без ключей справку нельзя ни принять, ни отвергнуть. */
    public synchronized boolean isAvailable() {
        return !keys.isEmpty();
    }

    private void refresh() {
        // Время ставим и при неудаче: иначе каждый запрос во время сбоя ходил бы в сервис.
        fetchedAt = Instant.now();

        try {
            String published = restClient.get().uri(KEYS_PATH).retrieve().body(String.class);

            if (published != null) {
                keys = parse(published);
            }
        } catch (RestClientException | JwtException | IllegalArgumentException exception) {
            log.warn("Не удалось получить ключи справок о личности из auth-service", exception);
        }
    }

    private static Map<String, RSAPublicKey> parse(String published) {
        Map<String, RSAPublicKey> parsed = new HashMap<>();

        for (Jwk<?> jwk : Jwks.setParser().build().parse(published).getKeys()) {
            if (jwk instanceof RsaPublicJwk rsaJwk && rsaJwk.getId() != null) {
                parsed.put(rsaJwk.getId(), rsaJwk.toKey());
            }
        }

        return Map.copyOf(parsed);
    }
}
