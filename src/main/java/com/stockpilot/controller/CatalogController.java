package com.stockpilot.controller;

import com.stockpilot.model.Brand;
import com.stockpilot.model.Category;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.model.Shelf;
import com.stockpilot.model.Warehouse;
import com.stockpilot.repository.BrandRepository;
import com.stockpilot.repository.CategoryRepository;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.PurchaseOrderRepository;
import com.stockpilot.repository.ShelfRepository;
import com.stockpilot.repository.WarehouseRepository;
import com.stockpilot.service.AuditLogService;
import com.stockpilot.service.StockService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class CatalogController {

    private final StockService stockService;
    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final ShelfRepository shelfRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final AuditLogService auditLogService;

    public CatalogController(
            StockService stockService,
            WarehouseRepository warehouseRepository,
            ProductRepository productRepository,
            CategoryRepository categoryRepository,
            BrandRepository brandRepository,
            ShelfRepository shelfRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            AuditLogService auditLogService) {
        this.stockService = stockService;
        this.warehouseRepository = warehouseRepository;
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.brandRepository = brandRepository;
        this.shelfRepository = shelfRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.auditLogService = auditLogService;
    }

    @GetMapping("/warehouses")
    public String warehouses(Model model) {
        model.addAttribute("warehouses", stockService.getAllWarehouses());
        return "warehouses";
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/warehouses/delete/{id}")
    public String deleteWarehouse(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            warehouseRepository.deleteById(id);
            auditLogService.log("DELETE", "Warehouse", "Depo silindi ID: " + id);
            redirectAttributes.addFlashAttribute("successMessage", "Depo silindi.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "Depo ilişkili kayıtlar nedeniyle silinemedi.");
        }
        return "redirect:/warehouses";
    }

    @GetMapping("/products")
    public String products(Model model) {
        model.addAttribute("products", stockService.getAllProducts());
        return "products";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/products/delete/{id}")
    public String deleteProduct(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            productRepository.deleteById(id);
            auditLogService.log("DELETE", "Product", "Ürün silindi ID: " + id);
            redirectAttributes.addFlashAttribute("successMessage", "Ürün silindi.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "Ürün ilişkili stok/hareket kayıtları nedeniyle silinemedi.");
        }
        return "redirect:/products";
    }

    @GetMapping("/stocks")
    public String stocks(Model model) {
        model.addAttribute("stocks", stockService.getAllStocks());
        model.addAttribute("warehouses", stockService.getAllWarehouses());
        model.addAttribute("products", stockService.getAllProducts());
        return "stocks";
    }

    @GetMapping("/movements")
    public String movements(Model model) {
        model.addAttribute("movements", stockService.getRecentMovements());
        model.addAttribute("warehouses", stockService.getAllWarehouses());
        model.addAttribute("products", stockService.getAllProducts());
        model.addAttribute("approvedPurchaseOrders",
                purchaseOrderRepository.findAllByOrderByCreatedAtDesc().stream()
                        .filter(po -> po.getStatus() == PurchaseOrderStatus.APPROVED)
                        .toList());
        return "movements";
    }

    @GetMapping("/categories")
    public String categories(Model model) {
        model.addAttribute("categories", categoryRepository.findAll());
        return "categories";
    }

    @PostMapping("/categories")
    public String addCategory(
            @RequestParam String name,
            @RequestParam(required = false) String description,
            RedirectAttributes redirectAttributes) {
        if (name == null || name.isBlank()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Kategori adı boş olamaz.");
            return "redirect:/categories";
        }
        categoryRepository.save(new Category(name.trim(), description != null ? description.trim() : ""));
        auditLogService.log("CREATE", "Category", "Kategori eklendi: " + name.trim());
        redirectAttributes.addFlashAttribute("successMessage", "Kategori eklendi.");
        return "redirect:/categories";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/categories/delete/{id}")
    public String deleteCategory(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        categoryRepository.deleteById(id);
        auditLogService.log("DELETE", "Category", "Kategori silindi ID: " + id);
        redirectAttributes.addFlashAttribute("successMessage", "Kategori silindi.");
        return "redirect:/categories";
    }

    @GetMapping("/brands")
    public String brands(Model model) {
        model.addAttribute("brands", brandRepository.findAll());
        return "brands";
    }

    @PostMapping("/brands")
    public String addBrand(
            @RequestParam String name,
            @RequestParam String country,
            RedirectAttributes redirectAttributes) {
        if (name == null || name.isBlank() || country == null || country.isBlank()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Marka adı ve ülke boş olamaz.");
            return "redirect:/brands";
        }
        brandRepository.save(new Brand(name.trim(), country.trim()));
        auditLogService.log("CREATE", "Brand", "Marka eklendi: " + name.trim());
        redirectAttributes.addFlashAttribute("successMessage", "Marka eklendi.");
        return "redirect:/brands";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/brands/delete/{id}")
    public String deleteBrand(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        brandRepository.deleteById(id);
        auditLogService.log("DELETE", "Brand", "Marka silindi ID: " + id);
        redirectAttributes.addFlashAttribute("successMessage", "Marka silindi.");
        return "redirect:/brands";
    }

    @GetMapping("/shelves")
    public String shelves(Model model) {
        model.addAttribute("shelves", shelfRepository.findAll());
        model.addAttribute("warehouses", stockService.getAllWarehouses());
        return "shelves";
    }

    @PostMapping("/shelves")
    public String addShelf(
            @RequestParam String code,
            @RequestParam String zone,
            @RequestParam Integer capacity,
            @RequestParam Long warehouseId,
            RedirectAttributes redirectAttributes) {
        if (code == null || code.isBlank() || zone == null || zone.isBlank() || capacity == null || capacity <= 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "Raf kodu, bölgesi ve pozitif kapasite zorunludur.");
            return "redirect:/shelves";
        }
        Warehouse warehouse = warehouseRepository.findById(warehouseId).orElse(null);
        if (warehouse == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Seçilen depo bulunamadı.");
            return "redirect:/shelves";
        }
        shelfRepository.save(new Shelf(code.trim(), zone.trim(), capacity, warehouse));
        auditLogService.log("CREATE", "Shelf", "Raf eklendi: " + code.trim());
        redirectAttributes.addFlashAttribute("successMessage", "Raf başarıyla eklendi.");
        return "redirect:/shelves";
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/shelves/delete/{id}")
    public String deleteShelf(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        shelfRepository.deleteById(id);
        auditLogService.log("DELETE", "Shelf", "Raf silindi ID: " + id);
        redirectAttributes.addFlashAttribute("successMessage", "Raf silindi.");
        return "redirect:/shelves";
    }
}
