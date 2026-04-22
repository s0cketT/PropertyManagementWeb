package org.example.propertymanagement.entity;

import java.time.OffsetDateTime;

public record ApplicationMetaEntity(
        long applicationId,
        String statusName,
        String message,
        String managerNote,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        boolean canTakeInWork,
        /** Email назначенного менеджера или null. */
        String assignedManagerEmail,
        /** Завершить / отменить: только у назначенного менеджера, пока заявка «В работе». */
        boolean canCompleteOrCancel,
        /**
         * Условные коды для UI: New, In progress, Completed, Cancelled, Approved
         * (см. {@code mapApplicationModerationToLegacyRaw}).
         */
        String applicationStatusRaw
) {
}
