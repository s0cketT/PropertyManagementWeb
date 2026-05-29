package org.example.propertymanagement.entity;

/**
 * Одна строка сводки нагрузки менеджера (RPC {@code admin_manager_workload_stats}).
 */
public record AdminManagerWorkloadRowEntity(
        String managerUserId,
        String managerName,
        String managerEmail,
        int propertiesManaged,
        /** Заявки со статусом «В работе» по объектам этого менеджера. */
        int applicationsInProgress,
        /** Заявки «В обработке» по объектам, где уже назначен этот менеджер. */
        int applicationsPendingOnAssignedObjects,
        /** Заявки «Выполнена» по объектам этого менеджера. */
        int applicationsCompleted,
        /** Заявки «Отклонена» по объектам этого менеджера. */
        int applicationsRejected
) {
}
