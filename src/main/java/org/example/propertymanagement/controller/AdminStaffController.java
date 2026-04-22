package org.example.propertymanagement.controller;

import org.example.propertymanagement.security.AppUserPrincipal;
import org.example.propertymanagement.service.StaffAdminService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AdminStaffController {

    private final StaffAdminService staffAdminService;

    public AdminStaffController(StaffAdminService staffAdminService) {
        this.staffAdminService = staffAdminService;
    }

    @GetMapping("/admin/staff")
    public String staffPage(@AuthenticationPrincipal AppUserPrincipal principal, Model model) {
        String token = staffAccessToken(principal);
        model.addAttribute("staffAvailable", staffAdminService.staffManagementAvailable(token));
        model.addAttribute("staff", staffAdminService.listStaff(token));
        model.addAttribute("actingUserId", principal != null ? principal.userId() : "");
        return "admin/staff";
    }

    @PostMapping("/admin/staff/add")
    public String addStaff(
            @RequestParam String email,
            @RequestParam String role,
            @AuthenticationPrincipal AppUserPrincipal principal,
            RedirectAttributes redirectAttributes) {
        try {
            staffAdminService.assignStaffRole(email, role, staffAccessToken(principal));
            redirectAttributes.addFlashAttribute("successMessage", "Роль назначена.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/admin/staff";
    }

    @PostMapping("/admin/staff/update-role")
    public String updateStaffRole(
            @RequestParam String userId,
            @RequestParam String role,
            @AuthenticationPrincipal AppUserPrincipal principal,
            RedirectAttributes redirectAttributes) {
        try {
            staffAdminService.updateStaffRole(
                    userId, role, principal != null ? principal.userId() : null, staffAccessToken(principal));
            redirectAttributes.addFlashAttribute("successMessage", "Роль обновлена.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/admin/staff";
    }

    private static String staffAccessToken(AppUserPrincipal principal) {
        if (principal == null) {
            return null;
        }
        return principal.supabaseAccessToken().orElse(null);
    }
}
