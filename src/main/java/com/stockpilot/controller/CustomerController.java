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
@RequestMapping("/customers")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@RequiredArgsConstructor
public class CustomerController {

    private final MasterDataService masterDataService;

    @GetMapping
    public String listCustomers(Model model) {
        model.addAttribute("customers", masterDataService.findAllCustomers());
        return "customers";
    }

    @PostMapping
    public String saveCustomer(@RequestParam(required = false) Long id,
                               @RequestParam String taxNo,
                               @RequestParam String name,
                               @RequestParam(required = false) String contactPerson,
                               @RequestParam(required = false) String phone,
                               @RequestParam(required = false) String email,
                               @RequestParam(required = false) String city,
                               Authentication auth,
                               RedirectAttributes redirectAttributes) {
        masterDataService.saveCustomer(id, taxNo, name, contactPerson, phone, email, city, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Müşteri kaydedildi: " + name);
        return "redirect:/customers";
    }

    @PostMapping("/{id}/toggle")
    public String toggleCustomer(@PathVariable Long id,
                                 @RequestParam boolean active,
                                 Authentication auth,
                                 RedirectAttributes redirectAttributes) {
        masterDataService.toggleCustomerActive(id, active, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Müşteri durumu güncellendi.");
        return "redirect:/customers";
    }
}
