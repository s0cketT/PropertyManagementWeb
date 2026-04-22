package org.example.propertymanagement.service;

import java.util.List;

import org.example.propertymanagement.entity.StaffUserRowEntity;
import org.example.propertymanagement.repository.StaffAdminRepository;
import org.springframework.stereotype.Service;

@Service
public class StaffAdminService {

    private static final String ROLE_ADMIN = "Администратор";
    private static final String ROLE_MANAGER = "Менеджер";
    private static final String ROLE_USER = "Пользователь";

    private final StaffAdminRepository staffAdminRepository;

    public StaffAdminService(StaffAdminRepository staffAdminRepository) {
        this.staffAdminRepository = staffAdminRepository;
    }

    public boolean staffManagementAvailable(String accessToken) {
        return staffAdminRepository.isAvailable(accessToken);
    }

    public List<StaffUserRowEntity> listStaff(String accessToken) {
        if (!staffAdminRepository.isAvailable(accessToken)) {
            return List.of();
        }
        return staffAdminRepository.findStaffUsers(accessToken);
    }

    /** Назначить роль по e-mail существующему пользователю в {@code public.users}. */
    public void assignStaffRole(String email, String roleChoice, String accessToken) {
        if (!staffAdminRepository.isAvailable(accessToken)) {
            throw new IllegalStateException(
                    "Нет доступа к Supabase: войдите снова или проверьте политики RLS (скрипт sql/supabase_admin_rls_staff.sql).");
        }
        String roleName = normalizeRoleChoice(roleChoice);
        if (roleName == null) {
            throw new IllegalArgumentException("Выберите роль: пользователь, менеджер или администратор.");
        }
        var targetId = staffAdminRepository.findUserIdByEmail(email, accessToken)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Пользователь с такой почтой не найден. Сначала регистрация в приложении."));
        int roleId = staffAdminRepository.findRoleIdByExactName(roleName, accessToken)
                .orElseThrow(() -> new IllegalStateException("В БД нет роли «" + roleName + "»."));
        staffAdminRepository.updateUserRoleId(targetId, roleId, accessToken);
    }

    /** Изменить роль пользователя (пользователь / менеджер / администратор). */
    public void updateStaffRole(String userId, String roleChoice, String actingAdminUserId, String accessToken) {
        if (!staffAdminRepository.isAvailable(accessToken)) {
            throw new IllegalStateException(
                    "Нет доступа к Supabase: войдите снова или проверьте политики RLS (скрипт sql/supabase_admin_rls_staff.sql).");
        }
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("Не указан пользователь.");
        }
        if (actingAdminUserId != null && actingAdminUserId.equals(userId.trim())) {
            throw new IllegalArgumentException("Нельзя менять роль собственной учётной записи.");
        }
        String roleName = normalizeRoleChoice(roleChoice);
        if (roleName == null) {
            throw new IllegalArgumentException("Выберите роль: пользователь, менеджер или администратор.");
        }
        int roleId = staffAdminRepository.findRoleIdByExactName(roleName, accessToken)
                .orElseThrow(() -> new IllegalStateException("В БД нет роли «" + roleName + "»."));
        staffAdminRepository.updateUserRoleId(userId.trim(), roleId, accessToken);
    }

    private static String normalizeRoleChoice(String roleChoice) {
        if (roleChoice == null || roleChoice.isBlank()) {
            return null;
        }
        String s = roleChoice.trim().toLowerCase();
        return switch (s) {
            case "user", "пользователь" -> ROLE_USER;
            case "manager", "менеджер" -> ROLE_MANAGER;
            case "admin", "администратор" -> ROLE_ADMIN;
            default -> null;
        };
    }
}
