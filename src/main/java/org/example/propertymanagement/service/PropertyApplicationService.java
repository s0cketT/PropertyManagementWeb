package org.example.propertymanagement.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.example.propertymanagement.entity.ApplicationStatusEntity;
import org.example.propertymanagement.entity.PropertyApplicationDetailEntity;
import org.example.propertymanagement.entity.PropertyApplicationListEntity;
import org.example.propertymanagement.entity.PropertyFullSnapshotEntity;
import org.example.propertymanagement.entity.PropertyModerationRowEntity;
import org.example.propertymanagement.repository.PropertyApplicationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PropertyApplicationService {

    private static final Logger log = LoggerFactory.getLogger(PropertyApplicationService.class);

    private final PropertyApplicationRepository propertyApplicationRepository;

    public PropertyApplicationService(PropertyApplicationRepository propertyApplicationRepository) {
        this.propertyApplicationRepository = propertyApplicationRepository;
    }

    public List<PropertyApplicationListEntity> listApplications(
            Integer statusId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String emailContains,
            String currentManagerUserId,
            String supabaseAccessToken) {
        LocalDate from = dateFrom;
        LocalDate to = dateTo;
        if (from != null && to != null && from.isAfter(to)) {
            from = dateTo;
            to = dateFrom;
        }
        log.info("listApplications: statusId={}, dateFrom={}, dateTo={}, email={}", statusId, from, to, emailContains);
        return propertyApplicationRepository.findAllForManagerList(
                statusId, from, to, emailContains, currentManagerUserId, supabaseAccessToken);
    }

    public List<PropertyApplicationListEntity> listMyApplications(
            String managerStaffId,
            Integer statusId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String emailContains,
            String currentManagerUserId,
            String supabaseAccessToken) {
        LocalDate from = dateFrom;
        LocalDate to = dateTo;
        if (from != null && to != null && from.isAfter(to)) {
            from = dateTo;
            to = dateFrom;
        }
        log.info("listMyApplications: managerStaffId={}, statusId={}", managerStaffId, statusId);
        return propertyApplicationRepository.findMineForManager(
                managerStaffId, statusId, from, to, emailContains, currentManagerUserId, supabaseAccessToken);
    }

    public List<ApplicationStatusEntity> listApplicationStatuses(String supabaseAccessToken) {
        return propertyApplicationRepository.findAllApplicationStatuses(supabaseAccessToken);
    }

    public Optional<PropertyApplicationDetailEntity> getApplicationDetail(
            long applicationId, String viewerUserId, String supabaseAccessToken) {
        return propertyApplicationRepository.findDetailByApplicationId(applicationId, viewerUserId, supabaseAccessToken);
    }

    public void takeApplicationInProgress(long applicationId, String managerStaffId, String accessToken) {
        propertyApplicationRepository.takeApplicationInProgress(applicationId, managerStaffId, accessToken);
    }

    public void completeApplication(long applicationId, String managerUserId, String managerNote, String accessToken) {
        propertyApplicationRepository.setApplicationFinalStatus(applicationId, false, managerUserId, managerNote, accessToken);
    }

    public void cancelApplication(long applicationId, String managerUserId, String managerNote, String accessToken) {
        propertyApplicationRepository.setApplicationFinalStatus(applicationId, true, managerUserId, managerNote, accessToken);
    }

    public List<PropertyModerationRowEntity> listPropertiesPendingModeration(
            LocalDate dateFrom,
            LocalDate dateTo,
            String titleContains,
            String ownerEmailContains,
            String supabaseAccessToken) {
        Integer pendingId = propertyApplicationRepository.findModerationStatusIdByName("На модерации")
                .orElseThrow(() -> new IllegalStateException("В БД нет статуса модерации «На модерации»"));
        LocalDate from = dateFrom;
        LocalDate to = dateTo;
        if (from != null && to != null && from.isAfter(to)) {
            from = dateTo;
            to = dateFrom;
        }
        log.info(
                "listPropertiesPendingModeration: pendingStatusId(«На модерации»)={} supabaseJwtPresent={} dateFrom={} dateTo={} titleContains={} ownerEmailFilter={}",
                pendingId,
                supabaseAccessToken != null && !supabaseAccessToken.isBlank(),
                from,
                to,
                titleContains,
                ownerEmailContains);
        List<PropertyModerationRowEntity> rows = propertyApplicationRepository.findPropertiesByModerationStatusId(
                pendingId, from, to, titleContains, ownerEmailContains, supabaseAccessToken);
        log.info("listPropertiesPendingModeration: returned {} row(s) for UI", rows.size());
        if (rows.isEmpty()) {
            log.warn(
                    "listPropertiesPendingModeration: пустой список. Частые причины: нет JWT сессии staff или "
                            + "APP_SUPABASE_SERVICE_ROLE_KEY; RLS staff (sql/supabase_staff_select_properties_moderation.sql); "
                            + "гостевой anon видит только «Одобрено» — в веб-панели не используется; "
                            + "сужающие фильтры (даты/заголовок/почта).");
        }
        return rows;
    }

    public Optional<PropertyFullSnapshotEntity> getPropertyFullSnapshot(
            int propertyId, String staffUserId, String supabaseAccessToken) {
        return propertyApplicationRepository.findPropertyFullSnapshotByPropertyId(
                propertyId, staffUserId, supabaseAccessToken);
    }

    public boolean canModerateProperty(int propertyId, String supabaseAccessToken) {
        Optional<Integer> pending = propertyApplicationRepository.findModerationStatusIdByName("На модерации");
        Optional<Integer> current =
                propertyApplicationRepository.findPropertyModerationStatusId(propertyId, supabaseAccessToken);
        return pending.isPresent() && current.isPresent() && pending.get().equals(current.get());
    }

    public void approveProperty(int propertyId, String adminUserId, String supabaseAccessToken) {
        if (adminUserId == null || adminUserId.isBlank()) {
            throw new IllegalArgumentException("Нет id администратора/менеджера (сессия).");
        }
        int statusId = propertyApplicationRepository.findModerationStatusIdByName("Одобрено")
                .orElseThrow(() -> new IllegalStateException("В БД нет статуса «Одобрено»"));
        propertyApplicationRepository.updatePropertyApproveWithAdmin(propertyId, statusId, adminUserId, supabaseAccessToken);
    }

    public void rejectProperty(int propertyId, String adminUserId, String adminComment, String supabaseAccessToken) {
        if (adminUserId == null || adminUserId.isBlank()) {
            throw new IllegalArgumentException("Нет id администратора/менеджера (сессия).");
        }
        int statusId = propertyApplicationRepository.findModerationStatusIdByName("Отклонено")
                .orElseThrow(() -> new IllegalStateException("В БД нет статуса «Отклонено»"));
        propertyApplicationRepository.updatePropertyRejectWithAdmin(
                propertyId, statusId, adminUserId, adminComment, supabaseAccessToken);
    }

    public List<ApplicationStatusEntity> listModerationStatuses() {
        return propertyApplicationRepository.findAllModerationStatuses();
    }

    public void updatePropertyModeration(int propertyId, int moderationStatusId, String supabaseAccessToken) {
        propertyApplicationRepository.updatePropertyModerationStatus(propertyId, moderationStatusId, supabaseAccessToken);
    }
}
