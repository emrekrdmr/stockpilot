package com.stockpilot.controller;

import com.stockpilot.service.MasterDataService;
import com.stockpilot.service.StockService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/warehouses")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@RequiredArgsConstructor
public class WarehouseController {

    private final MasterDataService masterDataService;
    private final StockService stockService;

    @GetMapping
    public String listWarehouses(Model model) {
        model.addAttribute("warehouses", masterDataService.findAllWarehouses());
        model.addAttribute("occupancies", stockService.getWarehouseOccupancySummaries());
        return "warehouses";
    }

    @PostMapping
    public String saveWarehouse(@RequestParam(required = false) Long id,
                                @RequestParam String code,
                                @RequestParam String name,
                                @RequestParam String city,
                                @RequestParam(required = false) String address,
                                @RequestParam(defaultValue = "0") Integer capacity,
                                Authentication auth,
                                RedirectAttributes redirectAttributes) {
        masterDataService.saveWarehouse(id, code, name, city, address, capacity, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Depo kaydedildi: " + code);
        return "redirect:/warehouses";
    }

    @PostMapping("/{id}/toggle")
    public String toggleWarehouse(@PathVariable Long id,
                                  @RequestParam boolean active,
                                  Authentication auth,
                                  RedirectAttributes redirectAttributes) {
        masterDataService.toggleWarehouseActive(id, active, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Depo durumu güncellendi.");
        return "redirect:/warehouses";
    }
}
