package org.example.propertymanagement.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

/**
 * Клиент для {@code /auth/v1} (Supabase GoTrue): вход по email/паролю.
 */
@Configuration
public class SupabaseAuthRestClientConfig {

    @Bean
    public RestClient supabaseAuthRestClient(SupabaseProperties props) {
        String base = props.url().replaceAll("/$", "");
        String key = props.anonKey();
        return RestClient.builder()
                .baseUrl(base)
                .defaultHeader("apikey", key)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + key)
                .build();
    }
}
