package org.example.propertymanagement.repository;

import java.util.List;
import java.util.Optional;

import org.example.propertymanagement.entity.StaffUserRowEntity;

/**
 * Управление ролями в {@code public.users}: JWT администратора (RLS) или {@code service_role}.
 */
public interface StaffAdminRepository {

    /** Доступно при непустом JWT Supabase или при настроенном service_role. */
    boolean isAvailable(String accessToken);

    List<StaffUserRowEntity> findStaffUsers(String accessToken);

    Optional<String> findUserIdByEmail(String email, String accessToken);

    void updateUserRoleId(String userId, int roleId, String accessToken);

    Optional<Integer> findRoleIdByExactName(String roleNameRussian, String accessToken);
}
