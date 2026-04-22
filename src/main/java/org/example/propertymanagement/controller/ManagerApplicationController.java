package org.example.propertymanagement.controller;

import java.time.LocalDate;

import org.example.propertymanagement.infrastructure.config.YandexMapsProperties;
import org.example.propertymanagement.security.AppUserPrincipal;
import org.example.propertymanagement.service.PropertyApplicationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

@Controller
public class ManagerApplicationController {

    private static final Logger log = LoggerFactory.getLogger(ManagerApplicationController.class);

    private final PropertyApplicationService propertyApplicationService;
    private final YandexMapsProperties yandexMapsProperties;

    public ManagerApplicationController(
            PropertyApplicationService propertyApplicationService,
            YandexMapsProperties yandexMapsProperties) {
        this.propertyApplicationService = propertyApplicationService;
        this.yandexMapsProperties = yandexMapsProperties;
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/manager/applications";
    }

    @GetMapping("/manager/applications")
    public String list(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @RequestParam(required = false) Integer statusId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) String email,
            Model model) {
        log.info("GET /manager/applications — statusId={}, dateFrom={}, dateTo={}, email={}", statusId, dateFrom, dateTo, email);
        String uid = principal != null ? principal.userId() : null;
        var applications = propertyApplicationService.listApplications(
                statusId, dateFrom, dateTo, email, uid, staffAccessToken(principal));
        var statuses = propertyApplicationService.listApplicationStatuses();
        model.addAttribute("applications", applications);
        model.addAttribute("statuses", statuses);
        model.addAttribute("selectedStatusId", statusId);
        model.addAttribute("dateFrom", dateFrom);
        model.addAttribute("dateTo", dateTo);
        model.addAttribute("emailFilter", email != null ? email : "");
        return "manager/applications";
    }

    @GetMapping("/manager/mine")
    public String myApplications(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @RequestParam(required = false) Integer statusId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) String email,
            Model model) {
        String userId = principal.userId();
        var applications = propertyApplicationService.listMyApplications(
                userId, statusId, dateFrom, dateTo, email, userId, staffAccessToken(principal));
        var statuses = propertyApplicationService.listApplicationStatuses();
        model.addAttribute("applications", applications);
        model.addAttribute("statuses", statuses);
        model.addAttribute("selectedStatusId", statusId);
        model.addAttribute("dateFrom", dateFrom);
        model.addAttribute("dateTo", dateTo);
        model.addAttribute("emailFilter", email != null ? email : "");
        model.addAttribute("mineView", true);
        return "manager/applications";
    }

    @PostMapping("/manager/applications/{id}/take")
    public String takeInWork(
            @PathVariable("id") long id,
            @AuthenticationPrincipal AppUserPrincipal principal,
            RedirectAttributes redirectAttributes) {
        try {
            propertyApplicationService.takeApplicationInProgress(
                    id,
                    principal.userId(),
                    principal.supabaseAccessToken().orElse(null));
            redirectAttributes.addFlashAttribute("successMessage", "Заявка взята в работу.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/manager/applications/" + id;
    }

    @PostMapping("/manager/applications/{id}/complete")
    public String complete(
            @PathVariable("id") long id,
            @RequestParam(required = false) String managerNote,
            @AuthenticationPrincipal AppUserPrincipal principal,
            RedirectAttributes redirectAttributes) {
        try {
            propertyApplicationService.completeApplication(
                    id,
                    principal.userId(),
                    managerNote,
                    principal.supabaseAccessToken().orElse(null));
            redirectAttributes.addFlashAttribute("successMessage", "Заявка завершена.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/manager/applications/" + id;
    }

    @PostMapping("/manager/applications/{id}/cancel")
    public String cancel(
            @PathVariable("id") long id,
            @RequestParam(required = false) String managerNote,
            @AuthenticationPrincipal AppUserPrincipal principal,
            RedirectAttributes redirectAttributes) {
        try {
            propertyApplicationService.cancelApplication(
                    id,
                    principal.userId(),
                    managerNote,
                    principal.supabaseAccessToken().orElse(null));
            redirectAttributes.addFlashAttribute("successMessage", "Заявка отменена.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/manager/applications/" + id;
    }

    @GetMapping("/manager/applications/{id}")
    public String detail(
            @PathVariable("id") long id,
            @AuthenticationPrincipal AppUserPrincipal principal,
            Model model) {
        String viewerId = principal != null ? principal.userId() : null;
        var detail = propertyApplicationService.getApplicationDetail(
                        id, viewerId, staffAccessToken(principal))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Заявка не найдена"));
        model.addAttribute("detail", detail);
        model.addAttribute("yandexMapsApiKey", yandexMapsProperties.mapsApiKey());
        return "manager/application-detail";
    }

    private static String staffAccessToken(AppUserPrincipal principal) {
        if (principal == null) {
            return null;
        }
        return principal.supabaseAccessToken().orElse(null);
    }
}
