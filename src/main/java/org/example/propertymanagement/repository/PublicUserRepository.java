package org.example.propertymanagement.repository;

import java.util.Optional;

import org.example.propertymanagement.entity.PublicUserRecord;

public interface PublicUserRepository {

    /**
     * Профиль после входа: JWT пользователя (как в мобильном клиенте), RLS разрешает читать свою строку в {@code users}.
     */
    Optional<PublicUserRecord> findProfile(String userId, String accessToken);
}
