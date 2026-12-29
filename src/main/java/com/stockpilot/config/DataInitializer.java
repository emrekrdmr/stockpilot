package com.stockpilot.config;

import com.stockpilot.dto.OrderItemRequest;
import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.MovementType;
import com.stockpilot.entity.enums.RoleName;
import com.stockpilot.entity.enums.ZoneType;
import com.stockpilot.repository.RoleRepository;
import com.stockpilot.repository.ShipmentRepository;
import com.stockpilot.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final Environment environment;
    private final RoleRepository roleRepository;
    private final ShipmentRepository shipmentRepository;
    private final UserService userService;
    private final MasterDataService masterDataService;
    private final StockService stockService;
    private final PurchaseOrderService purchaseOrderService;
    private final SalesOrderService salesOrderService;
    private final ShipmentService shipmentService;
    private final AuditLogService auditLogService;

    @Override
    @Transactional
    public void run(String... args) {
        if (roleRepository.count() > 0) {
            return;
        }

        // 1. Roles
        saveRole(RoleName.ADMIN, "Sistem yöneticisi - tam yetki");
        saveRole(RoleName.MANAGER, "Depo ve operasyon yöneticisi");
        saveRole(RoleName.STAFF, "Depo ve sevkiyat personeli");

        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (isProd) {
            String prodAdminPassword = System.getenv("STOCKPILOT_ADMIN_PASSWORD");
            if (prodAdminPassword == null || prodAdminPassword.isBlank()) {
                throw new IllegalStateException("Production profilinde STOCKPILOT_ADMIN_PASSWORD ortam değişkeni zorunludur.");
            }
            userService.createUser("admin", prodAdminPassword, "Sistem Yöneticisi",
                    "admin@stockpilot.com", RoleName.ADMIN, "SYSTEM");
            auditLogService.log("SYSTEM", "PROD_INIT", "DataInitializer", null,
                    "Production ortamı başlangıç rolleri ve admin hesabı oluşturuldu.");
            return;
        }

        // 2. Users (dev/default/test profile)
        String adminPass = resolvePassword("STOCKPILOT_ADMIN_PASSWORD", "admin123");
        String managerPass = resolvePassword("STOCKPILOT_MANAGER_PASSWORD", "manager123");
        String staffPass = resolvePassword("STOCKPILOT_STAFF_PASSWORD", "staff123");

        userService.createUser("admin", adminPass, "Ahmet Yılmaz", "admin@stockpilot.com", RoleName.ADMIN, "SYSTEM");
        userService.createUser("manager", managerPass, "Elif Demir", "manager@stockpilot.com", RoleName.MANAGER, "admin");
        userService.createUser("staff", staffPass, "Mehmet Kaya", "staff@stockpilot.com", RoleName.STAFF, "admin");
        userService.createUser("staff2", staffPass, "Zeynep Arslan", "staff2@stockpilot.com", RoleName.STAFF, "admin");

        // 3. Warehouses (3)
        Warehouse whIst = masterDataService.saveWarehouse(null, "WH-IST", "İstanbul Ana Depo", "İstanbul",
                "Tuzla Lojistik Üssü No:12", 5000, "admin");
        Warehouse whAnk = masterDataService.saveWarehouse(null, "WH-ANK", "Ankara Bölge Deposu", "Ankara",
                "Sincan OSB 4. Cadde", 3000, "admin");
        Warehouse whIzm = masterDataService.saveWarehouse(null, "WH-IZM", "İzmir Ege Deposu", "İzmir",
                "Kemalpaşa Lojistik Merkezi", 2500, "admin");

        // 4. Storage Zones (6)
        StorageZone istCold = masterDataService.saveZone(null, whIst.getId(), "IST-COLD-A1", ZoneType.COLD, "admin");
        StorageZone istDry = masterDataService.saveZone(null, whIst.getId(), "IST-DRY-B1", ZoneType.DRY, "admin");
        StorageZone istHaz = masterDataService.saveZone(null, whIst.getId(), "IST-HAZ-C1", ZoneType.HAZMAT, "admin");
        StorageZone ankGen = masterDataService.saveZone(null, whAnk.getId(), "ANK-GEN-A1", ZoneType.GENERAL, "admin");
        StorageZone ankDry = masterDataService.saveZone(null, whAnk.getId(), "ANK-DRY-B1", ZoneType.DRY, "admin");
        StorageZone izmGen = masterDataService.saveZone(null, whIzm.getId(), "IZM-GEN-A1", ZoneType.GENERAL, "admin");

        // 5. Categories (4)
        Category catElec = masterDataService.saveCategory(null, "ELEC", "Elektronik & Sensör", "Endüstriyel elektronik bileşenler", "admin");
        Category catChem = masterDataService.saveCategory(null, "CHEM", "Kimyasal & Soğutucu", "Özel saklama gerektiren ürünler", "admin");
        Category catPack = masterDataService.saveCategory(null, "PACK", "Ambalaj & Sarf", "Koli, palet ve paketleme malzemeleri", "admin");
        Category catFood = masterDataService.saveCategory(null, "FOOD", "Soğuk Zincir Gıda", "Soğuk depolama gerektiren ürünler", "admin");

        // 6. Units of Measure (4)
        UnitOfMeasure uAdet = masterDataService.saveUnit(null, "ADET", "Adet", "admin");
        UnitOfMeasure uKg = masterDataService.saveUnit(null, "KG", "Kilogram", "admin");
        UnitOfMeasure uLt = masterDataService.saveUnit(null, "LT", "Litre", "admin");
        UnitOfMeasure uKutu = masterDataService.saveUnit(null, "KUTU", "Kutu", "admin");

        // 7. Products (10 - some intentionally at/below minStockLevel)
        Product p1 = masterDataService.saveProduct(null, "SKU-1001", "Endüstriyel Barkod Okuyucu", catElec.getId(), uAdet.getId(),
                new BigDecimal("1250.00"), new BigDecimal("1850.00"), 15, "admin");
        Product p2 = masterDataService.saveProduct(null, "SKU-1002", "RFID Akıllı Etiket Paketi", catElec.getId(), uKutu.getId(),
                new BigDecimal("450.00"), new BigDecimal("720.00"), 20, "admin");
        Product p3 = masterDataService.saveProduct(null, "SKU-1003", "Soğutucu Gaz R410A", catChem.getId(), uLt.getId(),
                new BigDecimal("320.00"), new BigDecimal("510.00"), 25, "admin");
        Product p4 = masterDataService.saveProduct(null, "SKU-1004", "Ağır Hizmet Streç Film", catPack.getId(), uAdet.getId(),
                new BigDecimal("140.00"), new BigDecimal("220.00"), 30, "admin");
        Product p5 = masterDataService.saveProduct(null, "SKU-1005", "Çift Oluklu Koli 60x40", catPack.getId(), uAdet.getId(),
                new BigDecimal("28.00"), new BigDecimal("48.00"), 100, "admin");
        Product p6 = masterDataService.saveProduct(null, "SKU-1006", "Dondurulmuş Somon Fileto", catFood.getId(), uKg.getId(),
                new BigDecimal("380.00"), new BigDecimal("560.00"), 40, "admin");
        Product p7 = masterDataService.saveProduct(null, "SKU-1007", "Termal Yazıcı Rulo 80mm", catPack.getId(), uKutu.getId(),
                new BigDecimal("190.00"), new BigDecimal("310.00"), 20, "admin");
        Product p8 = masterDataService.saveProduct(null, "SKU-1008", "IoT Sıcaklık Sensörü", catElec.getId(), uAdet.getId(),
                new BigDecimal("890.00"), new BigDecimal("1350.00"), 10, "admin");
        Product p9 = masterDataService.saveProduct(null, "SKU-1009", "Endüstriyel Çözücü Solvent", catChem.getId(), uLt.getId(),
                new BigDecimal("210.00"), new BigDecimal("340.00"), 30, "admin");
        Product p10 = masterDataService.saveProduct(null, "SKU-1010", "Probiyotik Yoğurt Bazı", catFood.getId(), uKg.getId(),
                new BigDecimal("160.00"), new BigDecimal("260.00"), 35, "admin");

        // 8 & 9. Initial Stock Balances & Movements
        stockService.recordManualMovement(p1.getId(), whIst.getId(), istDry.getId(), MovementType.IN, 80, "Açılış stoğu", "manager");
        stockService.recordManualMovement(p2.getId(), whIst.getId(), istDry.getId(), MovementType.IN, 15, "Açılış stoğu (kritik)", "manager");
        stockService.recordManualMovement(p3.getId(), whIst.getId(), istHaz.getId(), MovementType.IN, 60, "Açılış stoğu", "manager");
        stockService.recordManualMovement(p4.getId(), whAnk.getId(), ankDry.getId(), MovementType.IN, 25, "Açılış stoğu (kritik)", "manager");
        stockService.recordManualMovement(p5.getId(), whIst.getId(), istDry.getId(), MovementType.IN, 350, "Açılış stoğu", "manager");
        stockService.recordManualMovement(p6.getId(), whIst.getId(), istCold.getId(), MovementType.IN, 120, "Açılış stoğu", "manager");
        stockService.recordManualMovement(p7.getId(), whAnk.getId(), ankGen.getId(), MovementType.IN, 55, "Açılış stoğu", "manager");
        stockService.recordManualMovement(p8.getId(), whIzm.getId(), izmGen.getId(), MovementType.IN, 8, "Açılış stoğu (kritik)", "manager");
        stockService.recordManualMovement(p9.getId(), whIst.getId(), istHaz.getId(), MovementType.IN, 20, "Açılış stoğu (kritik)", "manager");
        stockService.recordManualMovement(p10.getId(), whIst.getId(), istCold.getId(), MovementType.IN, 90, "Açılış stoğu", "manager");

        // Transfer example
        stockService.transferStock(p1.getId(), whIst.getId(), istDry.getId(), whAnk.getId(), ankGen.getId(),
                20, "Ankara şube stok takviyesi", "manager");

        // 10. Suppliers (3)
        Supplier sup1 = masterDataService.saveSupplier(null, "1112223330", "TeknoSensör A.Ş.", "Murat Aydın",
                "0212 555 1010", "satis@teknosensor.com", "admin");
        Supplier sup2 = masterDataService.saveSupplier(null, "2223334440", "Anadolu Kimya Ltd.", "Selin Çelik",
                "0216 444 2020", "siparis@anadolukimya.com", "admin");
        Supplier sup3 = masterDataService.saveSupplier(null, "3334445550", "Ege Ambalaj ve Gıda", "Kemal Öz",
                "0232 333 3030", "info@egeambalaj.com", "admin");

        // 11. Customers (3)
        Customer cus1 = masterDataService.saveCustomer(null, "4445556660", "Marmara Lojistik Marketleri", "Deniz Koç",
                "0212 777 4040", "tedarik@marmaralojistik.com", "İstanbul", "admin");
        Customer cus2 = masterDataService.saveCustomer(null, "5556667770", "Başkent Süpermarket Zinciri", "Burak Şahin",
                "0312 888 5050", "satin@baskentmarket.com", "Ankara", "admin");
        Customer cus3 = masterDataService.saveCustomer(null, "6667778880", "İzmir Soğuk Zincir Dağıtım", "Ayşe Güneş",
                "0232 999 6060", "lojistik@izmirsoguk.com", "İzmir", "admin");

        // 12 & 13. Purchase Orders (RECEIVED, APPROVED, DRAFT)
        PurchaseOrder poReceived = purchaseOrderService.createPurchaseOrder(
                sup1.getId(), whIst.getId(),
                List.of(new OrderItemRequest(p1.getId(), istDry.getId(), 25, new BigDecimal("1250.00"))),
                "staff");
        purchaseOrderService.approvePurchaseOrder(poReceived.getId(), "manager");
        purchaseOrderService.receivePurchaseOrder(poReceived.getId(), "staff");

        PurchaseOrder poApproved = purchaseOrderService.createPurchaseOrder(
                sup2.getId(), whIst.getId(),
                List.of(new OrderItemRequest(p9.getId(), istHaz.getId(), 40, new BigDecimal("210.00"))),
                "staff");
        purchaseOrderService.approvePurchaseOrder(poApproved.getId(), "manager");

        purchaseOrderService.createPurchaseOrder(
                sup3.getId(), whAnk.getId(),
                List.of(new OrderItemRequest(p4.getId(), ankDry.getId(), 50, new BigDecimal("140.00"))),
                "staff");

        // 14, 15, 16. Sales Orders + Shipments (DELIVERED, IN_TRANSIT, PREPARING)
        SalesOrder soDelivered = salesOrderService.createSalesOrder(
                cus1.getId(), whIst.getId(),
                List.of(new OrderItemRequest(p5.getId(), istDry.getId(), 50, new BigDecimal("48.00"))),
                "staff");
        salesOrderService.approveSalesOrder(soDelivered.getId(), "manager");
        Shipment shpDelivered = shipmentRepository.findBySalesOrderId(soDelivered.getId()).orElseThrow();
        shipmentService.shipOrder(shpDelivered.getId(), "Yurtiçi Kargo", "YK-900112233", "staff");
        shipmentService.deliverShipment(shpDelivered.getId(), "staff");

        SalesOrder soInTransit = salesOrderService.createSalesOrder(
                cus2.getId(), whIst.getId(),
                List.of(new OrderItemRequest(p6.getId(), istCold.getId(), 20, new BigDecimal("560.00"))),
                "staff");
        salesOrderService.approveSalesOrder(soInTransit.getId(), "manager");
        Shipment shpInTransit = shipmentRepository.findBySalesOrderId(soInTransit.getId()).orElseThrow();
        shipmentService.shipOrder(shpInTransit.getId(), "Aras Soğuk Lojistik", "AR-77889900", "staff");

        SalesOrder soPreparing = salesOrderService.createSalesOrder(
                cus3.getId(), whAnk.getId(),
                List.of(new OrderItemRequest(p7.getId(), ankGen.getId(), 10, new BigDecimal("310.00"))),
                "staff");
        salesOrderService.approveSalesOrder(soPreparing.getId(), "manager");

        // 17. System Initialization Audit Log
        auditLogService.log("SYSTEM", "SYSTEM_INIT", "DataInitializer", null,
                "StockPilot başlangıç verileri 17 tabloya başarıyla yüklendi.");
    }

    private Role saveRole(RoleName name, String description) {
        Role role = new Role();
        role.setName(name);
        role.setDescription(description);
        return roleRepository.save(role);
    }

    private String resolvePassword(String envVar, String defaultPassword) {
        String envValue = System.getenv(envVar);
        return (envValue != null && !envValue.isBlank()) ? envValue : defaultPassword;
    }
}
