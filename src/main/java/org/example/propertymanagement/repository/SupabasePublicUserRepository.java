package org.example.propertymanagement.repository;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.example.propertymanagement.entity.PublicUserRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Repository;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Чтение {@code public.users} через PostgREST с JWT пользователя (политика «свой профиль»), без service_role.
 */
@Repository
public class SupabasePublicUserRepository implements PublicUserRepository {

    private static final Logger log = LoggerFactory.getLogger(SupabasePublicUserRepository.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int ERR_BODY_LOG_MAX = 600;

    private final RestClient postgrestAnonApikeyOnly;

    public SupabasePublicUserRepository(
            @Qualifier("supabasePostgrestAnonApikeyOnly") RestClient postgrestAnonApikeyOnly) {
        this.postgrestAnonApikeyOnly = postgrestAnonApikeyOnly;
    }

    @Override
    public Optional<PublicUserRecord> findProfile(String userId, String accessToken) {
        if (userId == null || userId.isBlank() || accessToken == null || accessToken.isBlank()) {
            log.warn("findProfile: пустой userId или accessToken");
            return Optional.empty();
        }
        String json;
        try {
            json = postgrestAnonApikeyOnly.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/users")
                            .queryParam("id", "eq." + userId.trim())
                            .queryParam("select", "id,email,role_id")
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientResponseException e) {
            log.warn("GET /users HTTP {} userId={} body={}",
                    e.getStatusCode().value(), userId, truncateErrBody(e));
            return Optional.empty();
        } catch (Exception e) {
            log.warn("GET /users failed userId={}", userId, e);
            return Optional.empty();
        }
        JsonNode arr;
        try {
            arr = MAPPER.readTree(json);
        } catch (Exception e) {
            log.warn("users JSON parse failed: {}", truncatePlain(json));
            return Optional.empty();
        }
        if (!arr.isArray() || arr.isEmpty()) {
            log.warn("findProfile: public.users пустой ответ для userId={} (возможно нет строки с таким id)", userId);
            return Optional.empty();
        }
        JsonNode u = arr.get(0);
        int roleId = u.get("role_id").asInt();
        String roleName = fetchRoleName(roleId, accessToken);
        log.debug("findProfile: ok userId={} roleId={} roleName={}", userId, roleId, roleName);
        return Optional.of(new PublicUserRecord(
                u.get("id").asText(),
                u.get("email").asText(),
                roleId,
                roleName));
    }

    private String fetchRoleName(int roleId, String accessToken) {
        try {
            String json = postgrestAnonApikeyOnly.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/roles")
                            .queryParam("id", "eq." + roleId)
                            .queryParam("select", "name")
                            .build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(String.class);
            JsonNode arr = MAPPER.readTree(json);
            if (arr.isArray() && !arr.isEmpty()) {
                return arr.get(0).get("name").asText();
            }
        } catch (Exception e) {
            log.warn("roles lookup failed id={}", roleId, e);
        }
        return "";
    }

    private static String truncateErrBody(RestClientResponseException e) {
        byte[] raw = e.getResponseBodyAsByteArray();
        if (raw == null || raw.length == 0) {
            return "";
        }
        String s = new String(raw, StandardCharsets.UTF_8);
        return s.length() <= ERR_BODY_LOG_MAX ? s : s.substring(0, ERR_BODY_LOG_MAX) + "...";
    }

    private static String truncatePlain(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= ERR_BODY_LOG_MAX ? s : s.substring(0, ERR_BODY_LOG_MAX) + "...";
    }
}
