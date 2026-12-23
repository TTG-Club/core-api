package club.ttg.dnd5.config.properties;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Настройки клиента auth-service: откуда брать открытые ключи справок о личности.
 */
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "auth-service")
public class AuthServiceProperties {
    private String baseUrl;
    private Duration connectTimeout = Duration.ofSeconds(2);
    private Duration readTimeout = Duration.ofSeconds(3);
}
