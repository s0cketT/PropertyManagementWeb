package org.example.propertymanagement.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.example.propertymanagement.entity.ApplicationStatusEntity;
import org.example.propertymanagement.entity.PropertyApplicationDetailEntity;
import org.example.propertymanagement.entity.PropertyApplicationListEntity;
import org.example.propertymanagement.entity.PropertyFullSnapshotEntity;
import org.example.propertymanagement.entity.PropertyModerationRowEntity;

public interface PropertyApplicationRepository {

    List<PropertyApplicationListEntity> findAllForManagerList(
            Integer statusId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String emailContains,
            String currentManagerUserId,
            String accessToken);

    List<PropertyApplicationListEntity> findMineForManager(
            String managerStaffId,
            Integer statusId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String emailContains,
            String currentManagerUserId,
            String accessToken);

    Optional<PropertyApplicationDetailEntity> findDetailByApplicationId(long applicationId, String viewerUserId, String accessToken);

    /**
     * Перевод в Completed или Cancelled; только назначенный менеджер, статус In progress.
     * {@code managerNote} — опционально, сохраняется в {@code manager_note}.
     */
    void setApplicationFinalStatus(
            long applicationId, boolean cancel, String managerUserId, String managerNote, String accessToken);

    /**
     * Справочник статусов заявок; при наличии JWT или service_role совпадает с политиками staff как и остальные чтения панели.
     */
    List<ApplicationStatusEntity> findAllApplicationStatuses(String accessToken);

    /**
     * Назначение заявки менеджеру и перевод в In progress.
     * При непустом {@code accessToken} — PATCH с JWT (RLS); иначе — service_role, если задан.
     */
    void takeApplicationInProgress(long applicationId, String managerStaffId, String accessToken);

    List<PropertyModerationRowEntity> findPropertiesByModerationStatusId(
            int moderationStatusId,
            LocalDate dateFrom,
            LocalDate dateTo,
            String titleContains,
            String ownerEmailContains,
            String accessToken);

    Optional<PropertyFullSnapshotEntity> findPropertyFullSnapshotByPropertyId(
            int propertyId, String staffUserId, String accessToken);

    /** Текущий {@code moderation_status_id} объекта или пусто, если нет строки / нет доступа staff. */
    Optional<Integer> findPropertyModerationStatusId(int propertyId, String accessToken);

    /**
     * Обновляет {@code moderation_status_id}. Достаточно {@code accessToken} (JWT сессии) и политики RLS для staff;
     * иначе используется {@code service_role}, если задан.
     */
    void updatePropertyModerationStatus(int propertyId, int moderationStatusId, String accessToken);

    /**
     * Одобрение: {@code moderation_status_id} = «Одобрено», {@code admin_id}, {@code admin_comment} сбрасывается в {@code null}.
     */
    void updatePropertyApproveWithAdmin(int propertyId, int moderationStatusId, String adminUserId, String accessToken);

    /**
     * Отклонение: {@code moderation_status_id} = «Отклонено», плюс {@code admin_id} и {@code admin_comment} в {@code properties}.
     */
    void updatePropertyRejectWithAdmin(
            int propertyId, int moderationStatusId, String adminUserId, String adminComment, String accessToken);

    List<ApplicationStatusEntity> findAllModerationStatuses();

    Optional<Integer> findModerationStatusIdByName(String name);

    /** Справочник {@code application_statuses} (заявки на объявления). */
    Optional<Integer> findApplicationStatusIdByName(String name);
}
