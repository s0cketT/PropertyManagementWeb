package org.example.propertymanagement.controller;

import java.util.Optional;
import java.util.UUID;

import org.example.propertymanagement.entity.AdminManagerPropertiesDetailEntity;
import org.example.propertymanagement.entity.AdminManagerWorkloadAggregateEntity;
import org.example.propertymanagement.security.AppUserPrincipal;
import org.example.propertymanagement.service.AdminWorkloadService;
import org.example.propertymanagement.service.StaffAdminService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AdminWorkloadController {

    private final AdminWorkloadService adminWorkloadService;
    private final StaffAdminService staffAdminService;

    public AdminWorkloadController(AdminWorkloadService adminWorkloadService, StaffAdminService staffAdminService) {
        this.adminWorkloadService = adminWorkloadService;
        this.staffAdminService = staffAdminService;
    }

    /** Только ADMIN (см. {@code SecurityConfig}): нагрузка менеджеров. */
    @GetMapping("/admin/workload")
    public String managerWorkload(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @RequestParam(name = "managerEmail", required = false) String managerEmail,
            Model model) {
        String token = staffAccessToken(principal);
        boolean rpcAvailable = staffAdminService.staffManagementAvailable(token);
        model.addAttribute("rpcAvailable", rpcAvailable);
        String emailQ = managerEmail != null ? managerEmail.trim() : "";
        model.addAttribute("managerEmailQuery", emailQ);
        Optional<AdminManagerWorkloadAggregateEntity> agg =
                rpcAvailable ? adminWorkloadService.loadWorkload(token, emailQ) : Optional.empty();
        model.addAttribute("workload", agg.orElse(null));
        return "admin/workload";
    }

    /** Карточка менеджера: объекты с назначенным {@code manager_id}. */
    @GetMapping("/admin/workload/{managerUserId}")
    public String managerPropertiesDetail(
            @AuthenticationPrincipal AppUserPrincipal principal,
            @PathVariable(name = "managerUserId") String managerUserId,
            Model model,
            RedirectAttributes redirectAttributes) {
        String trimmed = managerUserId != null ? managerUserId.trim() : "";
        if (!isUuid(trimmed)) {
            redirectAttributes.addFlashAttribute(
                    "workloadFlashError", "Некорректный идентификатор менеджера.");
            return "redirect:/admin/workload";
        }
        String token = staffAccessToken(principal);
        boolean rpcAvailable = staffAdminService.staffManagementAvailable(token);
        model.addAttribute("rpcAvailable", rpcAvailable);
        model.addAttribute("managerUserIdPath", trimmed);
        Optional<AdminManagerPropertiesDetailEntity> det =
                rpcAvailable ? adminWorkloadService.loadManagerPropertiesDetail(token, trimmed) : Optional.empty();
        model.addAttribute("detail", det.orElse(null));
        return "admin/workload-manager-detail";
    }

    private static boolean isUuid(String value) {
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String staffAccessToken(AppUserPrincipal principal) {
        if (principal == null) {
            return null;
        }
        return principal.supabaseAccessToken().orElse(null);
    }
}
