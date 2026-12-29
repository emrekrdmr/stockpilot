package com.stockpilot.controller;

import com.stockpilot.dto.UserCreateRequest;
import com.stockpilot.entity.enums.RoleName;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/users")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping
    public String listUsers(Model model) {
        model.addAttribute("users", userService.findAll());
        model.addAttribute("roles", RoleName.values());
        return "users";
    }

    @PostMapping
    public String createUser(@Valid @ModelAttribute UserCreateRequest form,
                             BindingResult bindingResult,
                             Authentication auth,
                             RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            throw new BusinessRuleException(bindingResult.getAllErrors().get(0).getDefaultMessage());
        }
        userService.createUser(form.getUsername(), form.getPassword(), form.getFullName(),
                form.getEmail(), form.getRoleName(), auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Kullanıcı oluşturuldu: " + form.getUsername());
        return "redirect:/users";
    }

    @PostMapping("/{id}/toggle")
    public String toggleActive(@PathVariable Long id,
                               @RequestParam boolean active,
                               Authentication auth,
                               RedirectAttributes redirectAttributes) {
        userService.toggleActive(id, active, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Kullanıcı durumu güncellendi.");
        return "redirect:/users";
    }

    @PostMapping("/{id}/role")
    public String changeRole(@PathVariable Long id,
                             @RequestParam RoleName roleName,
                             Authentication auth,
                             RedirectAttributes redirectAttributes) {
        userService.changeUserRole(id, roleName, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Kullanıcı rolü güncellendi.");
        return "redirect:/users";
    }
}
