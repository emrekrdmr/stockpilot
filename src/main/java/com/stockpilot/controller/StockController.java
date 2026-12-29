package com.stockpilot.controller;

import com.stockpilot.entity.enums.MovementType;
import com.stockpilot.service.MasterDataService;
import com.stockpilot.service.StockService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/stocks")
@RequiredArgsConstructor
public class StockController {

    private final StockService stockService;
    private final MasterDataService masterDataService;

    @GetMapping
    public String listStocks(Model model) {
        model.addAttribute("balances", stockService.findAllBalances());
        model.addAttribute("lowStockProductIds", stockService.getLowStockProductIds());
        return "stocks";
    }

    @GetMapping("/transfer")
    public String transferPage(Model model) {
        model.addAttribute("products", masterDataService.findActiveProducts());
        model.addAttribute("warehouses", masterDataService.findActiveWarehouses());
        model.addAttribute("zones", masterDataService.findActiveZones());
        return "stock-transfer";
    }

    @PostMapping("/movement")
    public String recordMovement(@RequestParam Long productId,
                                 @RequestParam Long warehouseId,
                                 @RequestParam Long zoneId,
                                 @RequestParam MovementType movementType,
                                 @RequestParam int quantity,
                                 @RequestParam(required = false) String note,
                                 Authentication auth,
                                 RedirectAttributes redirectAttributes) {
        if (movementType == MovementType.ADJUSTMENT && !isAdminOrManager(auth)) {
            throw new AccessDeniedException("Stok düzeltme (ADJUSTMENT) işlemi sadece ADMIN ve MANAGER tarafından yapılabilir.");
        }
        if (movementType != MovementType.IN
                && movementType != MovementType.OUT
                && movementType != MovementType.ADJUSTMENT) {
            throw new AccessDeniedException("Manuel hareket için yalnızca IN, OUT veya ADJUSTMENT türü kullanılabilir.");
        }
        stockService.recordManualMovement(productId, warehouseId, zoneId, movementType, quantity, note, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Stok hareketi kaydedildi.");
        return "redirect:/stocks";
    }

    @PostMapping("/transfer")
    public String transferStock(@RequestParam Long productId,
                                @RequestParam Long sourceWarehouseId,
                                @RequestParam Long sourceZoneId,
                                @RequestParam Long targetWarehouseId,
                                @RequestParam Long targetZoneId,
                                @RequestParam int quantity,
                                @RequestParam(required = false) String note,
                                Authentication auth,
                                RedirectAttributes redirectAttributes) {
        stockService.transferStock(productId, sourceWarehouseId, sourceZoneId,
                targetWarehouseId, targetZoneId, quantity, note, auth.getName());
        redirectAttributes.addFlashAttribute("successMessage", "Stok transferi başarıyla tamamlandı.");
        return "redirect:/stocks";
    }

    private boolean isAdminOrManager(Authentication auth) {
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_MANAGER".equals(a.getAuthority()));
    }
}
