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
 * Доступ к данным через Supabase REST (PostgREST): {@code apikey} + Bearer anon key.
 */
@Repository
public class SupabasePropertyApplicationRepository implements PropertyApplicationRepository {

    private static final Logger log = LoggerFactory.getLogger(SupabasePropertyApplicationRepository.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int POSTGREST_ERR_BODY_LOG_MAX = 800;
    private static final String FAVORITE_FN_USER = "00000000-0000-0000-0000-000000000000";

    private final RestClient supabaseRestClient;
    private final DbEnumLabelsRu dbEnumLabelsRu;
    private final RestClient supabaseServiceRestClient;
    private final RestClient postgrestAnonApikeyOnly;

    public SupabasePropertyApplicationRepository(
            RestClient supabaseRestClient,
            DbEnumLabelsRu dbEnumLabelsRu,
            @Autowired(required = false) @Qualifier("supabaseServiceRestClient") RestClient supabaseServiceRestClient,
            @Qualifier("supabasePostgrestAnonApikeyOnly") RestClient postgrestAnonApikeyOnly) {
        this.supabaseRestClient = supabaseRestClient;
        this.dbEnumLabelsRu = dbEnumLabelsRu;
        this.supabaseServiceRestClient = supabaseServiceRestClient;
        this.postgrestAnonApikeyOnly = postgrestAnonApikeyOnly;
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
     * Заявки и справочники для панели: {@code service_role}, иначе anon+Bearer (RLS для staff), иначе anon.
     */
    private String staffReadGet(String accessToken, Function<UriBuilder, URI> uriSpec) {
        try {
            if (supabaseServiceRestClient != null) {
                return supabaseServiceRestClient.get()
                        .uri(uriSpec)
                        .retrieve()
                        .body(String.class);
            }
            if (accessToken != null && !accessToken.isBlank()) {
                return postgrestAnonApikeyOnly.get()
                        .uri(uriSpec)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                        .retrieve()
                        .body(String.class);
            }
            return supabaseRestClient.get()
                    .uri(uriSpec)
                    .retrieve()
                    .body(String.class);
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
                        ub.queryParam("moderation_status_id", "eq." + statusIdFilter);
                    }
                    if (assignedManagerIdFilter != null && !assignedManagerIdFilter.isBlank()) {
                        log.debug("Игнор assignedManagerIdFilter: в property_applications нет assigned_manager_id");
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
                    property_applications: пустой ответ. Проверьте: 1) sql/supabase_staff_select_property_applications.sql в Supabase; \
                    2) APP_SUPABASE_SERVICE_ROLE_KEY; 3) JWT в сессии (см. лог hasJwt) — политика «свой applicant» не даёт менеджеру чужие заявки без staff SELECT.""");
            return List.of();
        }
        log.info("Загружено строк из property_applications: {}", apps.size());

        Set<Integer> propertyIds = new HashSet<>();
        Set<String> userIds = new HashSet<>();
        Set<Integer> statusIds = new HashSet<>();

        for (JsonNode a : apps) {
            propertyIds.add(a.get("property_id").asInt());
            statusIds.add(moderationStatusIdFromApplication(a));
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
            if (a.hasNonNull("assigned_manager_id")) {
                String mid = a.get("assigned_manager_id").asText();
                if (mid != null && !mid.isBlank()) {
                    userIds.add(mid);
                }
            }
        }

        StatusLabelAndRaw statusMaps = fetchModerationStatusLabelAndRaw(statusIds, accessToken);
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
            int sid = moderationStatusIdFromApplication(a);
            String statusName = statusMaps.labelById().getOrDefault(sid, "");
            String rawName = statusMaps.rawById().getOrDefault(sid, "");
            String assignedId = a.hasNonNull("assigned_manager_id")
                    ? a.get("assigned_manager_id").asText()
                    : "";
            JsonNode managerNode = !assignedId.isEmpty() ? usersById.get(assignedId) : null;
            String assignedManagerEmail = textOrEmpty(managerNode != null ? managerNode.get("email") : null);
            boolean canTake = "На модерации".equals(rawName) && (assignedId == null || assignedId.isBlank());
            boolean canFinish = "В работе".equals(rawName)
                    && currentManagerUserId != null
                    && !assignedId.isEmpty()
                    && currentManagerUserId.equals(assignedId);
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
    public List<ApplicationStatusEntity> findAllApplicationStatuses() {
        // Таблица application_statuses снята; статус заявки на объект — тот же справочник, что и модерация (moderation_statuses).
        return findAllModerationStatuses();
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

        Set<String> ids = new HashSet<>();
        ids.add(ownerId);
        if (!applicantId.isEmpty()) {
            ids.add(applicantId);
        }
        if (a.hasNonNull("assigned_manager_id")) {
            String am = a.get("assigned_manager_id").asText();
            if (am != null && !am.isBlank()) {
                ids.add(am);
            }
        }
        Map<String, JsonNode> users = fetchUsersByIds(ids, accessToken);
        JsonNode buyer = users.get(applicantId);
        JsonNode seller = users.get(ownerId);

        int stId = moderationStatusIdFromApplication(a);
        StatusLabelAndRaw st = fetchModerationStatusLabelAndRaw(Set.of(stId), accessToken);
        String statusName = st.labelById().getOrDefault(stId, "");
        String rawModeration = st.rawById().getOrDefault(stId, "");
        String rawStatus = mapApplicationModerationToLegacyRaw(rawModeration);
        String assignedId = a.hasNonNull("assigned_manager_id")
                ? a.get("assigned_manager_id").asText()
                : "";
        JsonNode assignedNode = !assignedId.isEmpty() ? users.get(assignedId) : null;
        String assignedManagerEmail = textOrEmpty(assignedNode != null ? assignedNode.get("email") : null);
        boolean canTake = "На модерации".equals(rawModeration) && (assignedId == null || assignedId.isBlank());
        boolean canFinish = "В работе".equals(rawModeration)
                && viewerUserId != null
                && !assignedId.isEmpty()
                && viewerUserId.equals(assignedId);

        ApplicationMetaEntity meta = new ApplicationMetaEntity(
                a.get("id").asLong(),
                statusName,
                applicationTextField(a, "comment", "message"),
                applicationTextField(a, "manager_comment", "manager_note"),
                parseOffset(a.get("created_at")),
                parseOffset(a.get("updated_at")),
                canTake,
                assignedManagerEmail,
                canFinish,
                rawStatus
        );

        PartyInfoEntity buyerInfo = toParty(buyer);
        PartyInfoEntity sellerInfo = toParty(seller);

        PropertyFullSnapshotEntity snapshot = loadPropertySnapshotViaRpc(propertyId);
        if (snapshot == null) {
            return Optional.empty();
        }

        return Optional.of(new PropertyApplicationDetailEntity(meta, buyerInfo, sellerInfo, snapshot));
    }

    private PropertyFullSnapshotEntity loadPropertySnapshotViaRpc(int propertyId) {
        String body = """
                {"p_user_uuid":"%s"}
                """.formatted(FAVORITE_FN_USER);

        String rpcJson = supabaseRestClient.post()
                .uri("/rpc/get_properties_with_favorite")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);

        JsonNode arr = readArray(rpcJson, "rpc/get_properties_with_favorite");
        for (JsonNode row : arr) {
            if (row.path("id").asInt() == propertyId) {
                return RpcPropertySnapshotMapper.fromRpcRow(row);
            }
        }
        log.warn("RPC get_properties_with_favorite не вернул объект id={}", propertyId);
        return null;
    }

    private JsonNode fetchSingleProperty(int propertyId, String accessToken) {
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/properties")
                        .queryParam("id", "eq." + propertyId)
                        .queryParam("select", "id,title,owner_id")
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
                        .queryParam("select", "id,title,owner_id")
                        .build());
        Map<Integer, JsonNode> map = new HashMap<>();
        for (JsonNode p : readArray(json, "properties batch")) {
            map.put(p.get("id").asInt(), p);
        }
        return map;
    }

    private record StatusLabelAndRaw(Map<Integer, String> labelById, Map<Integer, String> rawById) {
    }

    /** Статусы заявок: {@code moderation_statuses} (На модерации / Одобрено / Отклонено). */
    private StatusLabelAndRaw fetchModerationStatusLabelAndRaw(Set<Integer> ids, String accessToken) {
        if (ids.isEmpty()) {
            return new StatusLabelAndRaw(Map.of(), Map.of());
        }
        String in = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        String json = staffReadGet(
                accessToken,
                uriBuilder -> uriBuilder
                        .path("/moderation_statuses")
                        .queryParam("id", "in.(" + in + ")")
                        .queryParam("select", "id,name")
                        .build());
        Map<Integer, String> labelById = new HashMap<>();
        Map<Integer, String> rawById = new HashMap<>();
        for (JsonNode s : readArray(json, "moderation_statuses batch (applications)")) {
            int id = s.get("id").asInt();
            String raw = s.get("name").asText();
            rawById.put(id, raw);
            labelById.put(id, dbEnumLabelsRu.label("moderation_statuses", raw));
        }
        return new StatusLabelAndRaw(labelById, rawById);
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
        int pendingId = findModerationStatusIdByName("На модерации")
                .orElseThrow(() -> new IllegalStateException("В БД нет статуса «На модерации»"));
        if (moderationStatusIdFromApplication(a) != pendingId) {
            throw new IllegalStateException("Взять в работу можно только заявку в статусе «На модерации».");
        }
        if (a.hasNonNull("assigned_manager_id") && !a.get("assigned_manager_id").asText().isBlank()) {
            throw new IllegalStateException("По заявке уже назначен менеджер.");
        }
        int inWork = findModerationStatusIdByName("В работе")
                .orElseThrow(() -> new IllegalStateException(
                        "Нет статуса «В работе». Выполните sql/add_moderation_statuses_workflow.sql в Supabase."));
        ObjectNode body = MAPPER.createObjectNode();
        body.put("assigned_manager_id", managerStaffId);
        body.put("moderation_status_id", inWork);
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
        int inWorkId = findModerationStatusIdByName("В работе")
                .orElseThrow(() -> new IllegalStateException(
                        "Нет статуса «В работе» (sql/add_moderation_statuses_workflow.sql)."));
        if (moderationStatusIdFromApplication(a) != inWorkId) {
            throw new IllegalStateException("Завершить или отменить можно только заявку в статусе «В работе».");
        }
        String assigned = a.hasNonNull("assigned_manager_id") ? a.get("assigned_manager_id").asText() : "";
        if (assigned.isEmpty() || !assigned.equals(managerUserId)) {
            throw new IllegalStateException("Действие доступно только назначенному менеджеру.");
        }
        int nextId = cancel
                ? findModerationStatusIdByName("Отклонено")
                        .orElseThrow(() -> new IllegalStateException("В БД нет статуса «Отклонено»."))
                : findModerationStatusIdByName("Выполнена")
                        .orElseThrow(() -> new IllegalStateException(
                                "Нет статуса «Выполнена». Выполните sql/add_moderation_statuses_workflow.sql в Supabase."));
        ObjectNode body = MAPPER.createObjectNode();
        body.put("moderation_status_id", nextId);
        if (managerNote != null && !managerNote.isBlank()) {
            body.put("manager_comment", managerNote.trim());
        }
        patchPropertyApplication(applicationId, body, accessToken);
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
        String apiMode;
        if (supabaseServiceRestClient != null) {
            apiMode = "service_role";
        } else if (jwt) {
            apiMode = "anon_apikey_plus_jwt";
        } else {
            apiMode = "anon_only";
        }
        log.info(
                "findPropertiesByModerationStatusId: mode={} filter moderation_status_id=eq.{} dateFrom={} dateTo={} titleFilter={} jwtPresent={}",
                apiMode,
                moderationStatusId,
                dateFrom,
                dateTo,
                titleContains,
                jwt);
        String json;
        // service_role обходит RLS; приоритет над JWT — иначе при логине в панель anon+Bearer мог не отдавать очередь.
        try {
            if (supabaseServiceRestClient != null) {
                json = supabaseServiceRestClient.get()
                        .uri(moderationPropertiesListUri)
                        .retrieve()
                        .body(String.class);
            } else if (jwt) {
                json = postgrestAnonApikeyOnly.get()
                        .uri(moderationPropertiesListUri)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                        .retrieve()
                        .body(String.class);
            } else {
                log.warn("""
                        Очередь модерации без JWT: для роли anon RLS обычно отдаёт только объявления «Одобрено». \
                        Войдите в панель (Supabase session) или задайте APP_SUPABASE_SERVICE_ROLE_KEY. \
                        Для чтения неутверждённых объектов с JWT выполните sql/supabase_staff_select_properties_moderation.sql в Supabase.""");
                json = supabaseRestClient.get()
                        .uri(moderationPropertiesListUri)
                        .retrieve()
                        .body(String.class);
            }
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
        String usersMode = supabaseServiceRestClient != null
                ? "service_role"
                : (accessToken != null && !accessToken.isBlank() ? "anon_apikey_plus_jwt" : "anon_only");
        String json;
        try {
            boolean jwt = accessToken != null && !accessToken.isBlank();
            if (supabaseServiceRestClient != null) {
                json = supabaseServiceRestClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/users")
                                .queryParam("id", "in.(" + inList + ")")
                                .queryParam("select", "id,email")
                                .build())
                        .retrieve()
                        .body(String.class);
            } else if (jwt) {
                json = postgrestAnonApikeyOnly.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/users")
                                .queryParam("id", "in.(" + inList + ")")
                                .queryParam("select", "id,email")
                                .build())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken.trim())
                        .retrieve()
                        .body(String.class);
            } else {
                json = supabaseRestClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/users")
                                .queryParam("id", "in.(" + inList + ")")
                                .queryParam("select", "id,email")
                                .build())
                        .retrieve()
                        .body(String.class);
            }
        } catch (Exception e) {
            log.warn("fetchUserEmailsByOwnerIds failed: mode={} count={} err={}", usersMode, ownerIds.size(), e.getMessage());
            return Map.of();
        }
        JsonNode arr = readArray(json, "users by owner ids");
        Map<String, String> map = new HashMap<>();
        for (JsonNode u : arr) {
            if (u.hasNonNull("id")) {
                map.put(u.get("id").asText(), textOrEmpty(u.get("email")));
            }
        }
        log.info("fetchUserEmailsByOwnerIds: mode={} requestedIds={} loadedEmails={}", usersMode, ownerIds.size(), map.size());
        return map;
    }

    @Override
    public Optional<PropertyFullSnapshotEntity> findPropertyFullSnapshotByPropertyId(int propertyId) {
        return Optional.ofNullable(loadPropertySnapshotViaRpc(propertyId));
    }

    @Override
    public Optional<Integer> findPropertyModerationStatusId(int propertyId) {
        RestClient client = supabaseServiceRestClient != null ? supabaseServiceRestClient : supabaseRestClient;
        String json = client.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/properties")
                        .queryParam("id", "eq." + propertyId)
                        .queryParam("select", "moderation_status_id")
                        .build())
                .retrieve()
                .body(String.class);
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

    private Map<String, JsonNode> fetchUsersByIds(Set<String> ids, String accessToken) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String in = ids.stream().collect(Collectors.joining(","));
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
        Map<Integer, String> sellerTypeNames = fetchSellerTypeNames(sellerTypeIds);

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

    private Map<Integer, String> fetchSellerTypeNames(Set<Integer> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String in = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        String json = supabaseRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/seller_types")
                        .queryParam("id", "in.(" + in + ")")
                        .queryParam("select", "id,name")
                        .build())
                .retrieve()
                .body(String.class);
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

    private static int moderationStatusIdFromApplication(JsonNode a) {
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

    /**
     * Для шаблонов, где ожидаются коды New / Completed / Cancelled ({@code applicationStatusRaw}).
     */
    private static String mapApplicationModerationToLegacyRaw(String moderationNameRu) {
        if (moderationNameRu == null || moderationNameRu.isEmpty()) {
            return "";
        }
        return switch (moderationNameRu) {
            case "На модерации" -> "New";
            case "В работе" -> "In progress";
            case "Выполнена" -> "Completed";
            case "Отклонено" -> "Cancelled";
            case "Одобрено" -> "Approved";
            default -> moderationNameRu;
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
