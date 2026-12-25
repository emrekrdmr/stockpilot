package com.stockpilot.controller;

import com.stockpilot.exception.InsufficientStockException;
import com.stockpilot.model.AuditStatus;
import com.stockpilot.model.Customer;
import com.stockpilot.model.Product;
import com.stockpilot.model.PurchaseOrder;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.model.SalesOrder;
import com.stockpilot.model.SalesOrderStatus;
import com.stockpilot.model.Shipment;
import com.stockpilot.model.ShipmentStatus;
import com.stockpilot.model.StockAudit;
import com.stockpilot.model.Supplier;
import com.stockpilot.model.Warehouse;
import com.stockpilot.repository.CustomerRepository;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.PurchaseOrderRepository;
import com.stockpilot.repository.SalesOrderRepository;
import com.stockpilot.repository.ShipmentRepository;
import com.stockpilot.repository.StockAuditRepository;
import com.stockpilot.repository.SupplierRepository;
import com.stockpilot.repository.WarehouseRepository;
import com.stockpilot.service.AuditLogService;
import com.stockpilot.service.StockService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class OperationsController {

    private final SupplierRepository supplierRepository;
    private final CustomerRepository customerRepository;
    private final WarehouseRepository warehouseRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final ShipmentRepository shipmentRepository;
    private final StockAuditRepository stockAuditRepository;
    private final ProductRepository productRepository;
    private final StockService stockService;
    private final AuditLogService auditLogService;

    public OperationsController(
            SupplierRepository supplierRepository,
            CustomerRepository customerRepository,
            WarehouseRepository warehouseRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            SalesOrderRepository salesOrderRepository,
            ShipmentRepository shipmentRepository,
            StockAuditRepository stockAuditRepository,
            ProductRepository productRepository,
            StockService stockService,
            AuditLogService auditLogService) {
        this.supplierRepository = supplierRepository;
        this.customerRepository = customerRepository;
        this.warehouseRepository = warehouseRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.salesOrderRepository = salesOrderRepository;
        this.shipmentRepository = shipmentRepository;
        this.stockAuditRepository = stockAuditRepository;
        this.productRepository = productRepository;
        this.stockService = stockService;
        this.auditLogService = auditLogService;
    }

    @GetMapping("/suppliers")
    public String suppliers(Model model) {
        model.addAttribute("suppliers", supplierRepository.findAll());
        return "suppliers";
    }

    @PostMapping("/suppliers")
    public String addSupplier(
            @RequestParam String name,
            @RequestParam(required = false) String contactEmail,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String address,
            RedirectAttributes redirectAttributes) {
        if (name == null || name.isBlank()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Tedarikçi adı boş olamaz.");
            return "redirect:/suppliers";
        }
        supplierRepository.save(new Supplier(name.trim(), contactEmail, phone, address));
        auditLogService.log("CREATE", "Supplier", "Tedarikçi eklendi: " + name.trim());
        redirectAttributes.addFlashAttribute("successMessage", "Tedarikçi eklendi.");
        return "redirect:/suppliers";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/suppliers/delete/{id}")
    public String deleteSupplier(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            supplierRepository.deleteById(id);
            auditLogService.log("DELETE", "Supplier", "Tedarikçi silindi ID: " + id);
            redirectAttributes.addFlashAttribute("successMessage", "Tedarikçi silindi.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "İlişkili satın alma siparişleri nedeniyle silinemedi.");
        }
        return "redirect:/suppliers";
    }

    @GetMapping("/customers")
    public String customers(Model model) {
        model.addAttribute("customers", customerRepository.findAll());
        return "customers";
    }

    @PostMapping("/customers")
    public String addCustomer(
            @RequestParam String name,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String city,
            RedirectAttributes redirectAttributes) {
        if (name == null || name.isBlank()) {
            redirectAttributes.addFlashAttribute("errorMessage", "Müşteri adı boş olamaz.");
            return "redirect:/customers";
        }
        customerRepository.save(new Customer(name.trim(), email, phone, city));
        auditLogService.log("CREATE", "Customer", "Müşteri eklendi: " + name.trim());
        redirectAttributes.addFlashAttribute("successMessage", "Müşteri eklendi.");
        return "redirect:/customers";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/customers/delete/{id}")
    public String deleteCustomer(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            customerRepository.deleteById(id);
            auditLogService.log("DELETE", "Customer", "Müşteri silindi ID: " + id);
            redirectAttributes.addFlashAttribute("successMessage", "Müşteri silindi.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "İlişkili satış siparişleri nedeniyle silinemedi.");
        }
        return "redirect:/customers";
    }

    @GetMapping("/purchase-orders")
    public String purchaseOrders(Model model) {
        model.addAttribute("purchaseOrders", purchaseOrderRepository.findAllByOrderByCreatedAtDesc());
        model.addAttribute("suppliers", supplierRepository.findAll());
        model.addAttribute("warehouses", warehouseRepository.findAll());
        model.addAttribute("statuses", PurchaseOrderStatus.values());
        return "purchase-orders";
    }

    @PostMapping("/purchase-orders")
    public String addPurchaseOrder(
            @RequestParam String orderNumber,
            @RequestParam Long supplierId,
            @RequestParam Long warehouseId,
            @RequestParam PurchaseOrderStatus status,
            @RequestParam BigDecimal totalAmount,
            RedirectAttributes redirectAttributes) {
        Supplier supplier = supplierRepository.findById(supplierId).orElse(null);
        Warehouse warehouse = warehouseRepository.findById(warehouseId).orElse(null);
        if (orderNumber == null || orderNumber.isBlank() || supplier == null || warehouse == null
                || totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "Geçerli sipariş bilgileri giriniz.");
            return "redirect:/purchase-orders";
        }
        purchaseOrderRepository.save(new PurchaseOrder(
                orderNumber.trim(), supplier, warehouse, status, totalAmount, LocalDateTime.now()));
        auditLogService.log("CREATE", "PurchaseOrder", "Satın alma siparişi oluşturuldu: " + orderNumber.trim());
        redirectAttributes.addFlashAttribute("successMessage", "Satın alma siparişi oluşturuldu.");
        return "redirect:/purchase-orders";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/purchase-orders/{id}/approve")
    public String approvePurchaseOrder(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        PurchaseOrder po = purchaseOrderRepository.findById(id).orElse(null);
        if (po == null || po.getStatus() != PurchaseOrderStatus.PENDING) {
            redirectAttributes.addFlashAttribute("errorMessage", "Yalnızca PENDING durumundaki siparişler onaylanabilir.");
            return "redirect:/purchase-orders";
        }
        po.setStatus(PurchaseOrderStatus.APPROVED);
        purchaseOrderRepository.save(po);
        auditLogService.log("APPROVE", "PurchaseOrder", "Satın alma siparişi onaylandı: " + po.getOrderNumber());
        redirectAttributes.addFlashAttribute("successMessage", "Satın alma siparişi onaylandı (APPROVED).");
        return "redirect:/purchase-orders";
    }

    @PreAuthorize("hasRole('STAFF')")
    @PostMapping("/purchase-orders/{id}/receive")
    @Transactional
    public String receivePurchaseOrder(
            @PathVariable Long id,
            @RequestParam(defaultValue = "10") int quantity,
            RedirectAttributes redirectAttributes) {
        PurchaseOrder po = purchaseOrderRepository.findById(id).orElse(null);
        if (po == null || po.getStatus() != PurchaseOrderStatus.APPROVED) {
            redirectAttributes.addFlashAttribute("errorMessage", "Yalnızca APPROVED durumundaki siparişler teslim alınabilir.");
            return "redirect:/movements";
        }
        Product product = productRepository.findAll().stream().findFirst().orElse(null);
        if (product == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Stok girişi için sistemde tanımlı ürün bulunamadı.");
            return "redirect:/movements";
        }
        try {
            stockService.stockIn(po.getWarehouse().getId(), product.getId(), quantity);
            po.setStatus(PurchaseOrderStatus.RECEIVED);
            purchaseOrderRepository.save(po);
            auditLogService.log("RECEIVE", "PurchaseOrder", "Mal kabul yapıldı: " + po.getOrderNumber());
            redirectAttributes.addFlashAttribute("successMessage", "Sipariş teslim alındı ve depoya IN stok hareketi işlendi.");
        } catch (IllegalArgumentException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/movements";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/purchase-orders/delete/{id}")
    public String deletePurchaseOrder(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        purchaseOrderRepository.deleteById(id);
        auditLogService.log("DELETE", "PurchaseOrder", "Satın alma siparişi silindi ID: " + id);
        redirectAttributes.addFlashAttribute("successMessage", "Satın alma siparişi silindi.");
        return "redirect:/purchase-orders";
    }

    @GetMapping("/sales-orders")
    public String salesOrders(Model model) {
        model.addAttribute("salesOrders", salesOrderRepository.findAllByOrderByCreatedAtDesc());
        model.addAttribute("customers", customerRepository.findAll());
        model.addAttribute("warehouses", warehouseRepository.findAll());
        model.addAttribute("statuses", SalesOrderStatus.values());
        return "sales-orders";
    }

    @PostMapping("/sales-orders")
    public String addSalesOrder(
            @RequestParam String orderNumber,
            @RequestParam Long customerId,
            @RequestParam Long warehouseId,
            @RequestParam SalesOrderStatus status,
            @RequestParam BigDecimal totalAmount,
            RedirectAttributes redirectAttributes) {
        Customer customer = customerRepository.findById(customerId).orElse(null);
        Warehouse warehouse = warehouseRepository.findById(warehouseId).orElse(null);
        if (orderNumber == null || orderNumber.isBlank() || customer == null || warehouse == null
                || totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "Geçerli satış siparişi bilgileri giriniz.");
            return "redirect:/sales-orders";
        }
        salesOrderRepository.save(new SalesOrder(
                orderNumber.trim(), customer, warehouse, status, totalAmount, LocalDateTime.now()));
        auditLogService.log("CREATE", "SalesOrder", "Satış siparişi oluşturuldu: " + orderNumber.trim());
        redirectAttributes.addFlashAttribute("successMessage", "Satış siparişi oluşturuldu.");
        return "redirect:/sales-orders";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/sales-orders/{id}/approve")
    public String approveSalesOrder(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        SalesOrder so = salesOrderRepository.findById(id).orElse(null);
        if (so == null || so.getStatus() != SalesOrderStatus.DRAFT) {
            redirectAttributes.addFlashAttribute("errorMessage", "Yalnızca DRAFT durumundaki satış siparişleri onaylanabilir.");
            return "redirect:/sales-orders";
        }
        so.setStatus(SalesOrderStatus.CONFIRMED);
        salesOrderRepository.save(so);
        auditLogService.log("APPROVE", "SalesOrder", "Satış siparişi onaylandı: " + so.getOrderNumber());
        redirectAttributes.addFlashAttribute("successMessage", "Satış siparişi onaylandı (CONFIRMED).");
        return "redirect:/sales-orders";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/sales-orders/delete/{id}")
    public String deleteSalesOrder(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            salesOrderRepository.deleteById(id);
            auditLogService.log("DELETE", "SalesOrder", "Satış siparişi silindi ID: " + id);
            redirectAttributes.addFlashAttribute("successMessage", "Satış siparişi silindi.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", "İlişkili sevkiyat kayıtları nedeniyle silinemedi.");
        }
        return "redirect:/sales-orders";
    }

    @GetMapping("/shipments")
    public String shipments(Model model) {
        model.addAttribute("shipments", shipmentRepository.findAllByOrderByShippedDateDesc());
        model.addAttribute("salesOrders",
                salesOrderRepository.findAllByOrderByCreatedAtDesc().stream()
                        .filter(so -> so.getStatus() == SalesOrderStatus.CONFIRMED)
                        .toList());
        model.addAttribute("statuses", ShipmentStatus.values());
        return "shipments";
    }

    @PostMapping("/shipments")
    public String addShipment(
            @RequestParam String trackingNumber,
            @RequestParam Long salesOrderId,
            @RequestParam String carrier,
            @RequestParam(required = false, defaultValue = "PREPARING") ShipmentStatus status,
            RedirectAttributes redirectAttributes) {
        SalesOrder salesOrder = salesOrderRepository.findById(salesOrderId).orElse(null);
        if (trackingNumber == null || trackingNumber.isBlank() || carrier == null || carrier.isBlank()
                || salesOrder == null || salesOrder.getStatus() != SalesOrderStatus.CONFIRMED) {
            redirectAttributes.addFlashAttribute("errorMessage", "Yalnızca CONFIRMED durumundaki satış siparişleri için sevkiyat oluşturulabilir.");
            return "redirect:/shipments";
        }
        shipmentRepository.save(new Shipment(
                trackingNumber.trim(), salesOrder, carrier.trim(), ShipmentStatus.PREPARING, LocalDateTime.now()));
        auditLogService.log("CREATE", "Shipment", "Sevkiyat oluşturuldu: " + trackingNumber.trim());
        redirectAttributes.addFlashAttribute("successMessage", "Sevkiyat kaydı oluşturuldu (PREPARING).");
        return "redirect:/shipments";
    }

    @PreAuthorize("hasRole('STAFF')")
    @PostMapping("/shipments/{id}/status")
    @Transactional(rollbackFor = {InsufficientStockException.class, IllegalArgumentException.class})
    public String advanceShipmentStatus(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") int quantity,
            RedirectAttributes redirectAttributes) {
        Shipment shipment = shipmentRepository.findById(id).orElse(null);
        if (shipment == null) {
            redirectAttributes.addFlashAttribute("errorMessage", "Sevkiyat bulunamadı.");
            return "redirect:/shipments";
        }
        if (shipment.getStatus() == ShipmentStatus.PREPARING) {
            shipment.setStatus(ShipmentStatus.IN_TRANSIT);
            shipmentRepository.save(shipment);
            auditLogService.log("SHIP", "Shipment", "Kargoya verildi: " + shipment.getTrackingNumber());
            redirectAttributes.addFlashAttribute("successMessage", "Sevkiyat kargoya verildi (IN_TRANSIT).");
            return "redirect:/shipments";
        }
        if (shipment.getStatus() == ShipmentStatus.IN_TRANSIT) {
            SalesOrder salesOrder = shipment.getSalesOrder();
            Product product = productRepository.findAll().stream().findFirst().orElse(null);
            if (product == null) {
                redirectAttributes.addFlashAttribute("errorMessage", "Stok çıkışı için sistemde tanımlı ürün bulunamadı.");
                return "redirect:/shipments";
            }
            try {
                stockService.removeStock(salesOrder.getWarehouse().getId(), product.getId(), quantity);
                shipment.setStatus(ShipmentStatus.DELIVERED);
                salesOrder.setStatus(SalesOrderStatus.SHIPPED);
                shipmentRepository.save(shipment);
                salesOrderRepository.save(salesOrder);
                auditLogService.log("DELIVER", "Shipment", "Teslim edildi ve stok düşüldü: " + shipment.getTrackingNumber());
                redirectAttributes.addFlashAttribute("successMessage", "Sevkiyat teslim edildi (DELIVERED), sipariş SHIPPED oldu ve stok düşüldü.");
            } catch (InsufficientStockException | IllegalArgumentException ex) {
                redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            }
            return "redirect:/shipments";
        }
        redirectAttributes.addFlashAttribute("errorMessage", "Teslim edilmiş sevkiyatın durumu değiştirilemez.");
        return "redirect:/shipments";
    }

    @PreAuthorize("denyAll()")
    @PostMapping("/shipments/delete/{id}")
    public String deleteShipment(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        shipmentRepository.deleteById(id);
        auditLogService.log("DELETE", "Shipment", "Sevkiyat silindi ID: " + id);
        redirectAttributes.addFlashAttribute("successMessage", "Sevkiyat silindi.");
        return "redirect:/shipments";
    }

    @GetMapping("/audits")
    public String audits(Model model) {
        model.addAttribute("audits", stockAuditRepository.findAllByOrderByAuditDateDesc());
        model.addAttribute("warehouses", warehouseRepository.findAll());
        model.addAttribute("statuses", AuditStatus.values());
        return "audits";
    }

    @PostMapping("/audits")
    public String addAudit(
            @RequestParam String auditCode,
            @RequestParam Long warehouseId,
            @RequestParam String auditorName,
            @RequestParam Integer discrepancyCount,
            @RequestParam AuditStatus status,
            RedirectAttributes redirectAttributes) {
        Warehouse warehouse = warehouseRepository.findById(warehouseId).orElse(null);
        if (auditCode == null || auditCode.isBlank() || auditorName == null || auditorName.isBlank()
                || warehouse == null || discrepancyCount == null || discrepancyCount < 0) {
            redirectAttributes.addFlashAttribute("errorMessage", "Geçerli sayım/denetim bilgileri giriniz.");
            return "redirect:/audits";
        }
        stockAuditRepository.save(new StockAudit(
                auditCode.trim(), warehouse, auditorName.trim(), discrepancyCount, status, LocalDateTime.now()));
        auditLogService.log("CREATE", "StockAudit", "Depo sayımı kaydedildi: " + auditCode.trim());
        redirectAttributes.addFlashAttribute("successMessage", "Depo sayım kaydı eklendi.");
        return "redirect:/audits";
    }

    @PreAuthorize("hasRole('MANAGER')")
    @PostMapping("/audits/delete/{id}")
    public String deleteAudit(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        stockAuditRepository.deleteById(id);
        auditLogService.log("DELETE", "StockAudit", "Sayım kaydı silindi ID: " + id);
        redirectAttributes.addFlashAttribute("successMessage", "Sayım kaydı silindi.");
        return "redirect:/audits";
    }
}
