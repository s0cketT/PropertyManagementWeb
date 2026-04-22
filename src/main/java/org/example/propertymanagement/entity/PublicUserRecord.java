package org.example.propertymanagement.entity;

/**
 * Строка из {@code public.users} с названием роли из {@code roles}.
 */
public record PublicUserRecord(
        String id,
        String email,
        int roleId,
        String roleName
) {
}
