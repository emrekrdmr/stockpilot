package com.stockpilot.controller;

import com.stockpilot.dto.OrderItemRequest;
import com.stockpilot.service.MasterDataService;
import com.stockpilot.service.PurchaseOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.List;

@Controller
@RequestMapping("/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;
    private final MasterDataService masterDataService;

    @GetMapping
    public String listPurchaseOrders(Model model) {
        model.addAttribute("orders", purchaseOrderService.findAll());
        return "purchase-orders";
    }

    @GetMapping("/new")
    public String newPurchaseOrderForm(Model model) {
        model.addAttribute("suppliers", masterDataService.findActiveSuppliers());
        model.addAttribute("warehouses", masterDataService.findActiveWarehouses());
        model.addAttribute("zones", masterDataService.findActiveZones());
        model.addAttribute("products", masterDataService.findActiveProducts());
        return "purchase-order-new";
    }

    @PostMapping
    public String createPurchaseOrder(@RequestParam Long supplierId,
                                      @RequestParam Long warehouseId,
                                      @RequestParam Long zoneId,
                                      @RequestParam Long productId,
                                      @RequestParam Integer quantity,
                                      @RequestParam(required = false) BigDecimal unitPrice,
                                      Authentication auth,
                                      RedirectAttributes redirectAttributes) {
        purchaseOrderService.createPurchaseOrder(
                supplierId,
                warehouseId,
                List.of(new OrderItemRequest(productId, zoneId, quantity, unitPrice)),
                auth.getName()
        );
        redirectAttributes.addFlashAttribute("successMessage", "Satın alma siparişi oluşturuldu.");
        return "redirect:/purchase-orders";
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public String approvePurchaseOrder(@PathVariable Long id,
                                       Authentication auth,
                                       RedirectAttributes redirectAttributes) {
        purchaseOrderService.approvePurchaseOrder(id, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Satın alma siparişi onaylandı.");
        return "redirect:/purchase-orders";
    }

    @PostMapping("/{id}/receive")
    public String receivePurchaseOrder(@PathVariable Long id,
                                       Authentication auth,
                                       RedirectAttributes redirectAttributes) {
        purchaseOrderService.receivePurchaseOrder(id, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Mal kabulü tamamlandı ve stoklar güncellendi.");
        return "redirect:/purchase-orders";
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public String cancelPurchaseOrder(@PathVariable Long id,
                                      Authentication auth,
                                      RedirectAttributes redirectAttributes) {
        purchaseOrderService.cancelPurchaseOrder(id, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Satın alma siparişi iptal edildi.");
        return "redirect:/purchase-orders";
    }
}
