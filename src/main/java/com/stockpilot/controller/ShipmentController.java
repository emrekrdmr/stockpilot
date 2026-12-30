package com.stockpilot.controller;

import com.stockpilot.service.ShipmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/shipments")
@RequiredArgsConstructor
public class ShipmentController {

    private final ShipmentService shipmentService;

    @GetMapping
    public String listShipments(Model model) {
        model.addAttribute("shipments", shipmentService.findAll());
        return "shipments";
    }

    @PostMapping("/{id}/ship")
    public String shipOrder(@PathVariable Long id,
                            @RequestParam String carrier,
                            @RequestParam String trackingNo,
                            Authentication auth,
                            RedirectAttributes redirectAttributes) {
        shipmentService.shipOrder(id, carrier, trackingNo, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Sevkiyat yola çıkarıldı.");
        return "redirect:/shipments";
    }

    @PostMapping("/{id}/deliver")
    public String deliverShipment(@PathVariable Long id,
                                  Authentication auth,
                                  RedirectAttributes redirectAttributes) {
        shipmentService.deliverShipment(id, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Sevkiyat teslim edildi.");
        return "redirect:/shipments";
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public String cancelShipment(@PathVariable Long id,
                                 @RequestParam(defaultValue = "false") boolean physicallyReturned,
                                 Authentication auth,
                                 RedirectAttributes redirectAttributes) {
        shipmentService.cancelShipment(id, physicallyReturned, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Sevkiyat iptal edildi ve stoklar güncellendi.");
        return "redirect:/shipments";
    }
}
