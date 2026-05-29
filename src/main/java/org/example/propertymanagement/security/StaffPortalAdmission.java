package org.example.propertymanagement.security;

/**
 * Допуск в Spring-панель по {@code roles.name} («Администратор» / «Менеджер») или {@code role_id}.
 * «Пользователь» и гостевой режим — только мобильное приложение.
 */
public enum StaffPortalAdmission {
    ADMIN,
    MANAGER,
    /** Обычный пользователь и любые прочие {@code role_id}. */
    DENIED;

    public static StaffPortalAdmission fromRoleIds(int roleId, int panelAdminRoleId, int panelManagerRoleId) {
        if (roleId == panelAdminRoleId) {
            return ADMIN;
        }
        if (roleId == panelManagerRoleId) {
            return MANAGER;
        }
        return DENIED;
    }

    /** По каноническому {@code roles.name} из Supabase (устойчивее, чем только сверка id). */
    public static StaffPortalAdmission fromRoleName(String roleName) {
        if (roleName == null || roleName.isBlank()) {
            return DENIED;
        }
        return switch (roleName.trim()) {
            case "Администратор" -> ADMIN;
            case "Менеджер" -> MANAGER;
            default -> DENIED;
        };
    }

    public static StaffPortalAdmission resolve(
            int roleId, String roleName, int panelAdminRoleId, int panelManagerRoleId) {
        StaffPortalAdmission byName = fromRoleName(roleName);
        if (byName != DENIED) {
            return byName;
        }
        return fromRoleIds(roleId, panelAdminRoleId, panelManagerRoleId);
    }

    public boolean allowsPanel() {
        return this != DENIED;
    }
}
