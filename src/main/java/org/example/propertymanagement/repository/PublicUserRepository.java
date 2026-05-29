package org.example.propertymanagement.repository;

import java.util.Optional;

import org.example.propertymanagement.entity.PublicUserRecord;

public interface PublicUserRepository {

    /**
     * Профиль после входа через PostgREST: сначала с JWT, при отказе RLS — с service_role, если настроен ключ.
     */
    Optional<PublicUserRecord> findProfile(String userId, String accessToken);
}
