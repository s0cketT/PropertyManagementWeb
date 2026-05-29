package org.example.propertymanagement.repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.net.URI;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.example.propertymanagement.entity.ApplicationMetaEntity;
import org.example.propertymanagement.entity.ApplicationStatusEntity;
import org.example.propertymanagement.entity.PartyInfoEntity;
import org.example.propertymanagement.entity.PropertyApplicationDetailEntity;
import org.example.propertymanagement.entity.PropertyApplicationListEntity;
import org.example.propertymanagement.entity.PropertyFullSnapshotEntity;
import org.example.propertymanagement.entity.PropertyModerationRowEntity;
import org.example.propertymanagement.infrastructure.DbEnumLabelsRu;
import org.example.propertymanagement.infrastructure.supabase.StaffPostgrestAccess;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Repository;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * PostgREST для веб-панели: JWT сотрудника или {@code service_role}. Справочники — через anon (public read).
 */
@Repository
public class SupabasePropertyApplicationRepository implements PropertyApplicationRepository {

    private static final Logger log = LoggerFactory.getLogger(SupabasePropertyApplicationRepository.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int POSTGREST_ERR_BODY_LOG_MAX = 800;

    private final RestClient supabaseRestClient;
    private final DbEnumLabelsRu dbEnumLabelsRu;
    private final RestClient supabaseServiceRestClient;
    private final RestClient postgrestAnonApikeyOnly;
    private final StaffPostgrestAccess staffPostgrestAccess;

    public SupabasePropertyApplicationRepository(
            RestClient supabaseRestClient,
            DbEnumLabelsRu dbEnumLabelsRu,
            @Autowired(required = false) @Qualifier("supabaseServiceRestClient") RestClient supabaseServiceRestClient,
            @Qualifier("supabasePostgrestAnonApikeyOnly") RestClient postgrestAnonApikeyOnly,
            StaffPostgrestAccess staffPostgrestAccess) {
        this.supabaseRestClient = supabaseRestClient;
        this.dbEnumLabelsRu = dbEnumLabelsRu;
        this.supabaseServiceRestClient = supabaseServiceRestClient;
        this.postgrestAnonApikeyOnly = postgrestAnonApikeyOnly;
        this.staffPostgrestAccess = staffPostgrestAccess;
    }

    @Override
    public List<PropertyApplicationListEntity> findAllForManagerList(
            Integer statusId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String emailContains,
            String currentManagerUserId,
            String accessToken) {
        return loadManagerList(statusId, dateFrom, dateTo, null, emailContains, currentManagerUserId, accessToken);
    }

    @Override
    public List<PropertyApplicationListEntity> findMineForManager(
            String managerStaffId,
            Integer statusId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String emailContains,
            String currentManagerUserId,
            String accessToken) {
        return loadManagerList(statusId, dateFrom, dateTo, managerStaffId, emailContains, currentManagerUserId, accessToken);
    }

    /**
     * Чтение заявок и связанных таблиц: JWT staff или {@code service_role} (не гостевой anon).
     */
    private String staffReadGet(String accessToken, Function<UriBuilder, URI> uriSpec) {
        try {
            return staffPostgrestAccess.get(accessToken, uriSpec);
        } catch (RestClientResponseException e) {
            log.error(
                    "staffReadGet HTTP {} body={}",
                    e.getStatusCode().value(),
                    truncateForLog(e.getResponseBodyAsString()));
            throw e;
        }
    }

    private List<PropertyApplicationListEntity> loadManagerList(
            Integer statusIdFilter,
            LocalDate dateFrom,
            LocalDate dateTo,
            String assignedManagerIdFilter,
            String emailContains,
            String currentManagerUserId,
            String accessToken) {
        log.info(
                "loadManagerList: statusIdFilter={} hasServiceRole={} hasJwt={}",
                statusIdFilter,
                supabaseServiceRestClient != null,
                accessToken != null && !accessToken.isBlank());
        String json = staffReadGet(
                accessToken,
                uriBuilder -> {
                    UriBuilder ub = uriBuilder
                            .path("/property_applications")
                            .queryParam("order", "created_at.desc");
                    if (statusIdFilter != null) {
                        ub.queryParam("application_status_id", "eq." + statusIdFilter);
                    }
                    if (dateFrom != null) {
                        OffsetDateTime start = dateFrom.atStartOfDay().atOffset(ZoneOffset.UTC);
                        ub.queryParam("created_at", "gte." + start.toString());
                    }
                    if (dateTo != null) {
                        OffsetDateTime end = dateTo.atTime(LocalTime.MAX).atOffset(ZoneOffset.UTC);
                        ub.queryParam("created_at", "lte." + end.toString());
                    }
                    return ub.build();
                });

        SupabaseRestResponseLogger.log("GET /property_applications (список заявок)", json);
        JsonNode apps = readArray(json, "property_applications");
        if (apps.isEmpty()) {
            log.warn("""
                    property_applications: пустой ответ. Проверьте: 1) sql/supabase_staff_select_property_applications.sql; \
                    2) JWT staff или APP_SUPABASE_SERVICE_ROLE_KEY (гостевой anon не используется в панели); \
                    3) RLS users — sql/supabase_users_select_authenticated_unified.sql.""");
            return List.of();
        }
        log.info("Загружено строк из property_applications: {}", apps.size());

        Set<Integer> propertyIds = new HashSet<>();
        Set<String> userIds = new HashSet<>();
        Set<Integer> statusIds = new HashSet<>();

        for (JsonNode a : apps) {
            propertyIds.add(a.get("property_id").asInt());
            statusIds.add(applicationStatusIdFromApplication(a));
        }

        Map<Integer, JsonNode> propsById = fetchPropertiesByIds(propertyIds, accessToken);
        log.info("Справочник properties по id: запрошено id={}, получено строк={}", propertyIds.size(), propsById.size());
        if (propsById.size() < propertyIds.size()) {
            log.warn("Часть property_id не вернулась из /properties (RLS на public.properties?): ожидалось {}, есть {}",
                    propertyIds.size(), propsById.size());
        }
        for (JsonNode p : propsById.values()) {
            userIds.add(p.get("owner_id").asText());
        }
        for (JsonNode a : apps) {
            String aid = applicantUserIdFromApplication(a);
            if (!aid.isEmpty()) {
                userIds.add(aid);
            }
            int pid = a.get("property_id").asInt();
            JsonNode pr = propsById.get(pid);
            if (pr != null && pr.hasNonNull("manager_id")) {
                String mid = pr.get("manager_id").asText();
                if (mid != null && !mid.isBlank()) {
                    userIds.add(mid);
                }
            }
        }

        StatusLabelAndRaw statusMaps = fetchApplicationStatusLabelAndRaw(statusIds, accessToken);
        Map<String, JsonNode> usersById = fetchUsersByIds(userIds, accessToken);
        log.info("Пользователи для списка: запрошено uuid={}, получено={}", userIds.size(), usersById.size());
        Map<Integer, JsonNode> locByPropertyId = fetchLocationsByPropertyIds(propertyIds, accessToken);

        List<PropertyApplicationListEntity> out = new ArrayList<>();
        for (JsonNode a : apps) {
            int propertyId = a.get("property_id").asInt();
            JsonNode prop = propsById.get(propertyId);
            String ownerId = null;
            String propertyTitle;
            if (prop != null) {
                ownerId = prop.get("owner_id").asText();
                propertyTitle = textOrEmpty(prop.get("title"));
            } else {
                log.warn(
                        "Заявка id={}: property_id={} не найден в ответе /properties (RLS или нет строки). Показываем заявку с заглушкой.",
                        a.get("id").asInt(), propertyId);
                propertyTitle = "Объявление №" + propertyId + " (данные объекта недоступны)";
            }
            JsonNode seller = ownerId != null ? usersById.get(ownerId) : null;
            String applicantId = applicantUserIdFromApplication(a);
            JsonNode applicant = applicantId.isEmpty() ? null : usersById.get(applicantId);
            JsonNode loc = locByPropertyId.get(propertyId);

            String locationShort = formatLocation(loc);
            int sid = applicationStatusIdFromApplication(a);
            String statusName = statusMaps.labelById().getOrDefault(sid, "");
            String rawName = statusMaps.rawById().getOrDefault(sid, "");
            String propManagerId = "";
            if (prop != null && prop.hasNonNull("manager_id")) {
                propManagerId = prop.get("manager_id").asText().trim();
            }
            if (assignedManagerIdFilter != null
                    && !assignedManagerIdFilter.isBlank()
                    && !assignedManagerIdFilter.trim().equals(propManagerId)) {
                continue;
            }
            JsonNode managerNode = !propManagerId.isEmpty() ? usersById.get(propManagerId) : null;
            String assignedManagerEmail = textOrEmpty(managerNode != null ? managerNode.get("email") : null);
            boolean canTake =
                    "В обработке".equals(rawName)
                            && currentManagerUserId != null
                            && (propManagerId.isEmpty()
                                    || propManagerId.equals(currentManagerUserId.trim()));
            boolean canFinish = "В работе".equals(rawName)
                    && currentManagerUserId != null
                    && !propManagerId.isEmpty()
                    && currentManagerUserId.equals(propManagerId);
            String applicantEmail = textOrEmpty(applicant != null ? applicant.get("email") : null);
            String applicantName = textOrEmpty(applicant != null ? applicant.get("name") : null);
            String applicantPhone = textOrEmpty(applicant != null ? applicant.get("phone") : null);
            String ownerPhone = textOrEmpty(seller != null ? seller.get("phone") : null);

            var row = new PropertyApplicationListEntity(
                    a.get("id").asLong(),
                    propertyTitle,
                    locationShort,
                    textOrEmpty(seller != null ? seller.get("name") : null),
                    textOrEmpty(seller != null ? seller.get("email") : null),
                    ownerPhone,
                    applicantName,
                    applicantEmail,
                    applicantPhone,
                    assignedManagerEmail,
                    statusName,
                    parseOffset(a.get("created_at")),
                    canTake,
                    canFinish
            );
            if (matchesEmailFilter(
                    row.applicantName(),
                    row.applicantEmail(),
                    row.applicantPhone(),
                    row.ownerName(),
                    row.ownerEmail(),
                    row.ownerPhone(),
                    row.assignedManagerEmail(),
                    emailContains)) {
                out.add(row);
            }
        }
        log.info("Итог списка заявок для UI: {} карточек", out.size());
        return out;
    }

    private static boolean matchesEmailFilter(
            String applicantName,
            String applicantEmail,
            String applicantPhone,
            String ownerName,
            String ownerEmail,
            String ownerPhone,
            String assignedEmail,
            String filter) {
        if (filter == null || filter.isBlank()) {
            return true;
        }
        String q = filter.trim().toLowerCase(Locale.ROOT);
        return (applicantEmail != null && applicantEmail.toLowerCase(Locale.ROOT).contains(q))
                || (applicantName != null && applicantName.toLowerCase(Locale.ROOT).contains(q))
                || (applicantPhone != null && applicantPhone.toLowerCase(Locale.ROOT).contains(q))
                || (ownerEmail != null && ownerEmail.toLowerCase(Locale.ROOT).contains(q))
                || (ownerName != null && ownerName.toLowerCase(Locale.ROOT).contains(q))
                || (ownerPhone != null && ownerPhone.toLowerCase(Locale.ROOT).contains(q))
                || (assignedEmail != null && assignedEmail.toLowerCase(Locale.ROOT).contains(q));
    }

    @Override
    public List<ApplicationStatusEntity> findAllApplicationStatuses(String accessToken) {
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/application_statuses")
                        .queryParam("order", "id.asc")
                        .build());
        SupabaseRestResponseLogger.log("GET /application_statuses (справочник заявок)", json);
        List<ApplicationStatusEntity> list = new ArrayList<>();
        for (JsonNode s : readArray(json, "application_statuses all")) {
            list.add(new ApplicationStatusEntity(
                    s.get("id").asInt(),
                    dbEnumLabelsRu.label("application_statuses", s.get("name").asText())));
        }
        return list;
    }

    /** Статусы заявок: {@code application_statuses}. */
    private StatusLabelAndRaw fetchApplicationStatusLabelAndRaw(Set<Integer> ids, String accessToken) {
        if (ids.isEmpty()) {
            return new StatusLabelAndRaw(Map.of(), Map.of());
        }
        String in = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/application_statuses")
                        .queryParam("id", "in.(" + in + ")")
                        .queryParam("select", "id,name")
                        .build());
        Map<Integer, String> labelById = new HashMap<>();
        Map<Integer, String> rawById = new HashMap<>();
        for (JsonNode s : readArray(json, "application_statuses batch")) {
            int id = s.get("id").asInt();
            String raw = s.get("name").asText();
            rawById.put(id, raw);
            labelById.put(id, dbEnumLabelsRu.label("application_statuses", raw));
        }
        return new StatusLabelAndRaw(labelById, rawById);
    }

    @Override
    @SuppressWarnings("unused")
    public Optional<PropertyApplicationDetailEntity> findDetailByApplicationId(
            long applicationId, String viewerUserId, String accessToken) {
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/property_applications")
                        .queryParam("id", "eq." + applicationId)
                        .build());

        SupabaseRestResponseLogger.log("GET /property_applications?id=eq." + applicationId, json);
        JsonNode arr = readArray(json, "property_applications detail");
        if (arr.isEmpty()) {
            return Optional.empty();
        }
        JsonNode a = arr.get(0);
        int propertyId = a.get("property_id").asInt();
        String applicantId = applicantUserIdFromApplication(a);

        JsonNode prop = fetchSingleProperty(propertyId, accessToken);
        if (prop == null) {
            return Optional.empty();
        }
        String ownerId = prop.get("owner_id").asText();
        String propManagerId = prop.hasNonNull("manager_id") ? prop.get("manager_id").asText().trim() : "";

        Set<String> partyIds = new HashSet<>();
        partyIds.add(ownerId);
        if (!applicantId.isEmpty()) {
            partyIds.add(applicantId);
        }
        if (!propManagerId.isEmpty()) {
            partyIds.add(propManagerId);
        }
        Map<String, JsonNode> users = fetchUsersByIds(partyIds, accessToken);
        JsonNode buyer = users.get(applicantId);
        JsonNode seller = users.get(ownerId);

        int stId = applicationStatusIdFromApplication(a);
        StatusLabelAndRaw st = fetchApplicationStatusLabelAndRaw(Set.of(stId), accessToken);
        String statusName = st.labelById().getOrDefault(stId, "");
        String rawApplicationStatus = st.rawById().getOrDefault(stId, "");
        String rawStatus = mapApplicationStatusToLegacyRaw(rawApplicationStatus);
        JsonNode assignedNode = !propManagerId.isEmpty() ? users.get(propManagerId) : null;
        String assignedManagerEmail = textOrEmpty(assignedNode != null ? assignedNode.get("email") : null);
        boolean canTake =
                "В обработке".equals(rawApplicationStatus)
                        && viewerUserId != null
                        && (propManagerId.isEmpty() || propManagerId.equals(viewerUserId.trim()));
        boolean canFinish = "В работе".equals(rawApplicationStatus)
                && viewerUserId != null
                && !propManagerId.isEmpty()
                && viewerUserId.equals(propManagerId);

        String managerPortalNote =
                prop.hasNonNull("manager_comment") ? textOrEmpty(prop.get("manager_comment")).trim() : "";

        ApplicationMetaEntity meta = new ApplicationMetaEntity(
                a.get("id").asLong(),
                statusName,
                applicationTextField(a, "comment", "message"),
                managerPortalNote.isEmpty() ? null : managerPortalNote,
                parseOffset(a.get("created_at")),
                null,
                canTake,
                assignedManagerEmail,
                canFinish,
                rawStatus
        );

        PartyInfoEntity buyerInfo = toParty(buyer);
        PartyInfoEntity sellerInfo = toParty(seller);

        PropertyFullSnapshotEntity snapshot = loadPropertySnapshotViaRpc(propertyId, viewerUserId, accessToken);
        if (snapshot == null) {
            return Optional.empty();
        }

        return Optional.of(new PropertyApplicationDetailEntity(meta, buyerInfo, sellerInfo, snapshot));
    }

    private PropertyFullSnapshotEntity loadPropertySnapshotViaRpc(int propertyId, String staffUserId, String accessToken) {
        String userUuid = staffUserId != null && !staffUserId.isBlank()
                ? staffUserId.trim()
                : "00000000-0000-0000-0000-000000000000";
        String body;
        try {
            body = MAPPER.createObjectNode().put("p_user_uuid", userUuid).toString();
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось собрать тело RPC get_properties_with_favorite", e);
        }
        String rpcJson = staffPostgrestAccess.post(accessToken, "/rpc/get_properties_with_favorite", body);
        JsonNode arr = readArray(rpcJson, "rpc/get_properties_with_favorite");
        for (JsonNode row : arr) {
            if (row.path("id").asInt() == propertyId) {
                return RpcPropertySnapshotMapper.fromRpcRow(row);
            }
        }
        log.warn(
                "RPC get_properties_with_favorite не вернул объект id={} (RLS staff или объект вне каталога гостя)",
                propertyId);
        return null;
    }

    private JsonNode fetchSingleProperty(int propertyId, String accessToken) {
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/properties")
                        .queryParam("id", "eq." + propertyId)
                        .queryParam("select", "id,title,owner_id,manager_id,manager_comment")
                        .build());
        JsonNode arr = readArray(json, "properties single");
        return arr.isEmpty() ? null : arr.get(0);
    }

    private PartyInfoEntity toParty(JsonNode u) {
        if (u == null) {
            return new PartyInfoEntity("", "", "", "");
        }
        return new PartyInfoEntity(
                textOrEmpty(u.get("name")),
                textOrEmpty(u.get("email")),
                textOrEmpty(u.path("seller_type_name")),
                textOrEmpty(u.get("phone"))
        );
    }

    private Map<Integer, JsonNode> fetchPropertiesByIds(Set<Integer> ids, String accessToken) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String in = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/properties")
                        .queryParam("id", "in.(" + in + ")")
                        .queryParam("select", "id,title,owner_id,manager_id,manager_comment")
                        .build());
        Map<Integer, JsonNode> map = new HashMap<>();
        for (JsonNode p : readArray(json, "properties batch")) {
            map.put(p.get("id").asInt(), p);
        }
        return map;
    }

    private record StatusLabelAndRaw(Map<Integer, String> labelById, Map<Integer, String> rawById) {
    }

    @Override
    public void takeApplicationInProgress(long applicationId, String managerStaffId, String accessToken) {
        if (managerStaffId == null || managerStaffId.isBlank()) {
            throw new IllegalArgumentException("Нет id менеджера.");
        }
        Optional<JsonNode> opt = fetchPropertyApplicationRow(applicationId, accessToken);
        if (opt.isEmpty()) {
            throw new IllegalStateException("Заявка не найдена.");
        }
        JsonNode a = opt.get();
        int propertyId = a.get("property_id").asInt();

        JsonNode prop = fetchSingleProperty(propertyId, accessToken);
        if (prop == null) {
            throw new IllegalStateException("Объявление по заявке не найдено.");
        }

        int pendingId = findApplicationStatusIdByNameWithStaff("В обработке", accessToken)
                .orElseThrow(() -> new IllegalStateException(
                        "В БД нет статуса заявки «В обработке» (справочник application_statuses)."));
        int st = applicationStatusIdFromApplication(a);
        if (st != pendingId) {
            throw new IllegalStateException("Взять в работу можно только заявку в статусе «В обработке».");
        }

        String propMgr = "";
        if (prop.hasNonNull("manager_id")) {
            propMgr = prop.get("manager_id").asText().trim();
        }
        if (!propMgr.isEmpty() && !propMgr.equals(managerStaffId.trim())) {
            throw new IllegalStateException("Объявление уже закреплено за другим менеджером.");
        }

        int inWork = findApplicationStatusIdByNameWithStaff("В работе", accessToken)
                .orElseThrow(() -> new IllegalStateException(
                        "В БД нет статуса заявки «В работе» (справочник application_statuses)."));

        if (propMgr.isEmpty()) {
            ObjectNode assignMgr = MAPPER.createObjectNode();
            assignMgr.put("manager_id", managerStaffId.trim());
            patchPropertyRow(propertyId, assignMgr, accessToken);
        }

        ObjectNode body = MAPPER.createObjectNode();
        body.put("application_status_id", inWork);
        patchPropertyApplication(applicationId, body, accessToken);
    }

    @Override
    public void setApplicationFinalStatus(
            long applicationId, boolean cancel, String managerUserId, String managerNote, String accessToken) {
        Optional<JsonNode> opt = fetchPropertyApplicationRow(applicationId, accessToken);
        if (opt.isEmpty()) {
            throw new IllegalStateException("Заявка не найдена.");
        }
        JsonNode a = opt.get();
        int propertyId = a.get("property_id").asInt();
        JsonNode prop = fetchSingleProperty(propertyId, accessToken);
        if (prop == null) {
            throw new IllegalStateException("Объявление по заявке не найдено.");
        }
        String propMgr = "";
        if (prop.hasNonNull("manager_id")) {
            propMgr = prop.get("manager_id").asText().trim();
        }
        int inWorkId = findApplicationStatusIdByNameWithStaff("В работе", accessToken)
                .orElseThrow(() -> new IllegalStateException(
                        "В БД нет статуса заявки «В работе» (справочник application_statuses)."));
        if (applicationStatusIdFromApplication(a) != inWorkId) {
            throw new IllegalStateException("Завершить или отменить можно только заявку в статусе «В работе».");
        }
        String uid = managerUserId != null ? managerUserId.trim() : "";
        if (propMgr.isEmpty() || !propMgr.equals(uid)) {
            throw new IllegalStateException("Действие доступно только закреплённому за объявлением менеджеру.");
        }
        int nextId = cancel
                ? findApplicationStatusIdByNameWithStaff("Отклонена", accessToken)
                        .orElseThrow(() -> new IllegalStateException("В БД нет статуса заявки «Отклонена»."))
                : findApplicationStatusIdByNameWithStaff("Выполнена", accessToken)
                        .orElseThrow(() -> new IllegalStateException(
                                "В БД нет статуса заявки «Выполнена» (справочник application_statuses)."));
        ObjectNode body = MAPPER.createObjectNode();
        body.put("application_status_id", nextId);
        patchPropertyApplication(applicationId, body, accessToken);
        if (managerNote != null && !managerNote.isBlank()) {
            ObjectNode pbody = MAPPER.createObjectNode();
            pbody.put("manager_comment", managerNote.trim());
            patchPropertyRow(propertyId, pbody, accessToken);
        }
    }

    private Optional<JsonNode> fetchPropertyApplicationRow(long applicationId, String accessToken) {
        String j = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/property_applications")
                        .queryParam("id", "eq." + applicationId)
                        .build());
        JsonNode arr = readArray(j, "property_applications by id");
        return arr.isEmpty() ? Optional.empty() : Optional.of(arr.get(0));
    }

    private void patchPropertyApplication(long applicationId, ObjectNode body, String accessToken) {
        String json;
        try {
            json = MAPPER.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Не удалось сформировать тело PATCH для property_applications", e);
        }
        boolean jwt = accessToken != null && !accessToken.isBlank();
        try {
            if (supabaseServiceRestClient != null) {
                supabaseServiceRestClient.patch()
                        .uri(uriBuilder -> uriBuilder
                                .path("/property_applications")
                                .queryParam("id", "eq." + applicationId)
                                .build())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(json)
                        .retrieve()
                        .toBodilessEntity();
            } else if (jwt) {
                postgrestAnonApikeyOnly.patch()
                        .uri(uriBuilder -> uriBuilder
                                .path("/property_applications")
                                .queryParam("id", "eq." + applicationId)
                                .build())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(json)
                        .retrieve()
                        .toBodilessEntity();
            } else {
                throw new IllegalStateException(
                        "Нет JWT сессии Supabase и не задан APP_SUPABASE_SERVICE_ROLE_KEY. "
                                + "Выполните sql/supabase_staff_update_property_applications.sql в Supabase и войдите заново.");
            }
        } catch (RestClientResponseException e) {
            log.error(
                    "PATCH property_applications id={} HTTP {} body={}",
                    applicationId,
                    e.getStatusCode().value(),
                    truncateForLog(e.getResponseBodyAsString()));
            throw e;
        }
        log.info("property_applications id={} обновлена (PATCH)", applicationId);
    }

    @Override
    public List<PropertyModerationRowEntity> findPropertiesByModerationStatusId(
            int moderationStatusId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String titleContains,
            String ownerEmailContains,
            String accessToken) {
        boolean jwt = accessToken != null && !accessToken.isBlank();
        java.util.function.Function<UriBuilder, java.net.URI> moderationPropertiesListUri = uriBuilder -> {
            // Без embed users(email): иначе PostgREST может вернуть JSON-объект с ошибкой (PGRST…), если
            // вложенный SELECT к public.users режет RLS или связь неоднозначна. Почты догружаем отдельно.
            UriBuilder ub = uriBuilder
                    .path("/properties")
                    .queryParam("moderation_status_id", "eq." + moderationStatusId)
                    .queryParam("order", "created_at.desc")
                    .queryParam("select", "id,title,moderation_status_id,created_at,owner_id");
            if (dateFrom != null) {
                OffsetDateTime start = dateFrom.atStartOfDay().atOffset(ZoneOffset.UTC);
                ub.queryParam("created_at", "gte." + start);
            }
            if (dateTo != null) {
                OffsetDateTime end = dateTo.atTime(LocalTime.MAX).atOffset(ZoneOffset.UTC);
                ub.queryParam("created_at", "lte." + end);
            }
            if (titleContains != null && !titleContains.isBlank()) {
                String safe = titleContains.trim().replace("%", "").replace("_", "");
                if (!safe.isEmpty()) {
                    ub.queryParam("title", "ilike.*" + safe + "*");
                }
            }
            return ub.build();
        };
        String apiMode = supabaseServiceRestClient != null
                ? "service_role"
                : (jwt ? "anon_apikey_plus_jwt" : "none");
        log.info(
                "findPropertiesByModerationStatusId: mode={} filter moderation_status_id=eq.{} dateFrom={} dateTo={} titleFilter={} jwtPresent={}",
                apiMode,
                moderationStatusId,
                dateFrom,
                dateTo,
                titleContains,
                jwt);
        if (!staffPostgrestAccess.hasStaffCredentials(accessToken)) {
            log.warn(
                    "Очередь модерации: {} Войдите как администратор/менеджер или задайте APP_SUPABASE_SERVICE_ROLE_KEY. "
                            + "sql/supabase_staff_select_properties_moderation.sql",
                    StaffPostgrestAccess.STAFF_CREDENTIALS_REQUIRED);
            return List.of();
        }
        String json;
        try {
            json = staffPostgrestAccess.get(accessToken, moderationPropertiesListUri);
        } catch (RestClientResponseException e) {
            log.error(
                    "GET /properties (moderation queue) HTTP {} body={}",
                    e.getStatusCode().value(),
                    truncateForLog(e.getResponseBodyAsString()));
            throw e;
        }
        JsonNode arr = readArray(json, "properties moderation");
        log.info("findPropertiesByModerationStatusId: PostgREST returned array length={} (raw properties rows)", arr.size());
        List<PropertyModerationRowEntity> out = new ArrayList<>();
        Set<String> ownerIdsNeedingEmail = new HashSet<>();
        List<JsonNode> nodes = new ArrayList<>();
        for (JsonNode p : arr) {
            nodes.add(p);
            if (embeddedOwnerEmail(p).isEmpty() && p.hasNonNull("owner_id")) {
                ownerIdsNeedingEmail.add(p.get("owner_id").asText());
            }
        }
        Map<String, String> emailByOwnerId = fetchUserEmailsByOwnerIds(ownerIdsNeedingEmail, accessToken);
        for (JsonNode p : nodes) {
            int pid = p.get("id").asInt();
            int msid = p.get("moderation_status_id").asInt();
            String modLabel = moderationStatusLabel(msid);
            OffsetDateTime created = parsePropertyCreatedAt(p.get("created_at"));
            String ownerEmail = embeddedOwnerEmail(p);
            if (ownerEmail.isEmpty() && p.hasNonNull("owner_id")) {
                ownerEmail = emailByOwnerId.getOrDefault(p.get("owner_id").asText(), "");
            }
            out.add(new PropertyModerationRowEntity(
                    pid,
                    textOrEmpty(p.get("title")),
                    modLabel,
                    msid,
                    created,
                    ownerEmail
            ));
        }
        if (ownerEmailContains != null && !ownerEmailContains.isBlank()) {
            String needle = ownerEmailContains.trim().toLowerCase(Locale.ROOT);
            int before = out.size();
            out = out.stream()
                    .filter(r -> r.ownerEmail() != null
                            && !r.ownerEmail().isBlank()
                            && r.ownerEmail().toLowerCase(Locale.ROOT).contains(needle))
                    .collect(Collectors.toList());
            log.info("findPropertiesByModerationStatusId: after owner email filter: {} -> {} row(s)", before, out.size());
        }
        if (out.isEmpty() && arr.size() > 0) {
            log.warn("findPropertiesByModerationStatusId: в PostgREST пришли строки properties, но после сборки/фильтра email список пуст — проверьте вложенный users(email).");
        }
        return out;
    }

    private static String truncateForLog(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= POSTGREST_ERR_BODY_LOG_MAX ? s : s.substring(0, POSTGREST_ERR_BODY_LOG_MAX) + "...";
    }

    private static String embeddedOwnerEmail(JsonNode propertyRow) {
        JsonNode u = propertyRow.get("users");
        if (u == null || u.isNull()) {
            return "";
        }
        if (u.isObject()) {
            return textOrEmpty(u.get("email"));
        }
        if (u.isArray() && u.size() > 0) {
            return textOrEmpty(u.get(0).get("email"));
        }
        return "";
    }

    private Map<String, String> fetchUserEmailsByOwnerIds(Set<String> ownerIds, String accessToken) {
        if (ownerIds.isEmpty()) {
            return Map.of();
        }
        String inList = ownerIds.stream().sorted().collect(Collectors.joining(","));
        if (!staffPostgrestAccess.hasStaffCredentials(accessToken)) {
            log.warn("fetchUserEmailsByOwnerIds: нет JWT/service_role, пропуск {} id", ownerIds.size());
            return Map.of();
        }
        String json;
        try {
            json = staffPostgrestAccess.get(
                    accessToken,
                    uriBuilder -> uriBuilder
                            .path("/users")
                            .queryParam("id", "in.(" + inList + ")")
                            .queryParam("select", "id,email")
                            .build());
        } catch (Exception e) {
            log.warn("fetchUserEmailsByOwnerIds failed: count={} err={}", ownerIds.size(), e.getMessage());
            return Map.of();
        }
        JsonNode arr = readArray(json, "users by owner ids");
        Map<String, String> map = new HashMap<>();
        for (JsonNode u : arr) {
            if (u.hasNonNull("id")) {
                map.put(u.get("id").asText(), textOrEmpty(u.get("email")));
            }
        }
        log.info("fetchUserEmailsByOwnerIds: requestedIds={} loadedEmails={}", ownerIds.size(), map.size());
        return map;
    }

    @Override
    public Optional<PropertyFullSnapshotEntity> findPropertyFullSnapshotByPropertyId(
            int propertyId, String staffUserId, String accessToken) {
        return Optional.ofNullable(loadPropertySnapshotViaRpc(propertyId, staffUserId, accessToken));
    }

    @Override
    public Optional<Integer> findPropertyModerationStatusId(int propertyId, String accessToken) {
        if (!staffPostgrestAccess.hasStaffCredentials(accessToken)) {
            return Optional.empty();
        }
        String json = staffPostgrestAccess.get(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/properties")
                        .queryParam("id", "eq." + propertyId)
                        .queryParam("select", "moderation_status_id")
                        .build());
        JsonNode arr = readArray(json, "properties moderation_status_id");
        if (arr.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(arr.get(0).get("moderation_status_id").asInt());
    }

    private String moderationStatusLabel(int moderationStatusId) {
        String json = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/moderation_statuses")
                        .queryParam("id", "eq." + moderationStatusId)
                        .queryParam("select", "name")
                        .build())
                .retrieve()
                .body(String.class);
        JsonNode arr = readArray(json, "moderation_statuses one");
        if (arr.isEmpty()) {
            return "—";
        }
        return dbEnumLabelsRu.label("moderation_statuses", arr.get(0).get("name").asText());
    }

    private static OffsetDateTime parsePropertyCreatedAt(JsonNode n) {
        if (n == null || n.isNull()) {
            return null;
        }
        if (n.isTextual()) {
            return parseOffsetString(n.asText().replace(" ", "T") + "Z");
        }
        return null;
    }

    @Override
    public void updatePropertyModerationStatus(int propertyId, int moderationStatusId, String accessToken) {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("moderation_status_id", moderationStatusId);
        patchPropertyRow(propertyId, body, accessToken);
    }

    @Override
    public void updatePropertyApproveWithAdmin(int propertyId, int moderationStatusId, String adminUserId, String accessToken) {
        if (adminUserId == null || adminUserId.isBlank()) {
            throw new IllegalArgumentException("admin_id обязателен для одобрения.");
        }
        ObjectNode body = MAPPER.createObjectNode();
        body.put("moderation_status_id", moderationStatusId);
        body.put("admin_id", adminUserId.trim());
        body.putNull("admin_comment");
        patchPropertyRow(propertyId, body, accessToken);
    }

    @Override
    public void updatePropertyRejectWithAdmin(
            int propertyId, int moderationStatusId, String adminUserId, String adminComment, String accessToken) {
        if (adminUserId == null || adminUserId.isBlank()) {
            throw new IllegalArgumentException("admin_id обязателен для отклонения.");
        }
        ObjectNode body = MAPPER.createObjectNode();
        body.put("moderation_status_id", moderationStatusId);
        body.put("admin_id", adminUserId.trim());
        if (adminComment != null && !adminComment.isBlank()) {
            body.put("admin_comment", adminComment.trim());
        } else {
            body.putNull("admin_comment");
        }
        patchPropertyRow(propertyId, body, accessToken);
    }

    private void patchPropertyRow(int propertyId, ObjectNode body, String accessToken) {
        String json;
        try {
            json = MAPPER.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Не удалось сформировать тело PATCH для properties", e);
        }
        boolean jwt = accessToken != null && !accessToken.isBlank();
        try {
            if (jwt) {
                postgrestAnonApikeyOnly.patch()
                        .uri(uriBuilder -> uriBuilder
                                .path("/properties")
                                .queryParam("id", "eq." + propertyId)
                                .build())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(json)
                        .retrieve()
                        .toBodilessEntity();
                log.info("properties id={} PATCH (JWT staff) body={}", propertyId, truncateForLog(json));
                return;
            }
            if (supabaseServiceRestClient == null) {
                throw new IllegalStateException(
                        "Нет JWT сессии Supabase или не задан APP_SUPABASE_SERVICE_ROLE_KEY. "
                                + "Выполните sql/supabase_staff_update_properties_moderation.sql в Supabase и войдите заново.");
            }
            supabaseServiceRestClient.patch()
                    .uri(uriBuilder -> uriBuilder
                            .path("/properties")
                            .queryParam("id", "eq." + propertyId)
                            .build())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json)
                    .retrieve()
                    .toBodilessEntity();
            log.info("properties id={} PATCH (service_role) body={}", propertyId, truncateForLog(json));
        } catch (RestClientResponseException e) {
            log.error(
                    "PATCH properties id={} HTTP {} body={}",
                    propertyId,
                    e.getStatusCode().value(),
                    truncateForLog(e.getResponseBodyAsString()));
            throw e;
        }
    }

    @Override
    public List<ApplicationStatusEntity> findAllModerationStatuses() {
        String json = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/moderation_statuses")
                        .queryParam("order", "id.asc")
                        .build())
                .retrieve()
                .body(String.class);
        SupabaseRestResponseLogger.log("GET /moderation_statuses (справочник)", json);
        List<ApplicationStatusEntity> list = new ArrayList<>();
        for (JsonNode s : readArray(json, "moderation_statuses all")) {
            list.add(new ApplicationStatusEntity(
                    s.get("id").asInt(),
                    dbEnumLabelsRu.label("moderation_statuses", s.get("name").asText())));
        }
        return list;
    }

    @Override
    public Optional<Integer> findModerationStatusIdByName(String name) {
        String json = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/moderation_statuses")
                        .queryParam("name", "eq." + name)
                        .queryParam("select", "id")
                        .build())
                .retrieve()
                .body(String.class);
        JsonNode arr = readArray(json, "moderation_statuses by name");
        return arr.isEmpty() ? Optional.empty() : Optional.of(arr.get(0).get("id").asInt());
    }

    @Override
    public Optional<Integer> findApplicationStatusIdByName(String name) {
        return findApplicationStatusIdByNameWithStaff(name, null);
    }

    private Optional<Integer> findApplicationStatusIdByNameWithStaff(String name, String accessToken) {
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/application_statuses")
                        .queryParam("name", "eq." + name)
                        .queryParam("select", "id")
                        .build());
        JsonNode arr = readArray(json, "application_statuses by name");
        return arr.isEmpty() ? Optional.empty() : Optional.of(arr.get(0).get("id").asInt());
    }

    private Map<String, JsonNode> fetchUsersByIds(Set<String> ids, String accessToken) {
        List<String> clean =
                ids.stream().filter(id -> id != null && !id.isBlank()).map(String::trim).distinct().toList();
        if (clean.isEmpty()) {
            return Map.of();
        }
        String in = String.join(",", clean);
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/users")
                        .queryParam("id", "in.(" + in + ")")
                        .queryParam("select", "id,name,email,phone,seller_type_id")
                        .build());

        Set<Integer> sellerTypeIds = new HashSet<>();
        JsonNode arr = readArray(json, "users batch");
        for (JsonNode u : arr) {
            if (u.hasNonNull("seller_type_id")) {
                sellerTypeIds.add(u.get("seller_type_id").asInt());
            }
        }
        Map<Integer, String> sellerTypeNames = fetchSellerTypeNames(sellerTypeIds, accessToken);

        Map<String, JsonNode> map = new HashMap<>();
        for (JsonNode u : arr) {
            String id = u.get("id").asText();
            String stName = "";
            if (u.hasNonNull("seller_type_id")) {
                stName = sellerTypeNames.getOrDefault(u.get("seller_type_id").asInt(), "");
            }
            ObjectNode enriched = MAPPER.createObjectNode();
            enriched.put("name", textOrEmpty(u.get("name")));
            enriched.put("email", textOrEmpty(u.get("email")));
            enriched.put("phone", textOrEmpty(u.get("phone")));
            if (stName.isEmpty()) {
                enriched.putNull("seller_type_name");
            } else {
                enriched.put("seller_type_name", dbEnumLabelsRu.label("seller_types", stName));
            }
            map.put(id, enriched);
        }
        return map;
    }

    private Map<Integer, String> fetchSellerTypeNames(Set<Integer> ids, String accessToken) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String in = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/seller_types")
                        .queryParam("id", "in.(" + in + ")")
                        .queryParam("select", "id,name")
                        .build());
        Map<Integer, String> map = new HashMap<>();
        for (JsonNode s : readArray(json, "seller_types batch")) {
            map.put(s.get("id").asInt(), s.get("name").asText());
        }
        return map;
    }

    private Map<Integer, JsonNode> fetchLocationsByPropertyIds(Set<Integer> propertyIds, String accessToken) {
        if (propertyIds.isEmpty()) {
            return Map.of();
        }
        String in = propertyIds.stream().map(String::valueOf).collect(Collectors.joining(","));
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/property_locations")
                        .queryParam("property_id", "in.(" + in + ")")
                        .queryParam("select", "property_id,city,street,house")
                        .build());
        Map<Integer, JsonNode> map = new HashMap<>();
        for (JsonNode loc : readArray(json, "property_locations batch")) {
            map.put(loc.get("property_id").asInt(), loc);
        }
        return map;
    }

    private static String formatLocation(JsonNode loc) {
        if (loc == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        addIfPresent(parts, loc, "city");
        addIfPresent(parts, loc, "street");
        addIfPresent(parts, loc, "house");
        return String.join(", ", parts);
    }

    private static void addIfPresent(List<String> parts, JsonNode loc, String field) {
        if (loc.hasNonNull(field)) {
            String v = loc.get(field).asText().trim();
            if (!v.isEmpty()) {
                parts.add(v);
            }
        }
    }

    private JsonNode readArray(String json, String context) {
        try {
            JsonNode n = MAPPER.readTree(json);
            if (n.isArray()) {
                return n;
            }
            if (n.isObject()) {
                String code = n.has("code") ? n.get("code").asText() : "";
                String msg = n.has("message") ? n.get("message").asText() : n.toString();
                String details = n.has("details") ? n.get("details").asText() : "";
                log.error(
                        "readArray({}): PostgREST вернул объект вместо массива — code={} message={} details={}",
                        context,
                        code,
                        truncateForLog(msg),
                        truncateForLog(details));
            }
            return MAPPER.createArrayNode();
        } catch (Exception e) {
            log.error("readArray({}): не удалось разобрать JSON", context, e);
            throw new IllegalStateException("Ожидался JSON-массив от Supabase: " + context, e);
        }
    }

    private static String textOrEmpty(JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) {
            return "";
        }
        return n.asText();
    }

    private static OffsetDateTime parseOffset(JsonNode n) {
        if (n == null || n.isNull()) {
            return null;
        }
        if (n.isTextual()) {
            return parseOffsetString(n.asText());
        }
        return null;
    }

    private static int applicationStatusIdFromApplication(JsonNode a) {
        if (a.hasNonNull("application_status_id")) {
            return a.get("application_status_id").asInt();
        }
        if (a.hasNonNull("moderation_status_id")) {
            return a.get("moderation_status_id").asInt();
        }
        if (a.hasNonNull("status_id")) {
            return a.get("status_id").asInt();
        }
        return 0;
    }

    private static String applicantUserIdFromApplication(JsonNode a) {
        if (a.hasNonNull("applicant_user_id")) {
            return a.get("applicant_user_id").asText();
        }
        if (a.hasNonNull("applicant_id")) {
            return a.get("applicant_id").asText();
        }
        return "";
    }

    /** Для шаблонов — коды New / In progress / Completed / Cancelled ({@code applicationStatusRaw}). */
    private static String mapApplicationStatusToLegacyRaw(String statusNameRu) {
        if (statusNameRu == null || statusNameRu.isEmpty()) {
            return "";
        }
        return switch (statusNameRu) {
            case "В обработке" -> "New";
            case "В работе" -> "In progress";
            case "Выполнена" -> "Completed";
            case "Отклонена", "Отклонено" -> "Cancelled";
            default -> statusNameRu;
        };
    }

    private static String applicationTextField(JsonNode a, String primary, String fallback) {
        if (a == null) {
            return null;
        }
        if (a.hasNonNull(primary)) {
            String t = a.get(primary).asText();
            if (t != null && !t.isBlank()) {
                return t;
            }
        }
        if (a.hasNonNull(fallback)) {
            String t = a.get(fallback).asText();
            return t != null && !t.isBlank() ? t : null;
        }
        return null;
    }

    /**
     * PostgREST/Supabase иногда отдают дату с пробелом между датой и временем вместо {@code T}.
     */
    private static OffsetDateTime parseOffsetString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.trim();
        if (!s.contains("T") && s.length() > 10 && s.charAt(10) == ' ') {
            s = s.substring(0, 10) + "T" + s.substring(11);
        }
        try {
            return OffsetDateTime.parse(s);
        } catch (DateTimeParseException e) {
            log.warn("Не удалось разобрать дату: {}", raw);
            return null;
        }
    }
}
