package com.stockpilot.controller;

import com.stockpilot.exception.InsufficientStockException;
import com.stockpilot.model.Stock;
import com.stockpilot.service.StockService;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class StockController {

    private final StockService stockService;

    public StockController(StockService stockService) {
        this.stockService = stockService;
    }

    @GetMapping({"/", "/dashboard"})
    public String index(Model model) {
        var warehouses = stockService.getAllWarehouses();
        var products = stockService.getAllProducts();
        List<Stock> stocks = stockService.getAllStocks();
        var movements = stockService.getRecentMovements();

        int totalStockQuantity = stocks.stream()
                .mapToInt(Stock::getQuantity)
                .sum();

        model.addAttribute("warehouses", warehouses);
        model.addAttribute("products", products);
        model.addAttribute("stocks", stocks);
        model.addAttribute("movements", movements);
        model.addAttribute("totalStockQuantity", totalStockQuantity);
        return "index";
    }

    @PostMapping("/warehouses")
    public String addWarehouse(
            @RequestParam String name,
            @RequestParam String location,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.addWarehouse(name, location);
            redirectAttributes.addFlashAttribute("successMessage", "Depo başarıyla eklendi.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/";
    }

    @PostMapping("/products")
    public String addProduct(
            @RequestParam String sku,
            @RequestParam String name,
            @RequestParam BigDecimal price,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.addProduct(sku, name, price);
            redirectAttributes.addFlashAttribute("successMessage", "Ürün başarıyla eklendi.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/";
    }

    @PostMapping("/stocks/in")
    public String stockIn(
            @RequestParam Long warehouseId,
            @RequestParam Long productId,
            @RequestParam int quantity,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.stockIn(warehouseId, productId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", "Stok girişi başarıyla tamamlandı.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/";
    }

    @PostMapping("/stocks/out")
    public String stockOut(
            @RequestParam Long warehouseId,
            @RequestParam Long productId,
            @RequestParam Integer quantity,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.removeStock(warehouseId, productId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", "Stok çıkışı başarıyla tamamlandı.");
        } catch (InsufficientStockException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/";
    }

    @PostMapping("/stocks/transfer")
    public String transferStock(
            @RequestParam Long sourceWarehouseId,
            @RequestParam Long targetWarehouseId,
            @RequestParam Long productId,
            @RequestParam int quantity,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.transferStock(sourceWarehouseId, targetWarehouseId, productId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", "Depolar arası stok transferi başarıyla gerçekleştirildi.");
        } catch (InsufficientStockException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/";
    }
}
