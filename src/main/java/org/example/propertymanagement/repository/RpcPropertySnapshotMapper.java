package org.example.propertymanagement.repository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.example.propertymanagement.entity.PropertyFullSnapshotEntity;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Маппинг строки JSON из RPC {@code get_properties_with_favorite} (staff JWT / service_role в веб-панели).
 */
public final class RpcPropertySnapshotMapper {

    private RpcPropertySnapshotMapper() {
    }

    public static PropertyFullSnapshotEntity fromRpcRow(JsonNode n) {
        var apartment = new PropertyFullSnapshotEntity.ApartmentDetails(
                intOrNull(n, "apartment_rooms"),
                boolOrNull(n, "is_walkthrough"),
                bdOrNull(n, "apartment_living_area"),
                bdOrNull(n, "apartment_kitchen_area"),
                intOrNull(n, "apartment_floor"),
                intOrNull(n, "apartment_total_floors"),
                bdOrNull(n, "apartment_ceiling_height"),
                intOrNull(n, "apartment_year_built"),
                text(n, "bathroom_type"),
                text(n, "balcony_type"),
                text(n, "apartment_repair_type"),
                text(n, "apartment_wall_material")
        );

        var room = new PropertyFullSnapshotEntity.RoomDetails(
                intOrNull(n, "room_total"),
                intOrNull(n, "room_for_sale"),
                bdOrNull(n, "sale_area"),
                bdOrNull(n, "room_kitchen_area"),
                intOrNull(n, "room_floor"),
                intOrNull(n, "room_total_floors"),
                bdOrNull(n, "room_ceiling_height"),
                text(n, "room_bathroom_type"),
                text(n, "room_repair_type"),
                text(n, "room_wall_material")
        );

        var houseDetails = new PropertyFullSnapshotEntity.HouseDetails(
                intOrNull(n, "house_rooms"),
                text(n, "house_type"),
                bdOrNull(n, "land_area"),
                bdOrNull(n, "house_living_area"),
                bdOrNull(n, "house_kitchen_area"),
                intOrNull(n, "house_floors"),
                bdOrNull(n, "house_ceiling_height"),
                intOrNull(n, "house_year_built"),
                text(n, "house_wall_material"),
                text(n, "roof_type"),
                text(n, "house_heating_type"),
                text(n, "water_type"),
                text(n, "gas_type")
        );

        var commercial = new PropertyFullSnapshotEntity.CommercialDetails(
                intOrNull(n, "commercial_rooms"),
                text(n, "commercial_type"),
                intOrNull(n, "commercial_floor"),
                intOrNull(n, "commercial_total_floors"),
                text(n, "commercial_repair_type")
        );

        var garage = new PropertyFullSnapshotEntity.GarageDetails(
                text(n, "garage_heating_type"),
                text(n, "parking_type")
        );

        return new PropertyFullSnapshotEntity(
                n.path("id").asInt(),
                text(n, "title"),
                bdOrNull(n, "price"),
                bdOrNull(n, "area"),
                text(n, "description"),
                text(n, "currency"),
                text(n, "type"),
                text(n, "deal_type"),
                text(n, "moderation_status"),
                text(n, "country"),
                text(n, "region"),
                text(n, "city"),
                text(n, "street"),
                text(n, "house"),
                bdOrNull(n, "latitude"),
                bdOrNull(n, "longitude"),
                textArray(n, "image_urls"),
                apartment,
                room,
                houseDetails,
                commercial,
                garage,
                textArray(n, "building_amenities"),
                textArray(n, "house_amenities"),
                textArray(n, "commercial_amenities")
        );
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        String s = v.asText();
        if (s.isBlank() || "null".equalsIgnoreCase(s.trim())) {
            return null;
        }
        return s;
    }

    private static Integer intOrNull(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        return v.asInt();
    }

    private static Boolean boolOrNull(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        return v.asBoolean();
    }

    private static BigDecimal bdOrNull(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        if (v.isNumber()) {
            return v.decimalValue();
        }
        String s = v.asText().trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
            return null;
        }
        return new BigDecimal(s);
    }

    private static String[] textArray(JsonNode n, String field) {
        JsonNode a = n.path(field);
        if (a.isMissingNode() || a.isNull() || !a.isArray()) {
            return null;
        }
        List<String> list = new ArrayList<>();
        for (int i = 0; i < a.size(); i++) {
            JsonNode el = a.get(i);
            if (el.isNull() || el.isMissingNode()) {
                continue;
            }
            String s = el.asText();
            if (!s.isBlank() && !"null".equalsIgnoreCase(s.trim())) {
                list.add(s);
            }
        }
        return list.isEmpty() ? null : list.toArray(new String[0]);
    }
}
