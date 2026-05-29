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
        String serviceRoleKey,
        /**
         * {@code roles.id} для «Администратор» (канон: insert в том же порядке, что в supabase-1.txt — обычно 1).
         */
        int panelAdminRoleId,
        /** {@code roles.id} для «Менеджер» (обычно 3, если в БД порядок как в дампе). */
        int panelManagerRoleId
) {
    public boolean hasServiceRoleKey() {
        return serviceRoleKey != null && !serviceRoleKey.isBlank();
    }
}
