package org.example.propertymanagement.repository;

import java.util.Optional;

import org.example.propertymanagement.entity.AdminManagerPropertiesDetailEntity;
import org.example.propertymanagement.entity.AdminManagerWorkloadAggregateEntity;

public interface AdminWorkloadRepository {

    Optional<AdminManagerWorkloadAggregateEntity> fetchManagerWorkloadSummary(
            String accessToken, String managerEmailContains);

    Optional<AdminManagerPropertiesDetailEntity> fetchManagerPropertiesDetail(
            String accessToken, String managerUserId);
}
