package org.example.propertymanagement.infrastructure.supabase;

import java.net.URI;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriBuilder;

/**
 * PostgREST для веб-панели: только JWT сотрудника (admin/manager) или {@code service_role}.
 * Гостевой режим (anon без JWT) — только мобильное приложение; в панели не используется.
 */
@Component
public class StaffPostgrestAccess {

    public static final String STAFF_CREDENTIALS_REQUIRED =
            "Панель требует JWT сессии администратора/менеджера или APP_SUPABASE_SERVICE_ROLE_KEY. "
                    + "Гостевой каталог (anon) доступен только в мобильном приложении.";

    private final RestClient supabaseServiceRestClient;
    private final RestClient postgrestAnonApikeyOnly;

    public StaffPostgrestAccess(
            @Autowired(required = false) @Qualifier("supabaseServiceRestClient") RestClient supabaseServiceRestClient,
            @Qualifier("supabasePostgrestAnonApikeyOnly") RestClient postgrestAnonApikeyOnly) {
        this.supabaseServiceRestClient = supabaseServiceRestClient;
        this.postgrestAnonApikeyOnly = postgrestAnonApikeyOnly;
    }

    public boolean hasStaffCredentials(String accessToken) {
        return hasJwt(accessToken) || supabaseServiceRestClient != null;
    }

    public void requireStaffCredentials(String accessToken) {
        if (!hasStaffCredentials(accessToken)) {
            throw new IllegalStateException(STAFF_CREDENTIALS_REQUIRED);
        }
    }

    public String get(String accessToken, Function<UriBuilder, URI> uriSpec) {
        requireStaffCredentials(accessToken);
        if (hasJwt(accessToken)) {
            return postgrestAnonApikeyOnly.get()
                    .uri(uriSpec)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                    .retrieve()
                    .body(String.class);
        }
        return supabaseServiceRestClient.get()
                .uri(uriSpec)
                .retrieve()
                .body(String.class);
    }

    public String post(String accessToken, String rpcPath, String body) {
        requireStaffCredentials(accessToken);
        if (hasJwt(accessToken)) {
            return postgrestAnonApikeyOnly.post()
                    .uri(rpcPath)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                    .body(body)
                    .retrieve()
                    .body(String.class);
        }
        return supabaseServiceRestClient.post()
                .uri(rpcPath)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
    }

    public static boolean hasJwt(String accessToken) {
        return accessToken != null && !accessToken.isBlank();
    }
}
