package org.example.propertymanagement.infrastructure.auth;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Вход через Supabase Auth: {@code POST /auth/v1/token?grant_type=password}.
 */
@Service
public class SupabaseAuthService {

    private static final Logger log = LoggerFactory.getLogger(SupabaseAuthService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int ERR_BODY_LOG_MAX = 800;

    private final RestClient authRestClient;

    public SupabaseAuthService(@Qualifier("supabaseAuthRestClient") RestClient supabaseAuthRestClient) {
        this.authRestClient = supabaseAuthRestClient;
    }

    /**
     * @return id из {@code auth.users} и access_token для чтения {@code public.users} с RLS (свой ряд).
     */
    public Optional<AuthSignInResult> signInWithPassword(String email, String password) {
        if (email == null || email.isBlank() || password == null) {
            log.warn("Supabase Auth: пустой email или пароль не передан");
            return Optional.empty();
        }
        String trimmed = email.trim();
        String body;
        try {
            body = MAPPER.createObjectNode()
                    .put("email", trimmed)
                    .put("password", password)
                    .toString();
        } catch (Exception e) {
            log.warn("Supabase Auth: не удалось собрать тело запроса", e);
            return Optional.empty();
        }
        String json;
        try {
            json = authRestClient.post()
                    .uri("/auth/v1/token?grant_type=password")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            byte[] raw = e.getResponseBodyAsByteArray();
            String snippet = raw == null || raw.length == 0
                    ? ""
                    : truncate(new String(raw, StandardCharsets.UTF_8), ERR_BODY_LOG_MAX);
            log.warn("Supabase Auth отказ: HTTP {} email={} body={}",
                    e.getStatusCode().value(), maskEmail(trimmed), snippet);
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Supabase Auth: сетевая или прочая ошибка email={}", maskEmail(trimmed), e);
            return Optional.empty();
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            JsonNode user = root.get("user");
            JsonNode tokenNode = root.get("access_token");
            if (user == null || !user.hasNonNull("id")) {
                log.warn("Supabase Auth: в ответе нет user.id, keys={}", root.fieldNames());
                return Optional.empty();
            }
            if (tokenNode == null || tokenNode.asText().isBlank()) {
                log.warn("Supabase Auth: в ответе нет access_token");
                return Optional.empty();
            }
            String uid = user.get("id").asText();
            String accessToken = tokenNode.asText();
            log.info("Supabase Auth: успешный вход userId={} email={}", uid, maskEmail(trimmed));
            return Optional.of(new AuthSignInResult(uid, accessToken));
        } catch (Exception e) {
            log.warn("Supabase Auth: не удалось разобрать JSON ответа", e);
            return Optional.empty();
        }
    }

    private static String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 1) {
            return "***";
        }
        return email.charAt(0) + "***@" + email.substring(at + 1);
    }

    private static String truncate(String s, int max) {
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "...";
    }
}
