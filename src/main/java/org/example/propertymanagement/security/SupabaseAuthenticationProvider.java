package org.example.propertymanagement.security;

import java.util.Optional;

import org.example.propertymanagement.entity.PublicUserRecord;
import org.example.propertymanagement.infrastructure.auth.AuthSignInResult;
import org.example.propertymanagement.infrastructure.auth.SupabaseAuthService;
import org.example.propertymanagement.infrastructure.config.SupabaseProperties;
import org.example.propertymanagement.repository.PublicUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;

/**
 * Пароль через Supabase Auth; в панель только {@code roles.name} «Администратор» или «Менеджер».
 * Роль «Пользователь» и гостевой режим — только мобильное приложение.
 */
@Component
public class SupabaseAuthenticationProvider implements AuthenticationProvider {

    private static final Logger log = LoggerFactory.getLogger(SupabaseAuthenticationProvider.class);

    private final SupabaseAuthService supabaseAuthService;
    private final PublicUserRepository publicUserRepository;
    private final SupabaseProperties supabaseProperties;

    public SupabaseAuthenticationProvider(
            SupabaseAuthService supabaseAuthService,
            PublicUserRepository publicUserRepository,
            SupabaseProperties supabaseProperties) {
        this.supabaseAuthService = supabaseAuthService;
        this.publicUserRepository = publicUserRepository;
        this.supabaseProperties = supabaseProperties;
    }

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String email = authentication.getName();
        String password = (String) authentication.getCredentials();
        Optional<AuthSignInResult> session = supabaseAuthService.signInWithPassword(email, password);
        if (session.isEmpty()) {
            throw new BadCredentialsException("Неверный email или пароль (детали в логах: SupabaseAuthService)");
        }
        AuthSignInResult s = session.get();
        int tokenLen = s.accessToken() == null ? 0 : s.accessToken().trim().length();
        log.info(
                "После успешного Supabase Auth: загрузка public.users профиля userId={} accessTokenChars={}",
                s.userId(),
                tokenLen);
        Optional<PublicUserRecord> profile = publicUserRepository.findProfile(s.userId(), s.accessToken());
        if (profile.isEmpty()) {
            log.warn(
                    "Вход без профиля: userId={}, accessTokenChars={}; см. журнал SupabasePublicUserRepository (JWT+RLS и при наличии — service_role)",
                    s.userId(),
                    tokenLen);
            throw new BadCredentialsException(
                    "Профиль не найден: нет строки public.users для id из Auth или RLS блокирует чтение. "
                            + "См. sql/supabase_users_select_authenticated_unified.sql и "
                            + "sql/supabase_rls_security_definer_helpers_row_security_off.sql; "
                            + "для обхода RLS при входе задайте APP_SUPABASE_SERVICE_ROLE_KEY.");
        }
        PublicUserRecord u = profile.get();
        StaffPortalAdmission admission = StaffPortalAdmission.resolve(
                u.roleId(),
                u.roleName(),
                supabaseProperties.panelAdminRoleId(),
                supabaseProperties.panelManagerRoleId());
        if (!admission.allowsPanel()) {
            log.info(
                    "Вход отклонён: role_id={} roleName={} — не staff для панели (ожид. admin={}, manager={})",
                    u.roleId(),
                    u.roleName(),
                    supabaseProperties.panelAdminRoleId(),
                    supabaseProperties.panelManagerRoleId());
            String message = "Пользователь".equals(u.roleName())
                    ? "Вход в веб-панель недоступен для роли «Пользователь». Используйте мобильное приложение."
                    : "Доступ в панель только для администратора или менеджера.";
            throw new BadCredentialsException(message);
        }
        log.info(
                "Вход в панель: userId={} role_id={} admission={} supabaseAccessTokenLength={}",
                u.id(),
                u.roleId(),
                admission,
                tokenLen);
        if (tokenLen == 0) {
            log.warn(
                    "Supabase access_token пустой — запросы панели к PostgREST требуют JWT staff или service_role "
                            + "(гостевой anon не используется в веб-проекте).");
        }
        AppUserPrincipal principal = new AppUserPrincipal(u, s.accessToken(), admission);
        return new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
