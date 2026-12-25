package com.stockpilot.controller;

import com.stockpilot.dto.OrderItemRequest;
import com.stockpilot.service.MasterDataService;
import com.stockpilot.service.SalesOrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/sales-orders")
@RequiredArgsConstructor
public class SalesOrderController {

    private final SalesOrderService salesOrderService;
    private final MasterDataService masterDataService;

    @GetMapping
    public String listSalesOrders(Model model) {
        model.addAttribute("orders", salesOrderService.findAll());
        model.addAttribute("customers", masterDataService.findActiveCustomers());
        model.addAttribute("warehouses", masterDataService.findActiveWarehouses());
        model.addAttribute("zones", masterDataService.findActiveZones());
        model.addAttribute("products", masterDataService.findActiveProducts());
        return "sales-orders";
    }

    @PostMapping
    public String createSalesOrder(@RequestParam Long customerId,
                                   @RequestParam Long warehouseId,
                                   @RequestParam Long zoneId,
                                   @RequestParam Long productId,
                                   @RequestParam Integer quantity,
                                   Authentication auth,
                                   RedirectAttributes redirectAttributes) {
        salesOrderService.createSalesOrder(
                customerId,
                warehouseId,
                List.of(new OrderItemRequest(productId, zoneId, quantity, null)),
                auth.getName()
        );
        redirectAttributes.addFlashAttribute("successMessage", "Satış siparişi oluşturuldu.");
        return "redirect:/sales-orders";
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public String approveSalesOrder(@PathVariable Long id,
                                    Authentication auth,
                                    RedirectAttributes redirectAttributes) {
        salesOrderService.approveSalesOrder(id, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Satış siparişi onaylandı, stok rezerve edildi ve sevkiyat oluşturuldu.");
        return "redirect:/sales-orders";
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public String cancelSalesOrder(@PathVariable Long id,
                                   Authentication auth,
                                   RedirectAttributes redirectAttributes) {
        salesOrderService.cancelSalesOrder(id, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Satış siparişi iptal edildi.");
        return "redirect:/sales-orders";
    }
}
