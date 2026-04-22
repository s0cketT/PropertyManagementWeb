package org.example.propertymanagement.infrastructure.config;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Создаём RestClient с service_role, если в окружении задан непустой {@code app.supabase.service-role-key}.
 */
public class StaffServiceRoleKeyPresentCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        String key = context.getEnvironment().getProperty("app.supabase.service-role-key");
        return key != null && !key.isBlank();
    }
}
