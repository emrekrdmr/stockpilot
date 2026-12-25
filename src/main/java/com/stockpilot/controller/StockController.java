package com.stockpilot.controller;

import com.stockpilot.exception.InsufficientStockException;
import com.stockpilot.model.AppUser;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.model.SalesOrderStatus;
import com.stockpilot.model.ShipmentStatus;
import com.stockpilot.repository.AppUserRepository;
import com.stockpilot.repository.AuditLogRepository;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.PurchaseOrderRepository;
import com.stockpilot.repository.SalesOrderRepository;
import com.stockpilot.repository.ShelfRepository;
import com.stockpilot.repository.ShipmentRepository;
import com.stockpilot.repository.StockMovementRepository;
import com.stockpilot.repository.WarehouseRepository;
import com.stockpilot.service.StockService;
import java.math.BigDecimal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class StockController {

    private final StockService stockService;
    private final AppUserRepository appUserRepository;
    private final WarehouseRepository warehouseRepository;
    private final ShelfRepository shelfRepository;
    private final AuditLogRepository auditLogRepository;
    private final ProductRepository productRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final ShipmentRepository shipmentRepository;
    private final StockMovementRepository stockMovementRepository;

    public StockController(
            StockService stockService,
            AppUserRepository appUserRepository,
            WarehouseRepository warehouseRepository,
            ShelfRepository shelfRepository,
            AuditLogRepository auditLogRepository,
            ProductRepository productRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            SalesOrderRepository salesOrderRepository,
            ShipmentRepository shipmentRepository,
            StockMovementRepository stockMovementRepository) {
        this.stockService = stockService;
        this.appUserRepository = appUserRepository;
        this.warehouseRepository = warehouseRepository;
        this.shelfRepository = shelfRepository;
        this.auditLogRepository = auditLogRepository;
        this.productRepository = productRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.salesOrderRepository = salesOrderRepository;
        this.shipmentRepository = shipmentRepository;
        this.stockMovementRepository = stockMovementRepository;
    }

    @GetMapping({"/", "/dashboard"})
    public String index(Model model) {
        // ADMIN KPI ve özet verileri
        model.addAttribute("adminTotalUsers", appUserRepository.count());
        model.addAttribute("adminActiveUsers",
                appUserRepository.findAll().stream().filter(AppUser::isActive).count());
        model.addAttribute("adminTotalWarehouses", warehouseRepository.count());
        model.addAttribute("adminTotalShelves", shelfRepository.count());
        model.addAttribute("adminTotalAuditLogs", auditLogRepository.count());
        model.addAttribute("adminRecentAuditLogs",
                auditLogRepository.findAllByOrderByTimestampDesc().stream().limit(5).toList());

        // MANAGER KPI ve özet verileri
        BigDecimal totalStockValue = stockService.getAllStocks().stream()
                .map(s -> s.getProduct().getPrice().multiply(BigDecimal.valueOf(s.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        var pendingPurchaseOrders = purchaseOrderRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(po -> po.getStatus() == PurchaseOrderStatus.PENDING)
                .toList();
        var draftSalesOrders = salesOrderRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(so -> so.getStatus() == SalesOrderStatus.DRAFT)
                .toList();

        model.addAttribute("managerTotalStockValue", totalStockValue);
        model.addAttribute("managerTotalProducts", productRepository.count());
        model.addAttribute("managerPendingPurchaseOrders", pendingPurchaseOrders);
        model.addAttribute("managerPendingPurchaseCount", pendingPurchaseOrders.size());
        model.addAttribute("managerDraftSalesOrders", draftSalesOrders);
        model.addAttribute("managerDraftSalesCount", draftSalesOrders.size());

        // STAFF KPI ve özet verileri
        long approvedPurchaseCount = purchaseOrderRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(po -> po.getStatus() == PurchaseOrderStatus.APPROVED)
                .count();
        long confirmedSalesCount = salesOrderRepository.findAllByOrderByCreatedAtDesc().stream()
                .filter(so -> so.getStatus() == SalesOrderStatus.CONFIRMED)
                .count();
        long activeShipmentsCount = shipmentRepository.findAllByOrderByShippedDateDesc().stream()
                .filter(sh -> sh.getStatus() != ShipmentStatus.DELIVERED)
                .count();

        model.addAttribute("staffApprovedPurchaseCount", approvedPurchaseCount);
        model.addAttribute("staffConfirmedSalesCount", confirmedSalesCount);
        model.addAttribute("staffActiveShipmentsCount", activeShipmentsCount);
        model.addAttribute("staffTotalMovementsCount", stockMovementRepository.count());
        model.addAttribute("staffRecentMovements",
                stockService.getRecentMovements().stream().limit(5).toList());

        return "index";
    }

    @PostMapping("/warehouses")
    public String addWarehouse(
            @RequestParam String name,
            @RequestParam String location,
            @RequestParam(required = false) String redirectTo,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.addWarehouse(name, location);
            redirectAttributes.addFlashAttribute("successMessage", "Depo başarıyla eklendi.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:" + safeRedirect(redirectTo);
    }

    @PostMapping("/products")
    public String addProduct(
            @RequestParam String sku,
            @RequestParam String name,
            @RequestParam BigDecimal price,
            @RequestParam(required = false) String redirectTo,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.addProduct(sku, name, price);
            redirectAttributes.addFlashAttribute("successMessage", "Ürün başarıyla eklendi.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:" + safeRedirect(redirectTo);
    }

    @PostMapping("/stocks/in")
    public String stockIn(
            @RequestParam Long warehouseId,
            @RequestParam Long productId,
            @RequestParam int quantity,
            @RequestParam(required = false) String redirectTo,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.stockIn(warehouseId, productId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", "Stok girişi başarıyla tamamlandı.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:" + safeRedirect(redirectTo);
    }

    @PostMapping("/stocks/out")
    public String stockOut(
            @RequestParam Long warehouseId,
            @RequestParam Long productId,
            @RequestParam Integer quantity,
            @RequestParam(required = false) String redirectTo,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.removeStock(warehouseId, productId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", "Stok çıkışı başarıyla tamamlandı.");
        } catch (InsufficientStockException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:" + safeRedirect(redirectTo);
    }

    @PostMapping("/stocks/transfer")
    public String transferStock(
            @RequestParam Long sourceWarehouseId,
            @RequestParam Long targetWarehouseId,
            @RequestParam Long productId,
            @RequestParam int quantity,
            @RequestParam(required = false) String redirectTo,
            RedirectAttributes redirectAttributes) {
        try {
            stockService.transferStock(sourceWarehouseId, targetWarehouseId, productId, quantity);
            redirectAttributes.addFlashAttribute("successMessage", "Depolar arası stok transferi başarıyla gerçekleştirildi.");
        } catch (InsufficientStockException | IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:" + safeRedirect(redirectTo);
    }

    private String safeRedirect(String redirectTo) {
        if ("/movements".equals(redirectTo) || "/warehouses".equals(redirectTo) || "/products".equals(redirectTo)) {
            return redirectTo;
        }
        return "/";
    }
}
