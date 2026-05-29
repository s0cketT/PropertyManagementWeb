package org.example.propertymanagement.controller;

import org.example.propertymanagement.security.AppUserPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class HomeController {

    @GetMapping("/")
    public String home(@AuthenticationPrincipal AppUserPrincipal principal) {
        if (principal == null) {
            return "redirect:/login";
        }
        return principal.isPanelAdmin() ? "redirect:/admin/applications" : "redirect:/manager/applications";
    }
}
