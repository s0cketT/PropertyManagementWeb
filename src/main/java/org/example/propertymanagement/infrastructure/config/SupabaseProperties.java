package org.example.propertymanagement.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * URL проекта Supabase и ключи для REST (PostgREST): {@code apikey} и Bearer, как в мобильном клиенте.
 */
@ConfigurationProperties(prefix = "app.supabase")
public record SupabaseProperties(
        String url,
        String publishableApiKey,
        String anonKey,
        /** Ключ service_role: чтение users при входе, PATCH (только на сервере). */
        String serviceRoleKey
) {
    public boolean hasServiceRoleKey() {
        return serviceRoleKey != null && !serviceRoleKey.isBlank();
    }
}
