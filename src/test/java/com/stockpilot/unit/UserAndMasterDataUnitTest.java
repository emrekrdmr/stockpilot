package com.stockpilot.unit;

import com.stockpilot.entity.Category;
import com.stockpilot.entity.Customer;
import com.stockpilot.entity.Product;
import com.stockpilot.entity.Role;
import com.stockpilot.entity.StockBalance;
import com.stockpilot.entity.Supplier;
import com.stockpilot.entity.UnitOfMeasure;
import com.stockpilot.entity.User;
import com.stockpilot.entity.Warehouse;
import com.stockpilot.entity.enums.PurchaseOrderStatus;
import com.stockpilot.entity.enums.RoleName;
import com.stockpilot.entity.enums.SalesOrderStatus;
import com.stockpilot.entity.enums.ShipmentStatus;
import com.stockpilot.entity.enums.ZoneType;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import com.stockpilot.service.AuditLogService;
import com.stockpilot.service.MasterDataService;
import com.stockpilot.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserAndMasterDataUnitTest {

    @Mock private UserRepository userRepository;
    @Mock private RoleRepository roleRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private AuditLogService auditLogService;

    @Mock private WarehouseRepository warehouseRepository;
    @Mock private StorageZoneRepository storageZoneRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private UnitOfMeasureRepository unitOfMeasureRepository;
    @Mock private ProductRepository productRepository;
    @Mock private SupplierRepository supplierRepository;
    @Mock private CustomerRepository customerRepository;
    @Mock private StockBalanceRepository stockBalanceRepository;
    @Mock private StockMovementRepository stockMovementRepository;
    @Mock private PurchaseOrderRepository purchaseOrderRepository;
    @Mock private SalesOrderRepository salesOrderRepository;
    @Mock private ShipmentRepository shipmentRepository;

    @InjectMocks
    private UserService userService;

    @InjectMocks
    private MasterDataService masterDataService;

    @Test
    void createUser_encodesPasswordAndLogsAudit() {
        Role role = new Role();
        role.setName(RoleName.STAFF);

        when(userRepository.existsByUsername("yeni")).thenReturn(false);
        when(userRepository.existsByEmail("yeni@stockpilot.com")).thenReturn(false);
        when(roleRepository.findByName(RoleName.STAFF)).thenReturn(Optional.of(role));
        when(passwordEncoder.encode("sifre123")).thenReturn("$2a$10$hashedValue");
        when(userRepository.save(any(User.class))).thenAnswer(i -> {
            User u = i.getArgument(0);
            u.setId(5L);
            return u;
        });

        User created = userService.createUser("yeni", "sifre123", "Yeni Personel", "yeni@stockpilot.com", RoleName.STAFF, "admin");

        assertThat(created.getPasswordHash()).isEqualTo("$2a$10$hashedValue");
        assertThat(created.getPasswordHash()).isNotEqualTo("sifre123");
        verify(auditLogService).log(eq("admin"), eq("CREATE_USER"), eq("User"), eq(5L), anyString());
    }

    @Test
    void toggleActive_throwsWhenDeactivatingLastActiveAdmin() {
        Role adminRole = new Role();
        adminRole.setName(RoleName.ADMIN);

        User admin = new User();
        admin.setId(1L);
        admin.setUsername("admin");
        admin.setRole(adminRole);
        admin.setActive(true);

        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.countByRoleNameAndActiveTrue(RoleName.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> userService.toggleActive(1L, false, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("son aktif ADMIN");

        verify(userRepository, never()).save(any());
    }

    @Test
    void changeUserRole_throwsWhenDemotingLastActiveAdmin() {
        Role adminRole = new Role();
        adminRole.setName(RoleName.ADMIN);

        User admin = new User();
        admin.setId(1L);
        admin.setUsername("admin");
        admin.setRole(adminRole);
        admin.setActive(true);

        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.countByRoleNameAndActiveTrue(RoleName.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> userService.changeUserRole(1L, RoleName.MANAGER, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("son aktif ADMIN");
    }

    @Test
    void saveZone_throwsWhenWarehouseIsInactive() {
        Warehouse inactiveWh = new Warehouse();
        inactiveWh.setId(10L);
        inactiveWh.setName("Pasif Depo");
        inactiveWh.setActive(false);

        when(warehouseRepository.findById(10L)).thenReturn(Optional.of(inactiveWh));

        assertThatThrownBy(() -> masterDataService.saveZone(null, 10L, "Z-NEW", ZoneType.DRY, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Pasif depoya");

        verify(storageZoneRepository, never()).save(any());
    }

    @Test
    void saveZone_throwsWhenChangingWarehouseOfExistingZone() {
        Warehouse wh1 = new Warehouse();
        wh1.setId(1L);
        wh1.setActive(true);

        Warehouse wh2 = new Warehouse();
        wh2.setId(2L);
        wh2.setActive(true);

        com.stockpilot.entity.StorageZone existingZone = new com.stockpilot.entity.StorageZone();
        existingZone.setId(50L);
        existingZone.setWarehouse(wh1);
        existingZone.setZoneCode("Z-1");

        when(warehouseRepository.findById(2L)).thenReturn(Optional.of(wh2));
        when(storageZoneRepository.findById(50L)).thenReturn(Optional.of(existingZone));

        assertThatThrownBy(() -> masterDataService.saveZone(50L, 2L, "Z-1", ZoneType.DRY, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("depo değiştirilemez");

        verify(storageZoneRepository, never()).save(any());
    }

    @Test
    void toggleProductActive_updatesStatusAndWritesAuditLog() {
        com.stockpilot.entity.Product p = new com.stockpilot.entity.Product();
        p.setId(1L);
        p.setSku("SKU-99");
        p.setActive(true);

        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        when(stockBalanceRepository.findByProductId(1L)).thenReturn(List.of());
        when(productRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        com.stockpilot.entity.Product updated = masterDataService.toggleProductActive(1L, false, "admin");

        assertThat(updated.isActive()).isFalse();
        verify(auditLogService).log(eq("admin"), eq("DEACTIVATE_PRODUCT"), eq("Product"), eq(1L), anyString());
    }

    @Test
    void saveProduct_throwsWhenMinStockLevelIsNegative() {
        assertThatThrownBy(() -> masterDataService.saveProduct(
                null, "SKU-NEG", "Test", 1L, 1L,
                BigDecimal.TEN, BigDecimal.TEN, -1, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Minimum stok seviyesi");
    }

    @Test
    void saveWarehouse_throwsWhenNameIsBlankOrCapacityNegative() {
        assertThatThrownBy(() -> masterDataService.saveWarehouse(
                null, "WH-X", "   ", "İstanbul", "Adres", 100, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Depo adı");

        assertThatThrownBy(() -> masterDataService.saveWarehouse(
                null, "WH-X", "Depo X", "İstanbul", "Adres", -5, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("kapasitesi negatif");
    }

    @Test
    void saveCategory_throwsWhenNameIsBlank() {
        assertThatThrownBy(() -> masterDataService.saveCategory(null, "CAT-1", " ", "Açıklama", "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Kategori adı");
    }

    @Test
    void toggleProductActive_throwsWhenProductHasStock() {
        com.stockpilot.entity.Product p = new com.stockpilot.entity.Product();
        p.setId(1L);
        p.setSku("SKU-99");
        p.setActive(true);

        StockBalance balance = new StockBalance();
        balance.setQuantity(10);
        balance.setReservedQuantity(0);

        when(productRepository.findById(1L)).thenReturn(Optional.of(p));
        when(stockBalanceRepository.findByProductId(1L)).thenReturn(List.of(balance));

        assertThatThrownBy(() -> masterDataService.toggleProductActive(1L, false, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("stok veya rezervasyon");

        verify(productRepository, never()).save(any());
    }

    @Test
    void toggleWarehouseActive_throwsWhenWarehouseHasReservedStock() {
        Warehouse wh = new Warehouse();
        wh.setId(2L);
        wh.setCode("WH-2");
        wh.setActive(true);

        StockBalance balance = new StockBalance();
        balance.setQuantity(0);
        balance.setReservedQuantity(3);

        when(warehouseRepository.findById(2L)).thenReturn(Optional.of(wh));
        when(stockBalanceRepository.findByWarehouseId(2L)).thenReturn(List.of(balance));

        assertThatThrownBy(() -> masterDataService.toggleWarehouseActive(2L, false, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("stok veya rezervasyon");

        verify(warehouseRepository, never()).save(any());
    }

    @Test
    void UserBlankFieldTest() {
        assertThatThrownBy(() -> userService.createUser("  ", "sifre123", "Ad Soyad", "a@b.com", RoleName.STAFF, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Kullanıcı adı");

        assertThatThrownBy(() -> userService.createUser("user1", "sifre123", " ", "a@b.com", RoleName.STAFF, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Ad soyad");

        assertThatThrownBy(() -> userService.createUser("user1", "sifre123", "Ad Soyad", "gecersiz-mail", RoleName.STAFF, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("e-posta");

        assertThatThrownBy(() -> userService.createUser("user1", "12345", "Ad Soyad", "a@b.com", RoleName.STAFF, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("6 karakter");

        verify(userRepository, never()).save(any());
    }

    @Test
    void toggleProductActive_throwsWhenPendingPurchaseOrderExists() {
        com.stockpilot.entity.Product p = new com.stockpilot.entity.Product();
        p.setId(5L);
        p.setSku("SKU-PO");
        p.setActive(true);

        when(productRepository.findById(5L)).thenReturn(Optional.of(p));
        when(stockBalanceRepository.findByProductId(5L)).thenReturn(List.of());
        when(purchaseOrderRepository.existsByItemsProductIdAndStatusIn(
                5L, List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.APPROVED))).thenReturn(true);

        assertThatThrownBy(() -> masterDataService.toggleProductActive(5L, false, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Devam eden");

        verify(productRepository, never()).save(any());
    }

    @Test
    void toggleWarehouseActive_throwsWhenInTransitShipmentExists() {
        Warehouse wh = new Warehouse();
        wh.setId(8L);
        wh.setCode("WH-TR");
        wh.setActive(true);

        when(warehouseRepository.findById(8L)).thenReturn(Optional.of(wh));
        when(stockBalanceRepository.findByWarehouseId(8L)).thenReturn(List.of());
        when(shipmentRepository.existsBySalesOrderWarehouseIdAndStatusIn(
                8L, List.of(ShipmentStatus.PREPARING, ShipmentStatus.IN_TRANSIT))).thenReturn(true);

        assertThatThrownBy(() -> masterDataService.toggleWarehouseActive(8L, false, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Devam eden");

        verify(warehouseRepository, never()).save(any());
    }

    @Test
    void toggleSupplierActive_throwsWhenPendingPurchaseOrderExists() {
        Supplier supplier = new Supplier();
        supplier.setId(3L);
        supplier.setName("Tedarikçi X");
        supplier.setActive(true);

        when(supplierRepository.findById(3L)).thenReturn(Optional.of(supplier));
        when(purchaseOrderRepository.existsBySupplierIdAndStatusIn(
                3L, List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.APPROVED))).thenReturn(true);

        assertThatThrownBy(() -> masterDataService.toggleSupplierActive(3L, false, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Devam eden");

        verify(supplierRepository, never()).save(any());
    }

    @Test
    void toggleCustomerActive_throwsWhenPendingSalesOrderExists() {
        Customer customer = new Customer();
        customer.setId(4L);
        customer.setName("Müşteri Y");
        customer.setActive(true);

        when(customerRepository.findById(4L)).thenReturn(Optional.of(customer));
        when(salesOrderRepository.existsByCustomerIdAndStatusIn(
                4L, List.of(SalesOrderStatus.DRAFT, SalesOrderStatus.APPROVED))).thenReturn(true);

        assertThatThrownBy(() -> masterDataService.toggleCustomerActive(4L, false, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Devam eden");

        verify(customerRepository, never()).save(any());
    }

    @Test
    void saveProduct_throwsWhenChangingUnitOfProductWithStockOrMovementHistory() {
        Category cat = new Category();
        cat.setId(1L);
        UnitOfMeasure unitAdet = new UnitOfMeasure();
        unitAdet.setId(1L);
        UnitOfMeasure unitKg = new UnitOfMeasure();
        unitKg.setId(2L);

        Product existing = new Product();
        existing.setId(10L);
        existing.setSku("SKU-10");
        existing.setUnit(unitAdet);

        when(categoryRepository.findById(1L)).thenReturn(Optional.of(cat));
        when(unitOfMeasureRepository.findById(2L)).thenReturn(Optional.of(unitKg));
        when(productRepository.findById(10L)).thenReturn(Optional.of(existing));
        when(stockBalanceRepository.findByProductId(10L)).thenReturn(List.of(new StockBalance()));

        assertThatThrownBy(() -> masterDataService.saveProduct(
                10L, "SKU-10", "Ürün", 1L, 2L,
                BigDecimal.TEN, BigDecimal.TEN, 5, "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("ölçü birimi değiştirilemez");

        verify(productRepository, never()).save(any());
    }

    @Test
    void saveUnit_throwsWhenUnitIsUsedByProducts() {
        UnitOfMeasure existing = new UnitOfMeasure();
        existing.setId(3L);
        existing.setCode("ADET");
        existing.setName("Adet");

        when(unitOfMeasureRepository.findById(3L)).thenReturn(Optional.of(existing));
        when(productRepository.existsByUnitId(3L)).thenReturn(true);

        assertThatThrownBy(() -> masterDataService.saveUnit(3L, "KG", "Kilogram", "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("kullanıldığı için değiştirilemez");

        verify(unitOfMeasureRepository, never()).save(any());
    }
}
