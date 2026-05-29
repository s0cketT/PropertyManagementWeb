package org.example.propertymanagement.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Вместо Whitelabel 403 — понятный редирект на страницу входа.
 */
@Component
public class StaffAccessDeniedHandler implements AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(StaffAccessDeniedHandler.class);

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException) throws IOException {
        if (accessDeniedException instanceof InvalidCsrfTokenException
                || accessDeniedException instanceof MissingCsrfTokenException) {
            log.warn(
                    "CSRF отклонён: {} {} — {}",
                    request.getMethod(),
                    request.getRequestURI(),
                    accessDeniedException.getMessage());
            response.sendRedirect(request.getContextPath() + "/login?error=csrf");
            return;
        }
        if (request.getUserPrincipal() != null) {
            log.warn(
                    "Доступ запрещён для {}: {} {} — {}",
                    request.getUserPrincipal().getName(),
                    request.getMethod(),
                    request.getRequestURI(),
                    accessDeniedException.getMessage());
            response.sendRedirect(request.getContextPath() + "/login?error=access");
            return;
        }
        log.warn(
                "Доступ запрещён (аноним): {} {} — {}",
                request.getMethod(),
                request.getRequestURI(),
                accessDeniedException.getMessage());
        response.sendRedirect(request.getContextPath() + "/login?error");
    }
}
