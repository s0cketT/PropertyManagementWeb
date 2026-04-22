package org.example.propertymanagement.entity;

import java.time.OffsetDateTime;

/**
 * Строка списка заявок для менеджера (владелец и заявитель — из {@code users}).
 */
public record PropertyApplicationListEntity(
        long applicationId,
        String propertyTitle,
        String locationShort,
        String ownerName,
        String ownerEmail,
        String ownerPhone,
        /** Заявитель (покупатель). */
        String applicantName,
        String applicantEmail,
        String applicantPhone,
        /** Назначенный менеджер. */
        String assignedManagerEmail,
        String statusName,
        OffsetDateTime createdAt,
        boolean canTakeInWork,
        /** Завершить / отменить: только для текущего менеджера при «В работе». */
        boolean canCompleteOrCancel
) {
}
