package org.example.propertymanagement.security;

import java.util.Optional;

import org.example.propertymanagement.entity.PublicUserRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.example.propertymanagement.infrastructure.auth.AuthSignInResult;
import org.example.propertymanagement.infrastructure.auth.SupabaseAuthService;
import org.example.propertymanagement.repository.PublicUserRepository;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;

/**
 * Пароль через Supabase Auth; в панель допускаются только роли «Администратор» и «Менеджер» в {@code public.users}.
 */
@Component
public class SupabaseAuthenticationProvider implements AuthenticationProvider {

    private static final Logger log = LoggerFactory.getLogger(SupabaseAuthenticationProvider.class);

    private final SupabaseAuthService supabaseAuthService;
    private final PublicUserRepository publicUserRepository;

    public SupabaseAuthenticationProvider(
            SupabaseAuthService supabaseAuthService,
            PublicUserRepository publicUserRepository) {
        this.supabaseAuthService = supabaseAuthService;
        this.publicUserRepository = publicUserRepository;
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
        Optional<PublicUserRecord> profile = publicUserRepository.findProfile(s.userId(), s.accessToken());
        if (profile.isEmpty()) {
            throw new BadCredentialsException(
                    "Профиль не найден: в public.users нет строки с id из Auth или RLS запретила чтение (см. логи: SupabasePublicUserRepository)");
        }
        PublicUserRecord u = profile.get();
        if (!"Администратор".equals(u.roleName()) && !"Менеджер".equals(u.roleName())) {
            log.info("Вход отклонён: роль «{}» не допускается в панель", u.roleName());
            throw new BadCredentialsException("Вход только для администраторов и менеджеров.");
        }
        int tokenLen = s.accessToken() == null ? 0 : s.accessToken().length();
        log.info("Вход в панель: userId={} role={} supabaseAccessTokenLength={}", u.id(), u.roleName(), tokenLen);
        if (tokenLen == 0) {
            log.warn("Supabase access_token пустой — запросы PostgREST с RLS пойдут как anon (без JWT), кроме режима service_role.");
        }
        AppUserPrincipal principal = new AppUserPrincipal(u, s.accessToken());
        return new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
