package org.example.propertymanagement.entity;

import java.util.List;

/**
 * Ответ RPC {@code admin_manager_properties}: профиль менеджера, его объекты и заявители по ним.
 */
public record AdminManagerPropertiesDetailEntity(
        String managerUserId,
        String managerEmail,
        String managerName,
        List<PropertyRow> properties,
        List<ApplicantRow> applicants
) {

    /**
     * Одно объявление в карточке менеджера (краткое описание — до ~280 символов поля описания объявления).
     */
    public record PropertyRow(
            int propertyId,
            String title,
            String briefDescription,
            String moderationStatus,
            String dealType,
            String price,
            String currencyCode,
            int applicationsTotal,
            int applicationsProcessing,
            int applicationsInWork,
            int applicationsCompleted,
            int applicationsRejected
    ) {
        public int applicationsOpen() {
            return applicationsProcessing + applicationsInWork;
        }
    }

    /**
     * Пользователь, подавший заявку хотя бы на один объект, закреплённый за этим менеджером.
     */
    public record ApplicantRow(
            String applicantUserId,
            String applicantEmail,
            String applicantName,
            int applicationsTotal,
            int applicationsOpen,
            int propertiesTouched
    ) {
    }

    public int totalApplicationsOnProperties() {
        int s = 0;
        for (PropertyRow p : properties) {
            s += p.applicationsTotal();
        }
        return s;
    }

    public int openApplicationsOnProperties() {
        int s = 0;
        for (PropertyRow p : properties) {
            s += p.applicationsOpen();
        }
        return s;
    }

    public int applicantsWithOpenApplications() {
        int c = 0;
        for (ApplicantRow a : applicants) {
            if (a.applicationsOpen() > 0) {
                c++;
            }
        }
        return c;
    }
}
