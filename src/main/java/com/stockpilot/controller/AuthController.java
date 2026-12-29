package com.stockpilot.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class AuthController {

    @Value("${app.show-demo-credentials:true}")
    private boolean showDemoCredentials;

    @GetMapping("/login")
    public String loginPage(Model model) {
        model.addAttribute("showDemoCredentials", showDemoCredentials);
        return "login";
    }

    @RequestMapping("/access-denied")
    public String accessDenied(Model model, HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        model.addAttribute("errorTitle", "Yetkisiz İşlem (403)");
        model.addAttribute("errorMessage", "Bu sayfaya veya işleme erişim yetkiniz bulunmamaktadır.");
        return "error";
    }
}
