package org.example.propertymanagement.security;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.example.propertymanagement.entity.PublicUserRecord;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class AppUserPrincipal implements UserDetails, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final PublicUserRecord user;
    /** JWT Supabase из ответа password grant — для PATCH без service_role (RLS). */
    private final String supabaseAccessToken;
    /** Роль панели по {@code users.role_id}, не по тексту из {@code roles.name}. */
    private final StaffPortalAdmission staffPortalAdmission;

    public AppUserPrincipal(
            PublicUserRecord user,
            String supabaseAccessToken,
            StaffPortalAdmission staffPortalAdmission) {
        this.user = user;
        this.supabaseAccessToken = supabaseAccessToken;
        this.staffPortalAdmission = staffPortalAdmission;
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

    public boolean isPanelAdmin() {
        return staffPortalAdmission == StaffPortalAdmission.ADMIN;
    }

    public boolean isPanelManager() {
        return staffPortalAdmission == StaffPortalAdmission.MANAGER;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return switch (staffPortalAdmission) {
            case ADMIN -> List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
            case MANAGER -> List.of(new SimpleGrantedAuthority("ROLE_MANAGER"));
            case DENIED -> List.of(new SimpleGrantedAuthority("ROLE_USER"));
        };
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
