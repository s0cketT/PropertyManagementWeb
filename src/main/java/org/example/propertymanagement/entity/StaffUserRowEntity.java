package org.example.propertymanagement.entity;

/** Пользователь с ролью менеджера или администратора (панель сотрудников). */
public record StaffUserRowEntity(String id, String email, String name, String roleName) {
}
