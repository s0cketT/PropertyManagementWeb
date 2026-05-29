package org.example.propertymanagement.controller;

import java.time.LocalDate;

import org.example.propertymanagement.infrastructure.PropertySnapshotMissingFields;
import org.example.propertymanagement.infrastructure.config.YandexMapsProperties;
import org.example.propertymanagement.security.AppUserPrincipal;
import org.example.propertymanagement.service.PropertyApplicationService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Controller
public class AdminApplicationController {

    private static final Logger log = LoggerFactory.getLogger(AdminApplicationController.class);

    private final PropertyApplicationService propertyApplicationService;
    private final YandexMapsProperties yandexMapsProperties;

    public AdminApplicationController(
            PropertyApplicationService propertyApplicationService,
            YandexMapsProperties yandexMapsProperties) {
        this.propertyApplicationService = propertyApplicationService;
        this.yandexMapsProperties = yandexMapsProperties;
    }

    @GetMapping("/admin")
    public String adminHome() {
        return "redirect:/admin/applications";
    }

    @GetMapping("/admin/applications")
    public String allApplications(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @RequestParam(required = false) Integer statusId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) String email,
            Model model) {
        String uid = principal != null ? principal.userId() : null;
        var applications = propertyApplicationService.listApplications(
                statusId, dateFrom, dateTo, email, uid, staffAccessToken(principal));
        var statuses = propertyApplicationService.listApplicationStatuses(staffAccessToken(principal));
        model.addAttribute("applications", applications);
        model.addAttribute("statuses", statuses);
        model.addAttribute("selectedStatusId", statusId);
        model.addAttribute("dateFrom", dateFrom);
        model.addAttribute("dateTo", dateTo);
        model.addAttribute("emailFilter", email != null ? email : "");
        model.addAttribute("adminView", true);
        return "admin/applications";
    }

    @GetMapping("/admin/moderation")
    public String moderationQueue(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String email,
            Model model) {
        String token = staffAccessToken(principal);
        log.info(
                "GET /admin/moderation: userId={} email={} roleInSession={} supabaseJwtPresent={} supabaseJwtLength={} dateFrom={} dateTo={} title={} emailFilter={}",
                principal != null ? principal.userId() : null,
                principal != null ? principal.getUsername() : null,
                principal != null ? principal.user().roleName() : null,
                token != null,
                token != null ? token.length() : 0,
                dateFrom,
                dateTo,
                title,
                email);
        model.addAttribute(
                "properties",
                propertyApplicationService.listPropertiesPendingModeration(
                        dateFrom, dateTo, title, email, token));
        model.addAttribute("moderationStatuses", propertyApplicationService.listModerationStatuses());
        model.addAttribute("dateFrom", dateFrom);
        model.addAttribute("dateTo", dateTo);
        model.addAttribute("titleFilter", title != null ? title : "");
        model.addAttribute("emailFilter", email != null ? email : "");
        return "admin/moderation";
    }

    @GetMapping("/admin/moderation/{propertyId}")
    public String moderationDetail(
            @PathVariable int propertyId,
            @AuthenticationPrincipal AppUserPrincipal principal,
            Model model) {
        String token = staffAccessToken(principal);
        String userId = principal != null ? principal.userId() : null;
        var snap = propertyApplicationService.getPropertyFullSnapshot(propertyId, userId, token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Объект не найден"));
        model.addAttribute("property", snap);
        model.addAttribute("missingFieldLabels", PropertySnapshotMissingFields.collect(snap));
        model.addAttribute("canModerate", propertyApplicationService.canModerateProperty(propertyId, token));
        model.addAttribute("propertyId", propertyId);
        model.addAttribute("yandexMapsApiKey", yandexMapsProperties.mapsApiKey() != null ? yandexMapsProperties.mapsApiKey() : "");
        return "admin/moderation-detail";
    }

    @PostMapping("/admin/moderation/{propertyId}/approve")
    public String approveModeration(
            @PathVariable int propertyId,
            @AuthenticationPrincipal AppUserPrincipal principal,
            RedirectAttributes redirectAttributes) {
        try {
            propertyApplicationService.approveProperty(
                    propertyId, principal != null ? principal.userId() : null, staffAccessToken(principal));
            redirectAttributes.addFlashAttribute("successMessage", "Объект одобрен.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/admin/moderation";
    }

    @PostMapping("/admin/moderation/{propertyId}/reject")
    public String rejectModeration(
            @PathVariable int propertyId,
            @RequestParam(required = false) String adminComment,
            @RequestParam(defaultValue = "list") String returnTo,
            @AuthenticationPrincipal AppUserPrincipal principal,
            RedirectAttributes redirectAttributes) {
        try {
            propertyApplicationService.rejectProperty(
                    propertyId, principal != null ? principal.userId() : null, adminComment, staffAccessToken(principal));
            redirectAttributes.addFlashAttribute("successMessage", "Объект отклонён.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        if ("detail".equals(returnTo)) {
            return "redirect:/admin/moderation/" + propertyId;
        }
        return "redirect:/admin/moderation";
    }

    @PostMapping("/admin/properties/{propertyId}/moderation")
    public String updateModeration(
            @PathVariable int propertyId,
            @RequestParam int moderationStatusId,
            @AuthenticationPrincipal AppUserPrincipal principal,
            RedirectAttributes redirectAttributes) {
        try {
            propertyApplicationService.updatePropertyModeration(propertyId, moderationStatusId, staffAccessToken(principal));
            redirectAttributes.addFlashAttribute("successMessage", "Статус модерации обновлён.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/admin/moderation";
    }

    private static String staffAccessToken(AppUserPrincipal principal) {
        if (principal == null) {
            return null;
        }
        return principal.supabaseAccessToken().orElse(null);
    }
}
