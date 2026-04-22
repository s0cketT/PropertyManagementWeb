package org.example.propertymanagement.repository;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

import org.example.propertymanagement.entity.StaffUserRowEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Repository;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Список и смена ролей: JWT администратора (см. sql/supabase_admin_rls_staff.sql) или service_role.
 */
@Repository
public class SupabaseStaffAdminRepository implements StaffAdminRepository {

    private static final Logger log = LoggerFactory.getLogger(SupabaseStaffAdminRepository.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String ROLE_ADMIN = "Администратор";
    private static final String ROLE_MANAGER = "Менеджер";

    private final RestClient supabaseServiceRestClient;
    private final RestClient postgrestAnonApikeyOnly;

    public SupabaseStaffAdminRepository(
            @Autowired(required = false) @Qualifier("supabaseServiceRestClient") RestClient supabaseServiceRestClient,
            @Qualifier("supabasePostgrestAnonApikeyOnly") RestClient postgrestAnonApikeyOnly) {
        this.supabaseServiceRestClient = supabaseServiceRestClient;
        this.postgrestAnonApikeyOnly = postgrestAnonApikeyOnly;
    }

    @Override
    public boolean isAvailable(String accessToken) {
        return hasJwt(accessToken) || supabaseServiceRestClient != null;
    }

    @Override
    public List<StaffUserRowEntity> findStaffUsers(String accessToken) {
        ensureAccess(accessToken);
        Optional<Integer> adminId = findRoleIdByExactName(ROLE_ADMIN, accessToken);
        Optional<Integer> managerId = findRoleIdByExactName(ROLE_MANAGER, accessToken);
        if (adminId.isEmpty() || managerId.isEmpty()) {
            log.warn("roles «{}» / «{}» not found in DB", ROLE_ADMIN, ROLE_MANAGER);
            return List.of();
        }
        String inRoles = adminId.get() + "," + managerId.get();
        String json = getJson(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/users")
                        .queryParam("role_id", "in.(" + inRoles + ")")
                        .queryParam("select", "id,email,name,role_id,roles(name)")
                        .queryParam("order", "email.asc")
                        .build());
        JsonNode arr = readArray(json);
        List<StaffUserRowEntity> out = new ArrayList<>();
        for (JsonNode u : arr) {
            String roleName = "";
            JsonNode roles = u.get("roles");
            if (roles != null && roles.isObject() && roles.has("name")) {
                roleName = textOrEmpty(roles.get("name"));
            }
            out.add(new StaffUserRowEntity(
                    u.get("id").asText(),
                    textOrEmpty(u.get("email")),
                    textOrEmpty(u.get("name")),
                    roleName));
        }
        return out;
    }

    @Override
    public Optional<String> findUserIdByEmail(String email, String accessToken) {
        ensureAccess(accessToken);
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        String trimmed = email.trim();
        Optional<String> first = findUserIdByEmailEq(trimmed, accessToken);
        if (first.isPresent()) {
            return first;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.equals(trimmed)) {
            return findUserIdByEmailEq(lower, accessToken);
        }
        return Optional.empty();
    }

    private Optional<String> findUserIdByEmailEq(String email, String accessToken) {
        String json = getJson(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/users")
                        .queryParam("email", "eq." + email)
                        .queryParam("select", "id")
                        .build());
        JsonNode arr = readArray(json);
        if (arr.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(arr.get(0).get("id").asText());
    }

    @Override
    public void updateUserRoleId(String userId, int roleId, String accessToken) {
        ensureAccess(accessToken);
        ObjectNode body = MAPPER.createObjectNode();
        body.put("role_id", roleId);
        try {
            patchJson(
                    body.toString(),
                    accessToken,
                    uriBuilder -> uriBuilder
                            .path("/users")
                            .queryParam("id", "eq." + userId.trim())
                            .build());
        } catch (RestClientResponseException e) {
            log.warn("PATCH users role HTTP {} body={}", e.getStatusCode().value(), e.getResponseBodyAsString());
            throw new IllegalStateException("Не удалось обновить роль: " + e.getStatusCode().value(), e);
        }
    }

    @Override
    public Optional<Integer> findRoleIdByExactName(String roleNameRussian, String accessToken) {
        ensureAccess(accessToken);
        if (roleNameRussian == null || roleNameRussian.isBlank()) {
            return Optional.empty();
        }
        String json = getJson(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/roles")
                        .queryParam("name", "eq." + roleNameRussian.trim())
                        .queryParam("select", "id")
                        .build());
        JsonNode arr = readArray(json);
        if (arr.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(arr.get(0).get("id").asInt());
    }

    private void ensureAccess(String accessToken) {
        if (!hasJwt(accessToken) && supabaseServiceRestClient == null) {
            throw new IllegalStateException(
                    "Нет JWT Supabase и не задан APP_SUPABASE_SERVICE_ROLE_KEY.");
        }
    }

    private String getJson(String accessToken, Function<UriBuilder, URI> uriFn) {
        if (hasJwt(accessToken)) {
            return postgrestAnonApikeyOnly.get()
                    .uri(uriFn)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                    .retrieve()
                    .body(String.class);
        }
        if (supabaseServiceRestClient != null) {
            return supabaseServiceRestClient.get()
                    .uri(uriFn)
                    .retrieve()
                    .body(String.class);
        }
        throw new IllegalStateException(
                "Нужен JWT сессии Supabase или APP_SUPABASE_SERVICE_ROLE_KEY.");
    }

    private void patchJson(String body, String accessToken, Function<UriBuilder, URI> uriFn) {
        if (hasJwt(accessToken)) {
            postgrestAnonApikeyOnly.patch()
                    .uri(uriFn)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            return;
        }
        if (supabaseServiceRestClient != null) {
            supabaseServiceRestClient.patch()
                    .uri(uriFn)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            return;
        }
        throw new IllegalStateException(
                "Нужен JWT сессии Supabase или APP_SUPABASE_SERVICE_ROLE_KEY.");
    }

    private static boolean hasJwt(String accessToken) {
        return accessToken != null && !accessToken.isBlank();
    }

    private static JsonNode readArray(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            log.warn("JSON parse failed", e);
            return MAPPER.createArrayNode();
        }
    }

    private static String textOrEmpty(JsonNode n) {
        if (n == null || n.isNull()) {
            return "";
        }
        String s = n.asText();
        return s != null ? s : "";
    }
}
