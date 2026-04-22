package org.example.propertymanagement.infrastructure;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.example.propertymanagement.entity.PropertyFullSnapshotEntity;

/**
 * Поля «не заполнено» для модерации: учитывается {@code propertyTypeName} (как в {@code property_types.name}),
 * см. {@code supabase-1.txt} — у каждого типа свой набор таблиц (квартира, дом, комната, …).
 */
public final class PropertySnapshotMissingFields {

    private PropertySnapshotMissingFields() {
    }

    public static List<String> collect(PropertyFullSnapshotEntity p) {
        List<String> out = new ArrayList<>();
        if (p == null) {
            out.add("Объект не загружен");
            return out;
        }
        addCommon(out, p);
        String type = normalizeType(p.propertyTypeName());
        switch (type) {
            case "APARTMENT" -> addApartmentType(out, p);
            case "ROOM" -> addRoomType(out, p);
            case "HOUSE" -> addHouseType(out, p);
            case "COMMERCIAL" -> addCommercialType(out, p);
            case "GARAGE" -> addGarageType(out, p);
            default -> {
                /* тип не распознан — только общие поля выше */
            }
        }
        return out;
    }

    private static String normalizeType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private static void addCommon(List<String> out, PropertyFullSnapshotEntity p) {
        if (isBlank(p.title())) {
            out.add("Заголовок");
        }
        if (p.price() == null) {
            out.add("Цена");
        }
        if (p.area() == null) {
            out.add("Площадь");
        }
        if (isBlank(p.description())) {
            out.add("Описание");
        }
        if (p.imageUrls() == null || p.imageUrls().length == 0) {
            out.add("Фотографии");
        }
        boolean anyAddr = notBlank(p.country()) || notBlank(p.region()) || notBlank(p.city())
                || notBlank(p.street()) || notBlank(p.addressHouse());
        if (!anyAddr) {
            out.add("Адрес (страна, регион, город, улица, дом)");
        }
        if (p.latitude() == null || p.longitude() == null) {
            out.add("Координаты на карте");
        }
    }

    private static void addApartmentType(List<String> out, PropertyFullSnapshotEntity p) {
        var a = p.apartment();
        if (a == null) {
            return;
        }
        addIfNull(out, a.rooms(), "Количество комнат");
        addIfNull(out, a.walkthrough(), "Смежные комнаты (да/нет)");
        addIfNull(out, a.livingArea(), "Жилая площадь");
        addIfNull(out, a.kitchenArea(), "Площадь кухни");
        addIfNull(out, a.floor(), "Этаж");
        addIfNull(out, a.totalFloors(), "Этажность дома");
        addIfNull(out, a.ceilingHeight(), "Высота потолков");
        addIfNull(out, a.yearBuilt(), "Год постройки");
        if (isBlank(a.bathroomType())) {
            out.add("Тип санузла");
        }
        if (isBlank(a.balconyType())) {
            out.add("Балкон / лоджия");
        }
        if (isBlank(a.repairType())) {
            out.add("Ремонт");
        }
        if (isBlank(a.wallMaterial())) {
            out.add("Материал стен");
        }
        if (p.buildingAmenities() == null || p.buildingAmenities().length == 0) {
            out.add("Удобства здания");
        }
    }

    private static void addRoomType(List<String> out, PropertyFullSnapshotEntity p) {
        var r = p.room();
        if (r == null) {
            return;
        }
        addIfNull(out, r.roomsTotal(), "Комнат в квартире");
        addIfNull(out, r.roomsForSale(), "Комнат в продаже");
        addIfNull(out, r.saleArea(), "Площадь продажи");
        addIfNull(out, r.kitchenArea(), "Площадь кухни");
        addIfNull(out, r.floor(), "Этаж");
        addIfNull(out, r.totalFloors(), "Этажность");
        addIfNull(out, r.ceilingHeight(), "Высота потолков");
        if (isBlank(r.bathroomType())) {
            out.add("Тип санузла");
        }
        if (isBlank(r.repairType())) {
            out.add("Ремонт");
        }
        if (isBlank(r.wallMaterial())) {
            out.add("Материал стен");
        }
        if (p.buildingAmenities() == null || p.buildingAmenities().length == 0) {
            out.add("Удобства здания");
        }
    }

    private static void addHouseType(List<String> out, PropertyFullSnapshotEntity p) {
        var h = p.houseDetails();
        if (h == null) {
            return;
        }
        addIfNull(out, h.rooms(), "Количество комнат");
        if (isBlank(h.houseType())) {
            out.add("Тип дома");
        }
        addIfNull(out, h.landArea(), "Площадь участка");
        addIfNull(out, h.livingArea(), "Жилая площадь");
        addIfNull(out, h.kitchenArea(), "Площадь кухни");
        addIfNull(out, h.floors(), "Этажей в доме");
        addIfNull(out, h.ceilingHeight(), "Высота потолков");
        addIfNull(out, h.yearBuilt(), "Год постройки");
        if (isBlank(h.wallMaterial())) {
            out.add("Материал стен");
        }
        if (isBlank(h.roofType())) {
            out.add("Тип кровли");
        }
        if (isBlank(h.heatingType())) {
            out.add("Отопление");
        }
        if (isBlank(h.waterType())) {
            out.add("Водоснабжение");
        }
        if (isBlank(h.gasType())) {
            out.add("Газоснабжение");
        }
        if (p.houseAmenities() == null || p.houseAmenities().length == 0) {
            out.add("Удобства дома и участка");
        }
    }

    private static void addCommercialType(List<String> out, PropertyFullSnapshotEntity p) {
        var c = p.commercial();
        if (c == null) {
            return;
        }
        if (isBlank(c.commercialType())) {
            out.add("Тип коммерческого помещения");
        }
        addIfNull(out, c.rooms(), "Комнат");
        addIfNull(out, c.floor(), "Этаж");
        addIfNull(out, c.totalFloors(), "Этажность здания");
        if (isBlank(c.repairType())) {
            out.add("Ремонт");
        }
        if (p.commercialAmenities() == null || p.commercialAmenities().length == 0) {
            out.add("Удобства коммерческого помещения");
        }
    }

    private static void addGarageType(List<String> out, PropertyFullSnapshotEntity p) {
        var g = p.garage();
        if (g == null) {
            return;
        }
        if (isBlank(g.heatingType())) {
            out.add("Отопление");
        }
        if (isBlank(g.parkingType())) {
            out.add("Тип парковки");
        }
    }

    private static void addIfNull(List<String> out, Object value, String label) {
        if (value == null) {
            out.add(label);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
