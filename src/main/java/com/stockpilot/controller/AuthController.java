package com.stockpilot.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class AuthController {

    @GetMapping("/login")
    public String loginPage() {
        return "login";
    }

    @GetMapping("/access-denied")
    public String accessDenied(Model model) {
        model.addAttribute("errorTitle", "Yetkisiz İşlem (403)");
        model.addAttribute("errorMessage", "Bu sayfaya veya işleme erişim yetkiniz bulunmamaktadır.");
        return "error";
    }
}
