package org.example.propertymanagement.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

import jakarta.servlet.http.HttpServletRequest;

@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(RestClientResponseException.class)
    public ModelAndView handleSupabaseHttp(RestClientResponseException ex, HttpServletRequest request) {
        String body = ex.getResponseBodyAsString();
        log.error("{} {} — Supabase HTTP {}: {}", request.getMethod(), request.getRequestURI(),
                ex.getStatusCode().value(), body, ex);
        ModelAndView mv = new ModelAndView("error/500");
        mv.setStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        mv.addObject("message",
                "Ошибка Supabase API (HTTP " + ex.getStatusCode().value() + "). "
                        + "Проверьте anon key в app.supabase.anon-key и политики RLS для таблиц и RPC.");
        return mv;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ModelAndView handleResponseStatus(ResponseStatusException ex, HttpServletRequest request) {
        if (ex.getStatusCode() != HttpStatus.NOT_FOUND) {
            log.warn("{} {}: {}", request.getMethod(), request.getRequestURI(), ex.getReason());
        }
        ModelAndView mv = new ModelAndView("error/404");
        mv.setStatus(ex.getStatusCode());
        mv.addObject("message", ex.getReason() != null ? ex.getReason() : "Ошибка");
        return mv;
    }

    @ExceptionHandler(Exception.class)
    public ModelAndView handleAny(Exception ex, HttpServletRequest request) {
        log.error("{} {}", request.getMethod(), request.getRequestURI(), ex);
        ModelAndView mv = new ModelAndView("error/500");
        mv.setStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        mv.addObject("message", "Внутренняя ошибка сервера");
        return mv;
    }
}
