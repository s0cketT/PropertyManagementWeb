package org.example.propertymanagement.repository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Логирует сырые ответы PostgREST для отладки (RLS, пустые массивы, тело ошибки).
 */
final class SupabaseRestResponseLogger {

    private static final Logger log = LoggerFactory.getLogger(SupabaseRestResponseLogger.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int PREVIEW_MAX = 4000;

    private SupabaseRestResponseLogger() {
    }

    static void log(String operation, String jsonBody) {
        if (jsonBody == null) {
            log.warn("[Supabase REST] {} -> тело ответа null", operation);
            return;
        }
        int len = jsonBody.length();
        String preview = len <= PREVIEW_MAX ? jsonBody : jsonBody.substring(0, PREVIEW_MAX) + "… [обрезано, всего символов: " + len + "]";
        String trimmed = jsonBody.trim();
        if (trimmed.startsWith("[")) {
            log.info("[Supabase REST] {} -> JSON-массив, длина={}, превью: {}", operation, len, preview);
            return;
        }
        if (trimmed.startsWith("{")) {
            log.warn("[Supabase REST] {} -> JSON-объект (ожидался массив для списка). длина={}, тело: {}", operation, len, preview);
            try {
                JsonNode n = MAPPER.readTree(jsonBody);
                if (n.has("message")) {
                    log.error("[Supabase REST] {} -> message={}", operation, n.get("message").asText());
                }
                if (n.has("hint")) {
                    log.error("[Supabase REST] {} -> hint={}", operation, n.get("hint").asText());
                }
                if (n.has("code")) {
                    log.error("[Supabase REST] {} -> code={}", operation, n.get("code").asText());
                }
            } catch (Exception e) {
                log.debug("parse error body", e);
            }
            return;
        }
        log.info("[Supabase REST] {} -> не JSON-массив/объект, длина={}, превью: {}", operation, len, preview);
    }
}
