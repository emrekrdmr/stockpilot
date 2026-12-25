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
@RequestMapping("/categories")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@RequiredArgsConstructor
public class CategoryController {

    private final MasterDataService masterDataService;

    @GetMapping
    public String listCategoriesAndUnits(Model model) {
        model.addAttribute("categories", masterDataService.findAllCategories());
        model.addAttribute("units", masterDataService.findAllUnits());
        return "categories";
    }

    @PostMapping
    public String saveCategory(@RequestParam(required = false) Long id,
                               @RequestParam String code,
                               @RequestParam String name,
                               @RequestParam(required = false) String description,
                               Authentication auth,
                               RedirectAttributes redirectAttributes) {
        masterDataService.saveCategory(id, code, name, description, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Kategori kaydedildi: " + name);
        return "redirect:/categories";
    }

    @PostMapping("/units")
    public String saveUnit(@RequestParam(required = false) Long id,
                           @RequestParam String code,
                           @RequestParam String name,
                           Authentication auth,
                           RedirectAttributes redirectAttributes) {
        masterDataService.saveUnit(id, code, name, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Ölçü birimi kaydedildi: " + code);
        return "redirect:/categories";
    }
}
