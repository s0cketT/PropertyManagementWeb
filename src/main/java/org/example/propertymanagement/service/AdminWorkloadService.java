package org.example.propertymanagement.service;

import java.util.Optional;

import org.example.propertymanagement.entity.AdminManagerPropertiesDetailEntity;
import org.example.propertymanagement.entity.AdminManagerWorkloadAggregateEntity;
import org.example.propertymanagement.repository.AdminWorkloadRepository;
import org.example.propertymanagement.repository.StaffAdminRepository;
import org.springframework.stereotype.Service;

@Service
public class AdminWorkloadService {

    private final AdminWorkloadRepository adminWorkloadRepository;
    private final StaffAdminRepository staffAdminRepository;

    public AdminWorkloadService(
            AdminWorkloadRepository adminWorkloadRepository, StaffAdminRepository staffAdminRepository) {
        this.adminWorkloadRepository = adminWorkloadRepository;
        this.staffAdminRepository = staffAdminRepository;
    }

    /** Сводка недоступна без JWT пользователя или service_role (те же условия, что admin staff). */
    public Optional<AdminManagerWorkloadAggregateEntity> loadWorkload(
            String accessToken, String managerEmailContains) {
        if (!staffAdminRepository.isAvailable(accessToken)) {
            return Optional.empty();
        }
        return adminWorkloadRepository.fetchManagerWorkloadSummary(accessToken, managerEmailContains);
    }

    /** Объявления, где указан указанный ответственный менеджер (по полю {@code manager_id}). */
    public Optional<AdminManagerPropertiesDetailEntity> loadManagerPropertiesDetail(
            String accessToken, String managerUserId) {
        if (!staffAdminRepository.isAvailable(accessToken)) {
            return Optional.empty();
        }
        return adminWorkloadRepository.fetchManagerPropertiesDetail(accessToken, managerUserId);
    }
}
