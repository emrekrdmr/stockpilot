package com.stockpilot.controller;

import com.stockpilot.service.MasterDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/suppliers")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@RequiredArgsConstructor
public class SupplierController {

    private final MasterDataService masterDataService;

    @GetMapping
    public String listSuppliers(Model model) {
        model.addAttribute("suppliers", masterDataService.findAllSuppliers());
        return "suppliers";
    }

    @PostMapping
    public String saveSupplier(@RequestParam(required = false) Long id,
                               @RequestParam String taxNo,
                               @RequestParam String name,
                               @RequestParam(required = false) String contactPerson,
                               @RequestParam(required = false) String phone,
                               @RequestParam(required = false) String email,
                               Authentication auth,
                               RedirectAttributes redirectAttributes) {
        masterDataService.saveSupplier(id, taxNo, name, contactPerson, phone, email, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Tedarikçi kaydedildi: " + name);
        return "redirect:/suppliers";
    }

    @PostMapping("/{id}/toggle")
    public String toggleSupplier(@PathVariable Long id,
                                 @RequestParam boolean active,
                                 Authentication auth,
                                 RedirectAttributes redirectAttributes) {
        masterDataService.toggleSupplierActive(id, active, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Tedarikçi durumu güncellendi.");
        return "redirect:/suppliers";
    }
}
