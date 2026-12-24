package com.stockpilot.controller;

import com.stockpilot.model.AppUser;
import com.stockpilot.model.Role;
import com.stockpilot.repository.AppUserRepository;
import com.stockpilot.repository.AuditLogRepository;
import com.stockpilot.service.AuditLogService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AppUserRepository appUserRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    public AdminController(
            AppUserRepository appUserRepository,
            AuditLogRepository auditLogRepository,
            PasswordEncoder passwordEncoder,
            AuditLogService auditLogService) {
        this.appUserRepository = appUserRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditLogService = auditLogService;
    }

    @GetMapping("/users")
    public String users(Model model) {
        model.addAttribute("users", appUserRepository.findAll());
        model.addAttribute("roles", Role.values());
        return "users";
    }

    @PostMapping("/users")
    public String addUser(
            @RequestParam String username,
            @RequestParam String password,
            @RequestParam String fullName,
            @RequestParam Role role,
            RedirectAttributes redirectAttributes) {
        if (username == null || username.isBlank() || password == null || password.isBlank()
                || fullName == null || fullName.isBlank()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Kullanıcı adı, şifre ve ad soyad zorunludur.");
            return "redirect:/users";
        }
        if (appUserRepository.existsByUsernameIgnoreCase(username.trim())) {
            redirectAttributes.addFlashAttribute("errorMessage", "Bu kullanıcı adı zaten mevcut.");
            return "redirect:/users";
        }
        appUserRepository.save(new AppUser(
                username.trim(),
                passwordEncoder.encode(password),
                fullName.trim(),
                role,
                true
        ));
        auditLogService.log("CREATE", "AppUser", "Yeni kullanıcı eklendi: " + username.trim() + " (" + role + ")");
        redirectAttributes.addFlashAttribute("successMessage", "Kullanıcı başarıyla oluşturuldu.");
        return "redirect:/users";
    }

    @PostMapping("/users/delete/{id}")
    public String deleteUser(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        appUserRepository.deleteById(id);
        auditLogService.log("DELETE", "AppUser", "Kullanıcı silindi ID: " + id);
        redirectAttributes.addFlashAttribute("successMessage", "Kullanıcı silindi.");
        return "redirect:/users";
    }

    @GetMapping("/audit-logs")
    public String auditLogs(Model model) {
        model.addAttribute("auditLogs", auditLogRepository.findAllByOrderByTimestampDesc());
        return "audit-logs";
    }
}
