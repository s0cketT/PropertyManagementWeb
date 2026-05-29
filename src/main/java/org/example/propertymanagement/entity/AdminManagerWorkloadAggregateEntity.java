package org.example.propertymanagement.entity;

import java.util.List;

/**
 * Ответ функции PostgREST {@code admin_manager_workload_stats}.
 */
public record AdminManagerWorkloadAggregateEntity(List<AdminManagerWorkloadRowEntity> managers) {
}
