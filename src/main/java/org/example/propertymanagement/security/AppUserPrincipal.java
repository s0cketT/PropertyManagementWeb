package org.example.propertymanagement.security;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.example.propertymanagement.entity.PublicUserRecord;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class AppUserPrincipal implements UserDetails {

    private final PublicUserRecord user;
    /** JWT Supabase из ответа password grant — для PATCH без service_role (RLS). */
    private final String supabaseAccessToken;

    public AppUserPrincipal(PublicUserRecord user, String supabaseAccessToken) {
        this.user = user;
        this.supabaseAccessToken = supabaseAccessToken;
    }

    public PublicUserRecord user() {
        return user;
    }

    /** UUID из {@code public.users} / {@code auth.users}. */
    public String userId() {
        return user.id();
    }

    public Optional<String> supabaseAccessToken() {
        return Optional.ofNullable(supabaseAccessToken).filter(s -> !s.isBlank());
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        String role = user.roleName();
        if ("Администратор".equals(role)) {
            return List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
        }
        if ("Менеджер".equals(role)) {
            return List.of(new SimpleGrantedAuthority("ROLE_MANAGER"));
        }
        return List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Override
    public String getPassword() {
        return "";
    }

    @Override
    public String getUsername() {
        return user.email();
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
