package org.example.propertymanagement.repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.example.propertymanagement.entity.AdminManagerPropertiesDetailEntity;
import org.example.propertymanagement.entity.AdminManagerPropertiesDetailEntity.ApplicantRow;
import org.example.propertymanagement.entity.AdminManagerPropertiesDetailEntity.PropertyRow;
import org.example.propertymanagement.entity.AdminManagerWorkloadAggregateEntity;
import org.example.propertymanagement.entity.AdminManagerWorkloadRowEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Repository;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * PostgREST: {@code admin_manager_workload_stats}, {@code admin_manager_properties}.
 */
@Repository
public class SupabaseAdminWorkloadRepository implements AdminWorkloadRepository {

    private static final Logger log = LoggerFactory.getLogger(SupabaseAdminWorkloadRepository.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String FN = "admin_manager_workload_stats";
    private static final String FN_PROPERTIES = "admin_manager_properties";

    private final RestClient supabaseServiceRestClient;
    private final RestClient postgrestAnonApikeyOnly;

    public SupabaseAdminWorkloadRepository(
            @Autowired(required = false) @Qualifier("supabaseServiceRestClient") RestClient supabaseServiceRestClient,
            @Qualifier("supabasePostgrestAnonApikeyOnly") RestClient postgrestAnonApikeyOnly) {
        this.supabaseServiceRestClient = supabaseServiceRestClient;
        this.postgrestAnonApikeyOnly = postgrestAnonApikeyOnly;
    }

    @Override
    public Optional<AdminManagerWorkloadAggregateEntity> fetchManagerWorkloadSummary(
            String accessToken, String managerEmailContains) {
        if (!hasJwt(accessToken) && supabaseServiceRestClient == null) {
            log.warn("{}: нет JWT и service_role для вызова RPC", FN);
            return Optional.empty();
        }
        try {
            String body = rpcBody(managerEmailContains);
            String rpcJson = rpcPost(body, "/rpc/" + FN, accessToken.trim());
            JsonNode root = MAPPER.readTree(rpcJson);
            JsonNode stats = unwrapRpcResult(root, FN);
            if (stats == null || !stats.isObject()) {
                log.warn("{}: неожиданный ответ PostgREST {}", FN, truncate(repr(root)));
                return Optional.empty();
            }
            JsonNode mgrArr = stats.get("managers");
            List<AdminManagerWorkloadRowEntity> rows = new ArrayList<>();
            if (mgrArr != null && mgrArr.isArray()) {
                for (JsonNode n : mgrArr) {
                    if (n == null || !n.isObject()) {
                        continue;
                    }
                    rows.add(new AdminManagerWorkloadRowEntity(
                            textField(n.get("managerUserId")),
                            textField(n.get("managerName")),
                            textField(n.get("managerEmail")),
                            intField(n.get("propertiesManaged")),
                            intField(n.get("applicationsInProgress")),
                            intField(n.get("applicationsPendingOnAssignedObjects")),
                            intField(n.get("applicationsCompleted")),
                            intField(n.get("applicationsRejected"))));
                }
            }
            return Optional.of(new AdminManagerWorkloadAggregateEntity(Collections.unmodifiableList(rows)));
        } catch (RestClientResponseException e) {
            log.warn("{} HTTP {} {}", FN, e.getStatusCode().value(), truncate(e.getResponseBodyAsString()));
            return Optional.empty();
        } catch (Exception e) {
            log.warn("{}: разбор или сеть", FN, e);
            return Optional.empty();
        }
    }

    @Override
    public Optional<AdminManagerPropertiesDetailEntity> fetchManagerPropertiesDetail(
            String accessToken, String managerUserId) {
        if (!hasJwt(accessToken) && supabaseServiceRestClient == null) {
            log.warn("{}: нет JWT и service_role для вызова RPC", FN_PROPERTIES);
            return Optional.empty();
        }
        if (managerUserId == null || managerUserId.isBlank()) {
            return Optional.empty();
        }
        try {
            ObjectNode o = MAPPER.createObjectNode();
            o.put("p_manager_uuid", managerUserId.trim());
            String body = o.toString();
            String rpcJson = rpcPost(body, "/rpc/" + FN_PROPERTIES, accessToken.trim());
            JsonNode root = MAPPER.readTree(rpcJson);
            JsonNode blob = unwrapManagerPropertiesRpc(root, FN_PROPERTIES);
            if (blob == null || !blob.isObject()) {
                log.warn("{}: неожиданный ответ PostgREST {}", FN_PROPERTIES, truncate(repr(root)));
                return Optional.empty();
            }
            List<PropertyRow> props = parsePropertyRows(blob.get("properties"));
            List<ApplicantRow> appl = parseApplicantRows(blob.get("applicants"));
            return Optional.of(new AdminManagerPropertiesDetailEntity(
                    textField(blob.get("managerUserId")),
                    textField(blob.get("managerEmail")),
                    textField(blob.get("managerName")),
                    Collections.unmodifiableList(props),
                    Collections.unmodifiableList(appl)));
        } catch (RestClientResponseException e) {
            log.warn(
                    "{} HTTP {} {}",
                    FN_PROPERTIES,
                    e.getStatusCode().value(),
                    truncate(e.getResponseBodyAsString()));
            return Optional.empty();
        } catch (Exception e) {
            log.warn("{}: разбор или сеть", FN_PROPERTIES, e);
            return Optional.empty();
        }
    }

    private static List<ApplicantRow> parseApplicantRows(JsonNode arr) {
        List<ApplicantRow> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) {
            return out;
        }
        for (JsonNode n : arr) {
            if (n == null || !n.isObject()) {
                continue;
            }
            out.add(new ApplicantRow(
                    textField(n.get("applicantUserId")),
                    textField(n.get("applicantEmail")),
                    textField(n.get("applicantName")),
                    intField(n.get("applicationsTotal")),
                    intField(n.get("applicationsOpen")),
                    intField(n.get("propertiesTouched"))));
        }
        return out;
    }

    private static List<PropertyRow> parsePropertyRows(JsonNode arr) {
        List<PropertyRow> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) {
            return out;
        }
        for (JsonNode n : arr) {
            if (n == null || !n.isObject()) {
                continue;
            }
            out.add(new PropertyRow(
                    intField(n.get("propertyId")),
                    textField(n.get("title")),
                    textField(n.get("briefDescription")),
                    textField(n.get("moderationStatus")),
                    textField(n.get("dealType")),
                    textField(n.get("price")),
                    textField(n.get("currencyCode")),
                    intField(n.get("applicationsTotal")),
                    intField(n.get("applicationsProcessing")),
                    intField(n.get("applicationsInWork")),
                    intField(n.get("applicationsCompleted")),
                    intField(n.get("applicationsRejected"))));
        }
        return out;
    }

    private static JsonNode unwrapManagerPropertiesRpc(JsonNode root, String functionName) {
        if (root == null) {
            return null;
        }
        if (root.isObject() && root.has("properties")) {
            return root;
        }
        if (root.isArray() && root.size() > 0) {
            JsonNode first = root.get(0);
            if (first != null && first.isObject()) {
                if (first.has(functionName)) {
                    return first.get(functionName);
                }
                if (first.has("properties")) {
                    return first;
                }
            }
        }
        return null;
    }

    private static String rpcBody(String managerEmailContains) {
        if (managerEmailContains == null || managerEmailContains.isBlank()) {
            return "{}";
        }
        ObjectNode o = MAPPER.createObjectNode();
        o.put("p_email_contains", managerEmailContains.trim());
        return o.toString();
    }

    private String rpcPost(String body, String rpcPath, String accessTokenTrimmed) throws Exception {
        if (hasJwt(accessTokenTrimmed)) {
            return postgrestAnonApikeyOnly.post()
                    .uri(rpcPath)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessTokenTrimmed)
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

    private static boolean hasJwt(String accessToken) {
        return accessToken != null && !accessToken.isBlank();
    }

    /**
     * Supabase/PostgREST: при {@code Accept: application/json} часто приходит сразу тело JSON функции;
     * в других режимах — массив вида {@code [{ "fn_name": {...} }]}.
     */
    private static JsonNode unwrapRpcResult(JsonNode root, String functionName) {
        if (root == null) {
            return null;
        }
        if (root.isObject() && root.has("managers")) {
            return root;
        }
        if (root.isArray() && root.size() > 0) {
            JsonNode first = root.get(0);
            if (first != null && first.isObject()) {
                if (first.has(functionName)) {
                    return first.get(functionName);
                }
                if (first.has("managers")) {
                    return first;
                }
            }
        }
        return null;
    }

    private static String textField(JsonNode n) {
        if (n == null || n.isNull()) {
            return "";
        }
        String s = n.asText("");
        return s != null ? s : "";
    }

    private static int intField(JsonNode n) {
        if (n == null || n.isNull() || !n.isNumber()) {
            return 0;
        }
        return n.intValue();
    }

    private static String repr(JsonNode n) {
        if (n == null) {
            return "";
        }
        return n.toString();
    }

    private static String truncate(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= 520 ? s : s.substring(0, 520) + "...";
    }
}
