package org.example.propertymanagement.entity;

import java.time.OffsetDateTime;

public record PropertyModerationRowEntity(
        int propertyId,
        String title,
        String moderationStatusLabel,
        int moderationStatusId,
        OffsetDateTime createdAt,
        String ownerEmail
) {
}
