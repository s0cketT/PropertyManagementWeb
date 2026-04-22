package org.example.propertymanagement.entity;

/**
 * Деталь заявки: мета, стороны, полный снимок объекта.
 */
public record PropertyApplicationDetailEntity(
        ApplicationMetaEntity application,
        PartyInfoEntity buyer,
        PartyInfoEntity seller,
        PropertyFullSnapshotEntity property
) {
}
