package org.example.propertymanagement.repository;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.example.propertymanagement.entity.PublicUserRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Repository;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Чтение {@code public.users} через PostgREST: сначала с JWT (RLS), затем при пустом ответе — с service_role, если задан ключ.
 */
@Repository
public class SupabasePublicUserRepository implements PublicUserRepository {

    private static final Logger log = LoggerFactory.getLogger(SupabasePublicUserRepository.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int ERR_BODY_LOG_MAX = 600;
    private static final int OK_BODY_SNIPPET_MAX = 400;

    private final RestClient postgrestAnonApikeyOnly;
    private final RestClient supabaseServiceRestClient;

    public SupabasePublicUserRepository(
            @Qualifier("supabasePostgrestAnonApikeyOnly") RestClient postgrestAnonApikeyOnly,
            @Autowired(required = false) @Qualifier("supabaseServiceRestClient") RestClient supabaseServiceRestClient) {
        this.postgrestAnonApikeyOnly = postgrestAnonApikeyOnly;
        this.supabaseServiceRestClient = supabaseServiceRestClient;
    }

    @Override
    public Optional<PublicUserRecord> findProfile(String userId, String accessToken) {
        boolean serviceOk = supabaseServiceRestClient != null;
        if (userId == null || userId.isBlank()) {
            log.warn("findProfile: пустой userId (из Auth после sign-in); профиль недоступен");
            return Optional.empty();
        }
        if (accessToken == null || accessToken.isBlank()) {
            log.warn(
                    "findProfile: пустой accessToken после Auth — JWT-запрос к PostgREST не пройдёт RLS как пользователь; "
                            + "serviceRoleConfigured={}",
                    serviceOk);
            return Optional.empty();
        }
        String uid = userId.trim();
        int jwtLen = accessToken.trim().length();
        log.info(
                "findProfile: старт userId={} jwtLength={} serviceRoleConfigured={}",
                uid,
                jwtLen,
                serviceOk);
        Optional<PublicUserRecord> withJwt =
                fetchProfileWithClient(uid, accessToken, postgrestAnonApikeyOnly, true);
        if (withJwt.isPresent()) {
            return withJwt;
        }
        log.warn(
                "findProfile: после JWT строка не получена для userId={}. Частые причины: нет строки в public.users, RLS или 42P17 "
                        + "(см. sql/supabase_users_select_authenticated_unified.sql, sql/supabase_users_authenticated_own_select.sql)",
                uid);
        if (supabaseServiceRestClient != null) {
            log.info("findProfile: повтор через service_role для userId={}", uid);
            Optional<PublicUserRecord> withService =
                    fetchProfileWithClient(uid, accessToken, supabaseServiceRestClient, false);
            if (withService.isEmpty()) {
                log.warn(
                        "findProfile: service_role тоже вернул пусто для userId={} — в public.users нет строки с таким id "
                                + "(создайте/синхронизируйте профиль под auth.users.id) или неверный URL/ключ сервера",
                        uid);
            } else {
                log.info("findProfile: профиль загружен через service_role (обход RLS при входе)");
            }
            return withService;
        }
        log.warn(
                "findProfile: service_role не настроен (пустой APP_SUPABASE_SERVICE_ROLE_KEY) — обхода RLS нет для userId={}",
                uid);
        return Optional.empty();
    }

    private Optional<PublicUserRecord> fetchProfileWithClient(
            String userId, String accessToken, RestClient client, boolean attachUserJwt) {
        String json;
        try {
            var req = client.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/users")
                            .queryParam("id", "eq." + userId)
                            .queryParam("select", "id,email,role_id")
                            .build());
            if (attachUserJwt) {
                req = req.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim());
            }
            json = req.retrieve().body(String.class);
        } catch (RestClientResponseException e) {
            String errBody = truncateErrBody(e);
            log.warn(
                    "findProfile: {} GET /users HTTP {} userId={} body={}",
                    modeLabel(attachUserJwt),
                    e.getStatusCode().value(),
                    userId,
                    errBody);
            if (errBody.contains("42P17") || errBody.contains("infinite recursion")) {
                log.warn(
                        "findProfile: RLS recursion on public.users (42P17) — в Supabase выполните sql/supabase_users_select_authenticated_unified.sql "
                                + "(и при необходимости sql/supabase_rls_security_definer_helpers_row_security_off.sql).");
            }
            return Optional.empty();
        } catch (Exception e) {
            log.warn("findProfile: {} GET /users exception userId={}", modeLabel(attachUserJwt), userId, e);
            return Optional.empty();
        }
        JsonNode arr;
        try {
            arr = MAPPER.readTree(json);
        } catch (Exception e) {
            log.warn(
                    "findProfile: {} parse /users JSON userId={} body={}",
                    modeLabel(attachUserJwt),
                    userId,
                    truncateSnippet(json),
                    e);
            return Optional.empty();
        }
        if (!arr.isArray()) {
            log.warn(
                    "findProfile: {} GET /users ожидался JSON-массив, тип={}. Тело: {}",
                    modeLabel(attachUserJwt),
                    arr.getNodeType(),
                    truncateSnippet(json));
            return Optional.empty();
        }
        if (arr.isEmpty()) {
            log.warn(
                    "findProfile: {} GET /users → пустой массив []. Если это JWT — типично RLS или отсутствует строка; если service_role — нет строки public.users для id={}. Ответ: {}",
                    modeLabel(attachUserJwt),
                    userId,
                    truncateSnippet(json));
            return Optional.empty();
        }
        JsonNode u = arr.get(0);
        int roleId = u.get("role_id").asInt();
        String roleName = fetchRoleName(roleId, accessToken);
        log.info(
                "findProfile: успех {} userId={} role_id={} roleName={}",
                modeLabel(attachUserJwt),
                userId,
                roleId,
                roleName.isEmpty() ? "(роли не подтянулись — см. лог roles)" : roleName);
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
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                    .retrieve()
                    .body(String.class);
            JsonNode arr = MAPPER.readTree(json);
            if (arr.isArray() && !arr.isEmpty()) {
                return arr.get(0).get("name").asText();
            }
            log.warn(
                    "findProfile: roles GET пусто или не массив для role_id={} (RLS на roles или неверный id). Тело: {}",
                    roleId,
                    truncateSnippet(json));
        } catch (Exception e) {
            log.warn("findProfile: roles lookup failed role_id={}", roleId, e);
        }
        return "";
    }

    private static String modeLabel(boolean attachUserJwt) {
        return attachUserJwt ? "JWT+RLS" : "service_role";
    }

    private static String truncateSnippet(String s) {
        if (s == null || s.isEmpty()) {
            return "(пустое тело)";
        }
        String t = s.trim();
        return t.length() <= OK_BODY_SNIPPET_MAX ? t : t.substring(0, OK_BODY_SNIPPET_MAX) + "...";
    }

    private static String truncateErrBody(RestClientResponseException e) {
        byte[] raw = e.getResponseBodyAsByteArray();
        if (raw == null || raw.length == 0) {
            return "";
        }
        String s = new String(raw, StandardCharsets.UTF_8);
        return s.length() <= ERR_BODY_LOG_MAX ? s : s.substring(0, ERR_BODY_LOG_MAX) + "...";
    }
}
