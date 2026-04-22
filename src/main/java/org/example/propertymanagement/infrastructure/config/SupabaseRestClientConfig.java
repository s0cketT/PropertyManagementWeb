package org.example.propertymanagement.infrastructure.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

@Configuration
public class SupabaseRestClientConfig {

    /**
     * PostgREST: как в Android — {@code apikey} и {@code Authorization: Bearer} с anon key.
     */
    @Bean
    public RestClient supabaseRestClient(SupabaseProperties props) {
        String baseUrl = props.url().replaceAll("/$", "") + "/rest/v1";
        String key = props.anonKey();
        return RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("apikey", key)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + key)
                .defaultHeader("Prefer", "return=representation")
                .build();
    }

    /**
     * Только {@code apikey} (anon), без Bearer — для запросов с JWT пользователя после password grant.
     */
    @Bean
    @Qualifier("supabasePostgrestAnonApikeyOnly")
    public RestClient supabasePostgrestAnonApikeyOnly(SupabaseProperties props) {
        String baseUrl = props.url().replaceAll("/$", "") + "/rest/v1";
        String key = props.anonKey();
        return RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("apikey", key)
                .defaultHeader("Prefer", "return=representation")
                .build();
    }
}
