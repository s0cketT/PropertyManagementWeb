package org.example.propertymanagement.infrastructure.auth;

/**
 * Результат {@code grant_type=password}: id из Auth и JWT для PostgREST (RLS как у клиента).
 */
public record AuthSignInResult(String userId, String accessToken) {
}
