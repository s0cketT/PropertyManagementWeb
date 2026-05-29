package org.example.propertymanagement.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class StaffLoginSuccessHandler implements AuthenticationSuccessHandler {

    private static final Logger log = LoggerFactory.getLogger(StaffLoginSuccessHandler.class);

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        Object rawPrincipal = authentication.getPrincipal();
        if (!(rawPrincipal instanceof AppUserPrincipal principal)) {
            log.warn("Успешный вход с неожиданным principal: {}", rawPrincipal != null ? rawPrincipal.getClass() : null);
            response.sendRedirect("/manager/applications");
            return;
        }
        String target = principal.isPanelAdmin() ? "/admin/applications" : "/manager/applications";
        log.info(
                "Успешный вход: userId={} email={} roles={} → redirect={}",
                principal.userId(),
                principal.getUsername(),
                authentication.getAuthorities(),
                target);
        response.sendRedirect(target);
    }
}
