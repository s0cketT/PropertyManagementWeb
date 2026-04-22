package org.example.propertymanagement.entity;

/**
 * Статус заявки на объект: в БД это {@code moderation_statuses} (после снятия {@code application_statuses}).
 */
public record ApplicationStatusEntity(int id, String name) {
}
