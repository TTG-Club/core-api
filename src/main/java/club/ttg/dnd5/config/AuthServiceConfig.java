package club.ttg.dnd5.config;

import club.ttg.dnd5.config.properties.AuthServiceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Клиент к auth-service с конечными таймаутами: недоступный сервис авторизации не должен
 * держать запросы листов.
 */
@Configuration
public class AuthServiceConfig {

    @Bean
    public RestClient authServiceRestClient(AuthServiceProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getConnectTimeout());
        factory.setReadTimeout(properties.getReadTimeout());

        return RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(factory)
                .build();
    }
}
