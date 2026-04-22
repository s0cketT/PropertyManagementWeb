package org.example.propertymanagement.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Загружает {@code reference/db-enum-labels-ru.json} и отдаёт русские подписи по ключу таблицы и коду из БД.
 */
@Component
public class DbEnumLabelsRu {

    private final Map<String, Map<String, String>> tables;

    public DbEnumLabelsRu(ObjectMapper objectMapper) {
        this.tables = loadTables(objectMapper);
    }

    private static Map<String, Map<String, String>> loadTables(ObjectMapper mapper) {
        try (InputStream in = DbEnumLabelsRu.class.getResourceAsStream("/reference/db-enum-labels-ru.json")) {
            if (in == null) {
                throw new IllegalStateException("Classpath resource reference/db-enum-labels-ru.json not found");
            }
            JsonNode root = mapper.readTree(in);
            JsonNode tablesNode = root.path("tables");
            if (!tablesNode.isObject()) {
                throw new IllegalStateException("db-enum-labels-ru.json: missing object \"tables\"");
            }
            Map<String, Map<String, String>> out = new HashMap<>();
            Iterator<Map.Entry<String, JsonNode>> it = tablesNode.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                Map<String, String> inner = new HashMap<>();
                e.getValue().fields().forEachRemaining(en -> inner.put(en.getKey(), en.getValue().asText()));
                out.put(e.getKey(), Map.copyOf(inner));
            }
            return Map.copyOf(out);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read db-enum-labels-ru.json", e);
        }
    }

    /**
     * @param tableKey ключ секции в JSON, напр. {@code bathroom_types}
     * @param code      значение из БД / RPC (напр. {@code SEPARATE})
     * @return русская подпись или исходная строка, если сопоставления нет; пусто/null → «—»
     */
    public String label(String tableKey, String code) {
        if (code == null) {
            return "—";
        }
        String c = code.trim();
        if (c.isEmpty() || "null".equalsIgnoreCase(c)) {
            return "—";
        }
        Map<String, String> map = tables.get(tableKey);
        if (map == null) {
            return c;
        }
        if (map.containsKey(c)) {
            return map.get(c);
        }
        String upperUnderscore = c.toUpperCase(Locale.ROOT).replace(' ', '_');
        if (map.containsKey(upperUnderscore)) {
            return map.get(upperUnderscore);
        }
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getKey().equalsIgnoreCase(c)) {
                return e.getValue();
            }
        }
        String cNorm = c.replace('_', ' ').trim();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getKey().replace('_', ' ').trim().equalsIgnoreCase(cNorm)) {
                return e.getValue();
            }
        }
        return c;
    }
}
