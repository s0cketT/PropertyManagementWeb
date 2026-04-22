package org.example.propertymanagement.entity;

/**
 * Покупатель или продавец без идентификаторов.
 */
public record PartyInfoEntity(
        String name,
        String email,
        String sellerTypeName,
        /** Телефон из {@code public.users.phone}; пустая строка, если не задан. */
        String phone
) {
}
