package com.stockpilot.controller;

import com.stockpilot.entity.enums.ZoneType;
import com.stockpilot.service.MasterDataService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/zones")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@RequiredArgsConstructor
public class ZoneController {

    private final MasterDataService masterDataService;

    @GetMapping
    public String listZones(Model model) {
        model.addAttribute("zones", masterDataService.findAllZones());
        model.addAttribute("warehouses", masterDataService.findActiveWarehouses());
        model.addAttribute("zoneTypes", ZoneType.values());
        return "zones";
    }

    @PostMapping
    public String saveZone(@RequestParam(required = false) Long id,
                           @RequestParam Long warehouseId,
                           @RequestParam String zoneCode,
                           @RequestParam ZoneType zoneType,
                           Authentication auth,
                           RedirectAttributes redirectAttributes) {
        masterDataService.saveZone(id, warehouseId, zoneCode, zoneType, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Raf/Bölge kaydedildi: " + zoneCode);
        return "redirect:/zones";
    }

    @PostMapping("/{id}/toggle")
    public String toggleZone(@PathVariable Long id,
                             @RequestParam boolean active,
                             Authentication auth,
                             RedirectAttributes redirectAttributes) {
        masterDataService.toggleZoneActive(id, active, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Bölge durumu güncellendi.");
        return "redirect:/zones";
    }
}
