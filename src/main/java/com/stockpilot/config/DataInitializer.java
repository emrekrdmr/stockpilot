package com.stockpilot.config;

import com.stockpilot.model.AppUser;
import com.stockpilot.model.AuditLog;
import com.stockpilot.model.AuditStatus;
import com.stockpilot.model.Brand;
import com.stockpilot.model.Category;
import com.stockpilot.model.Customer;
import com.stockpilot.model.Product;
import com.stockpilot.model.PurchaseOrder;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.model.Role;
import com.stockpilot.model.SalesOrder;
import com.stockpilot.model.SalesOrderStatus;
import com.stockpilot.model.Shelf;
import com.stockpilot.model.Shipment;
import com.stockpilot.model.ShipmentStatus;
import com.stockpilot.model.StockAudit;
import com.stockpilot.model.Supplier;
import com.stockpilot.model.Warehouse;
import com.stockpilot.repository.AppUserRepository;
import com.stockpilot.repository.AuditLogRepository;
import com.stockpilot.repository.BrandRepository;
import com.stockpilot.repository.CategoryRepository;
import com.stockpilot.repository.CustomerRepository;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.PurchaseOrderRepository;
import com.stockpilot.repository.SalesOrderRepository;
import com.stockpilot.repository.ShelfRepository;
import com.stockpilot.repository.ShipmentRepository;
import com.stockpilot.repository.StockAuditRepository;
import com.stockpilot.repository.SupplierRepository;
import com.stockpilot.repository.WarehouseRepository;
import com.stockpilot.service.StockService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DataInitializer implements CommandLineRunner {

    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final StockService stockService;
    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final CategoryRepository categoryRepository;
    private final BrandRepository brandRepository;
    private final SupplierRepository supplierRepository;
    private final CustomerRepository customerRepository;
    private final ShelfRepository shelfRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final ShipmentRepository shipmentRepository;
    private final StockAuditRepository stockAuditRepository;
    private final AuditLogRepository auditLogRepository;

    public DataInitializer(
            WarehouseRepository warehouseRepository,
            ProductRepository productRepository,
            StockService stockService,
            AppUserRepository appUserRepository,
            PasswordEncoder passwordEncoder,
            CategoryRepository categoryRepository,
            BrandRepository brandRepository,
            SupplierRepository supplierRepository,
            CustomerRepository customerRepository,
            ShelfRepository shelfRepository,
            PurchaseOrderRepository purchaseOrderRepository,
            SalesOrderRepository salesOrderRepository,
            ShipmentRepository shipmentRepository,
            StockAuditRepository stockAuditRepository,
            AuditLogRepository auditLogRepository) {
        this.warehouseRepository = warehouseRepository;
        this.productRepository = productRepository;
        this.stockService = stockService;
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.categoryRepository = categoryRepository;
        this.brandRepository = brandRepository;
        this.supplierRepository = supplierRepository;
        this.customerRepository = customerRepository;
        this.shelfRepository = shelfRepository;
        this.purchaseOrderRepository = purchaseOrderRepository;
        this.salesOrderRepository = salesOrderRepository;
        this.shipmentRepository = shipmentRepository;
        this.stockAuditRepository = stockAuditRepository;
        this.auditLogRepository = auditLogRepository;
    }

    @Override
    public void run(String... args) {
        if (appUserRepository.count() == 0) {
            appUserRepository.save(new AppUser("admin", passwordEncoder.encode("admin123"), "Sistem Yöneticisi", Role.ADMIN, true));
            appUserRepository.save(new AppUser("manager", passwordEncoder.encode("manager123"), "Depo Müdürü", Role.MANAGER, true));
            appUserRepository.save(new AppUser("staff", passwordEncoder.encode("staff123"), "Depo Personeli", Role.STAFF, true));
        }

        Warehouse merkezDepo;
        Warehouse subeDepo;
        if (warehouseRepository.count() == 0 && productRepository.count() == 0) {
            merkezDepo = stockService.addWarehouse("Merkez Depo", "İstanbul");
            subeDepo = stockService.addWarehouse("Şube Depo", "Ankara");

            Product barkodOkuyucu = stockService.addProduct(
                    "SP-1001",
                    "Kablosuz Barkod Okuyucu",
                    new BigDecimal("2450.00")
            );
            Product etiketYazici = stockService.addProduct(
                    "SP-1002",
                    "Termal Etiket Yazıcı",
                    new BigDecimal("5800.00")
            );

            stockService.stockIn(merkezDepo.getId(), barkodOkuyucu.getId(), 50);
            stockService.stockIn(merkezDepo.getId(), etiketYazici.getId(), 20);
            stockService.stockIn(subeDepo.getId(), barkodOkuyucu.getId(), 10);
        } else {
            var warehouses = warehouseRepository.findAll();
            merkezDepo = warehouses.getFirst();
            subeDepo = warehouses.size() > 1 ? warehouses.get(1) : merkezDepo;
        }

        if (categoryRepository.count() == 0) {
            categoryRepository.save(new Category("Barkod & Otomasyon", "El terminalleri ve barkod okuyucular"));
            categoryRepository.save(new Category("Yazıcı & Etiket", "Termal ve endüstriyel etiket yazıcıları"));
            categoryRepository.save(new Category("Ağ & Donanım", "Depo içi kablosuz ağ ekipmanları"));
        }

        if (brandRepository.count() == 0) {
            brandRepository.save(new Brand("Zebra", "ABD"));
            brandRepository.save(new Brand("Honeywell", "ABD"));
            brandRepository.save(new Brand("Argox", "Tayvan"));
        }

        Supplier s1;
        Supplier s2;
        if (supplierRepository.count() == 0) {
            s1 = supplierRepository.save(new Supplier("Anadolu Teknoloji A.Ş.", "satis@anadolutek.com", "0212 555 1010", "İstanbul"));
            s2 = supplierRepository.save(new Supplier("Marmara Otomasyon Ltd.", "info@marmaraoto.com", "0216 444 2020", "Kocaeli"));
        } else {
            var suppliers = supplierRepository.findAll();
            s1 = suppliers.getFirst();
            s2 = suppliers.size() > 1 ? suppliers.get(1) : s1;
        }

        Customer c1;
        Customer c2;
        if (customerRepository.count() == 0) {
            c1 = customerRepository.save(new Customer("Ege Lojistik A.Ş.", "tedarik@egelojistik.com", "0232 333 4040", "İzmir"));
            c2 = customerRepository.save(new Customer("Başkent Dağıtım Ltd.", "siparis@baskentdagitim.com", "0312 222 5050", "Ankara"));
        } else {
            var customers = customerRepository.findAll();
            c1 = customers.getFirst();
            c2 = customers.size() > 1 ? customers.get(1) : c1;
        }

        if (shelfRepository.count() == 0) {
            shelfRepository.save(new Shelf("A-01-01", "A Blok", 200, merkezDepo));
            shelfRepository.save(new Shelf("A-01-02", "A Blok", 150, merkezDepo));
            shelfRepository.save(new Shelf("B-02-01", "B Blok", 120, subeDepo));
        }

        if (purchaseOrderRepository.count() == 0) {
            purchaseOrderRepository.save(new PurchaseOrder(
                    "PO-2026-001", s1, merkezDepo, PurchaseOrderStatus.APPROVED, new BigDecimal("49000.00"), LocalDateTime.now().minusDays(2)));
            purchaseOrderRepository.save(new PurchaseOrder(
                    "PO-2026-002", s2, subeDepo, PurchaseOrderStatus.PENDING, new BigDecimal("29000.00"), LocalDateTime.now().minusDays(1)));
        }

        SalesOrder so1;
        SalesOrder so2;
        if (salesOrderRepository.count() == 0) {
            so1 = salesOrderRepository.save(new SalesOrder(
                    "SO-2026-001", c1, merkezDepo, SalesOrderStatus.SHIPPED, new BigDecimal("24500.00"), LocalDateTime.now().minusDays(2)));
            so2 = salesOrderRepository.save(new SalesOrder(
                    "SO-2026-002", c2, subeDepo, SalesOrderStatus.CONFIRMED, new BigDecimal("11600.00"), LocalDateTime.now().minusHours(6)));
        } else {
            var salesOrders = salesOrderRepository.findAll();
            so1 = salesOrders.getFirst();
            so2 = salesOrders.size() > 1 ? salesOrders.get(1) : so1;
        }

        if (shipmentRepository.count() == 0) {
            shipmentRepository.save(new Shipment(
                    "TRK-990011", so1, "Yurtiçi Kargo", ShipmentStatus.IN_TRANSIT, LocalDateTime.now().minusDays(1)));
            shipmentRepository.save(new Shipment(
                    "TRK-990012", so2, "Aras Kargo", ShipmentStatus.PREPARING, LocalDateTime.now()));
        }

        if (stockAuditRepository.count() == 0) {
            stockAuditRepository.save(new StockAudit(
                    "AUD-2026-01", merkezDepo, "Depo Müdürü", 0, AuditStatus.COMPLETED, LocalDateTime.now().minusDays(3)));
            stockAuditRepository.save(new StockAudit(
                    "AUD-2026-02", subeDepo, "Depo Personeli", 1, AuditStatus.OPEN, LocalDateTime.now()));
        }

        if (auditLogRepository.count() == 0) {
            auditLogRepository.save(new AuditLog(
                    "admin", "SYSTEM_INIT", "DataInitializer", "Başlangıç verileri ve roller oluşturuldu.", LocalDateTime.now().minusMinutes(5)));
            auditLogRepository.save(new AuditLog(
                    "manager", "STOCK_AUDIT", "StockAudit", "Merkez Depo sayımı tamamlandı.", LocalDateTime.now().minusMinutes(2)));
        }
    }
}
