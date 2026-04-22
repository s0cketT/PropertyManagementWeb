package org.example.propertymanagement.infrastructure;

/**
 * Утилиты для отображения «сырых» строк из RPC без справочника.
 */
public final class UiTexts {

    private UiTexts() {
    }

    /**
     * Пусто или «null» → прочерк; иначе исходная строка (без перевода).
     */
    public static String lineOrDash(String raw) {
        if (raw == null) {
            return "—";
        }
        String t = raw.trim();
        if (t.isEmpty() || "null".equalsIgnoreCase(t)) {
            return "—";
        }
        return raw;
    }
}
