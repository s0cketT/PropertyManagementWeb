package org.example.propertymanagement.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

/**
 * PostgREST с ключом service_role: чтение {@code public.users} при входе, PATCH заявок и объектов.
 * Бин создаётся, если задан непустой {@code app.supabase.service-role-key} (переменная {@code APP_SUPABASE_SERVICE_ROLE_KEY}).
 */
@Configuration
public class SupabaseServiceRestClientConfig {

    @Bean
    @Conditional(StaffServiceRoleKeyPresentCondition.class)
    public RestClient supabaseServiceRestClient(SupabaseProperties props) {
        String key = props.serviceRoleKey().trim();
        String baseUrl = props.url().replaceAll("/$", "") + "/rest/v1";
        return RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("apikey", key)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + key)
                .defaultHeader("Prefer", "return=representation")
                .build();
    }
}
