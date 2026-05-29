package org.example.propertymanagement.entity;

/**
 * Статус заявки на объявление: {@code application_statuses}. Для очереди модерации объявлений — {@code moderation_statuses}.
 */
public record ApplicationStatusEntity(int id, String name) {
}
