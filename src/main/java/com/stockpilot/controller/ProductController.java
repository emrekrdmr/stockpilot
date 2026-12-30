package com.stockpilot.controller;

import com.stockpilot.entity.Product;
import com.stockpilot.service.MasterDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;

@Controller
@RequestMapping("/products")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@RequiredArgsConstructor
public class ProductController {

    private final MasterDataService masterDataService;

    @GetMapping
    public String listProducts(Model model) {
        model.addAttribute("products", masterDataService.findAllProducts());
        return "products";
    }

    @GetMapping({"/form", "/form/{id}"})
    public String productForm(@PathVariable(required = false) Long id, Model model) {
        Product product = (id != null) ? masterDataService.findProductById(id) : new Product();
        model.addAttribute("product", product);
        model.addAttribute("unitLocked", id != null && masterDataService.isProductUnitLocked(id));
        model.addAttribute("categories", masterDataService.findAllCategories());
        model.addAttribute("units", masterDataService.findAllUnits());
        return "product-form";
    }

    @PostMapping("/save")
    public String saveProduct(@RequestParam(required = false) Long id,
                              @RequestParam String sku,
                              @RequestParam String name,
                              @RequestParam Long categoryId,
                              @RequestParam Long unitId,
                              @RequestParam BigDecimal unitCost,
                              @RequestParam BigDecimal salePrice,
                              @RequestParam Integer minStockLevel,
                              Authentication auth,
                              RedirectAttributes redirectAttributes) {
        masterDataService.saveProduct(id, sku, name, categoryId, unitId, unitCost, salePrice, minStockLevel, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Ürün kaydedildi: " + sku);
        return "redirect:/products";
    }

    @PostMapping("/{id}/toggle")
    public String toggleProduct(@PathVariable Long id,
                                @RequestParam boolean active,
                                Authentication auth,
                                RedirectAttributes redirectAttributes) {
        masterDataService.toggleProductActive(id, active, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Ürün durumu güncellendi.");
        return "redirect:/products";
    }
}
