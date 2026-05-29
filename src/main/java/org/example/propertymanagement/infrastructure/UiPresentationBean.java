package org.example.propertymanagement.infrastructure;

import java.util.ArrayList;
import java.util.List;

import org.example.propertymanagement.entity.PropertyFullSnapshotEntity;
import org.springframework.stereotype.Component;

/**
 * Доступ из Thymeleaf: {@code ${@ui.propertyType(...)}}, {@code ${@ui.refLabel('bathroom_types', ...)}}.
 */
@Component("ui")
public class UiPresentationBean {

    private final DbEnumLabelsRu labels;

    public UiPresentationBean(DbEnumLabelsRu labels) {
        this.labels = labels;
    }

    /** Русская подпись по ключу таблицы из {@code reference/db-enum-labels-ru.json} и коду из БД. */
    public String refLabel(String tableKey, String raw) {
        return labels.label(tableKey, raw);
    }

    public boolean hasHouseSection(PropertyFullSnapshotEntity.HouseDetails h) {
        if (h == null) {
            return false;
        }
        return h.rooms() != null
                || h.houseType() != null
                || h.landArea() != null
                || h.livingArea() != null
                || h.kitchenArea() != null
                || h.floors() != null
                || h.ceilingHeight() != null
                || h.yearBuilt() != null
                || h.wallMaterial() != null
                || h.roofType() != null
                || h.heatingType() != null
                || h.waterType() != null
                || h.gasType() != null;
    }

    /**
     * Статус заявки пользователя ({@link org.example.propertymanagement.entity.ApplicationStatusEntity} /
     * {@code application_statuses} в БД): «В обработке», «В работе», и т.д.
     * Поддерживаются устаревшие коды шаблонов: New, In progress, Completed, Cancelled (см. {@code applicationStatusRaw}).
     */
    public String applicationStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return "—";
        }
        String key = raw.trim();
        String mapped = switch (key) {
            case "New" -> "В обработке";
            case "In progress" -> "В работе";
            case "Completed" -> "Выполнена";
            case "Cancelled" -> "Отклонена";
            default -> key;
        };
        return labels.label("application_statuses", mapped);
    }

    public String propertyType(String raw) {
        return labels.label("property_types", raw);
    }

    public String dealType(String raw) {
        return labels.label("deal_types", raw);
    }

    public String moderationStatus(String raw) {
        return labels.label("moderation_statuses", raw);
    }

    public String formatHouseType(String raw) {
        return labels.label("house_types", raw);
    }

    public String lineOrDash(String raw) {
        return UiTexts.lineOrDash(raw);
    }

    public String sellerType(String raw) {
        return labels.label("seller_types", raw);
    }

    /**
     * Два числа/значения через « / ». Если одно из полей null — показывается только второе или только первое, без «null» в тексте.
     */
    public String formatSlashPair(Object first, Object second) {
        if (first == null && second == null) {
            return "—";
        }
        if (first != null && second != null) {
            return first + " / " + second;
        }
        if (first != null) {
            return String.valueOf(first);
        }
        return String.valueOf(second);
    }

    /** Одна строка адреса для подсказки и балуна на карте. */
    public String formatPropertyMapLabel(PropertyFullSnapshotEntity p) {
        if (p == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        if (p.country() != null && !p.country().isBlank()) {
            parts.add(p.country().trim());
        }
        if (p.region() != null && !p.region().isBlank()) {
            parts.add(p.region().trim());
        }
        if (p.city() != null && !p.city().isBlank()) {
            parts.add(p.city().trim());
        }
        if (p.street() != null && !p.street().isBlank()) {
            parts.add(p.street().trim());
        }
        if (p.addressHouse() != null && !p.addressHouse().isBlank()) {
            parts.add(p.addressHouse().trim());
        }
        return String.join(", ", parts);
    }

    /** Цена и валюта (подпись из {@code currencies} в JSON). */
    public String formatPriceAndCurrency(Object price, String currencyCode) {
        boolean noCurrency = currencyCode == null || currencyCode.isBlank();
        if (price == null) {
            return noCurrency ? "—" : labels.label("currencies", currencyCode.trim());
        }
        if (noCurrency) {
            return String.valueOf(price);
        }
        return price + " " + labels.label("currencies", currencyCode.trim());
    }
}
