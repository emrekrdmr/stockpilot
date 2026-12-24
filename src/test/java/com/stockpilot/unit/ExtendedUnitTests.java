package com.stockpilot.unit;

import com.stockpilot.model.AppUser;
import com.stockpilot.model.AuditLog;
import com.stockpilot.model.AuditStatus;
import com.stockpilot.model.Brand;
import com.stockpilot.model.Category;
import com.stockpilot.model.Customer;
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
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.StockMovementRepository;
import com.stockpilot.repository.StockRepository;
import com.stockpilot.repository.WarehouseRepository;
import com.stockpilot.security.CustomUserDetailsService;
import com.stockpilot.service.AuditLogService;
import com.stockpilot.service.StockService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExtendedUnitTests {

    @Mock
    private AuditLogRepository auditLogRepository;

    @Mock
    private AppUserRepository appUserRepository;

    @Mock
    private WarehouseRepository warehouseRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private StockRepository stockRepository;

    @Mock
    private StockMovementRepository stockMovementRepository;

    @InjectMocks
    private AuditLogService auditLogService;

    @InjectMocks
    private CustomUserDetailsService customUserDetailsService;

    @InjectMocks
    private StockService stockService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    // --- AuditLogService Tests ---

    @Test
    void auditLogUsesAuthenticatedUsernameWhenPresent() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("manager", "pass", java.util.List.of()));

        auditLogService.log("CREATE", "Supplier", "Yeni tedarikçi eklendi");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        AuditLog saved = captor.getValue();
        assertThat(saved.getUsername()).isEqualTo("manager");
        assertThat(saved.getAction()).isEqualTo("CREATE");
        assertThat(saved.getEntityName()).isEqualTo("Supplier");
        assertThat(saved.getDetails()).isEqualTo("Yeni tedarikçi eklendi");
        assertThat(saved.getTimestamp()).isNotNull();
    }

    @Test
    void auditLogDefaultsToSystemWhenUnauthenticated() {
        SecurityContextHolder.clearContext();

        auditLogService.log("INIT", "System", "Başlangıç");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());
        assertThat(captor.getValue().getUsername()).isEqualTo("system");
    }

    // --- CustomUserDetailsService Tests ---

    @Test
    void loadUserByUsernameReturnsAdminAuthority() {
        AppUser admin = new AppUser("admin", "encoded", "Admin", Role.ADMIN, true);
        when(appUserRepository.findByUsername("admin")).thenReturn(Optional.of(admin));

        UserDetails details = customUserDetailsService.loadUserByUsername("admin");

        assertThat(details.getUsername()).isEqualTo("admin");
        assertThat(details.isEnabled()).isTrue();
        assertThat(details.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");
    }

    @Test
    void loadUserByUsernameReturnsManagerAuthority() {
        AppUser manager = new AppUser("manager", "encoded", "Manager", Role.MANAGER, true);
        when(appUserRepository.findByUsername("manager")).thenReturn(Optional.of(manager));

        UserDetails details = customUserDetailsService.loadUserByUsername("manager");

        assertThat(details.getAuthorities()).extracting("authority").containsExactly("ROLE_MANAGER");
    }

    @Test
    void loadUserByUsernameReturnsStaffAuthority() {
        AppUser staff = new AppUser("staff", "encoded", "Staff", Role.STAFF, true);
        when(appUserRepository.findByUsername("staff")).thenReturn(Optional.of(staff));

        UserDetails details = customUserDetailsService.loadUserByUsername("staff");

        assertThat(details.getAuthorities()).extracting("authority").containsExactly("ROLE_STAFF");
    }

    @Test
    void loadUserByUsernameMarksInactiveUserDisabled() {
        AppUser inactive = new AppUser("olduser", "encoded", "Old", Role.STAFF, false);
        when(appUserRepository.findByUsername("olduser")).thenReturn(Optional.of(inactive));

        UserDetails details = customUserDetailsService.loadUserByUsername("olduser");

        assertThat(details.isEnabled()).isFalse();
    }

    @Test
    void loadUserByUsernameThrowsWhenNotFound() {
        when(appUserRepository.findByUsername("unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customUserDetailsService.loadUserByUsername("unknown"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    // --- StockService Validation Unit Tests ---

    @Test
    void addWarehouseRejectsBlankName() {
        assertThatThrownBy(() -> stockService.addWarehouse("  ", "İstanbul"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(warehouseRepository, never()).save(any());
    }

    @Test
    void addWarehouseRejectsBlankLocation() {
        assertThatThrownBy(() -> stockService.addWarehouse("Depo A", ""))
                .isInstanceOf(IllegalArgumentException.class);
        verify(warehouseRepository, never()).save(any());
    }

    @Test
    void addProductRejectsBlankSku() {
        assertThatThrownBy(() -> stockService.addProduct("", "Ürün", BigDecimal.TEN))
                .isInstanceOf(IllegalArgumentException.class);
        verify(productRepository, never()).save(any());
    }

    @Test
    void addProductRejectsBlankName() {
        assertThatThrownBy(() -> stockService.addProduct("SKU-1", "   ", BigDecimal.TEN))
                .isInstanceOf(IllegalArgumentException.class);
        verify(productRepository, never()).save(any());
    }

    @Test
    void addProductRejectsNegativePrice() {
        assertThatThrownBy(() -> stockService.addProduct("SKU-1", "Ürün", new BigDecimal("-1.00")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(productRepository, never()).save(any());
    }

    @Test
    void addProductRejectsDuplicateSku() {
        when(productRepository.existsBySkuIgnoreCase("SKU-1")).thenReturn(true);

        assertThatThrownBy(() -> stockService.addProduct("sku-1", "Ürün", BigDecimal.TEN))
                .isInstanceOf(IllegalArgumentException.class);
        verify(productRepository, never()).save(any());
    }

    @Test
    void stockInRejectsZeroOrNegativeQuantity() {
        assertThatThrownBy(() -> stockService.stockIn(1L, 1L, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> stockService.stockIn(1L, 1L, -5))
                .isInstanceOf(IllegalArgumentException.class);
        verify(stockRepository, never()).save(any());
    }

    @Test
    void removeStockRejectsNullOrZeroQuantity() {
        assertThatThrownBy(() -> stockService.removeStock(1L, 1L, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> stockService.removeStock(1L, 1L, 0))
                .isInstanceOf(IllegalArgumentException.class);
        verify(stockRepository, never()).save(any());
    }

    // --- Domain Entity & State Transition Unit Tests ---

    @Test
    void purchaseOrderStatusTransitionsFromPendingToApprovedToReceived() {
        Supplier supplier = new Supplier("Tedarik", "a@b.com", "123", "İstanbul");
        Warehouse warehouse = new Warehouse("Merkez", "İstanbul");
        PurchaseOrder po = new PurchaseOrder(
                "PO-100", supplier, warehouse, PurchaseOrderStatus.PENDING, new BigDecimal("1500.00"), LocalDateTime.now());

        assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.PENDING);
        po.setStatus(PurchaseOrderStatus.APPROVED);
        assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.APPROVED);
        po.setStatus(PurchaseOrderStatus.RECEIVED);
        assertThat(po.getStatus()).isEqualTo(PurchaseOrderStatus.RECEIVED);
        assertThat(po.getTotalAmount()).isEqualByComparingTo("1500.00");
    }

    @Test
    void salesOrderStatusTransitionsFromDraftToConfirmedToShipped() {
        Customer customer = new Customer("Müşteri", "c@d.com", "456", "İzmir");
        Warehouse warehouse = new Warehouse("Şube", "Ankara");
        SalesOrder so = new SalesOrder(
                "SO-100", customer, warehouse, SalesOrderStatus.DRAFT, new BigDecimal("2500.00"), LocalDateTime.now());

        assertThat(so.getStatus()).isEqualTo(SalesOrderStatus.DRAFT);
        so.setStatus(SalesOrderStatus.CONFIRMED);
        assertThat(so.getStatus()).isEqualTo(SalesOrderStatus.CONFIRMED);
        so.setStatus(SalesOrderStatus.SHIPPED);
        assertThat(so.getStatus()).isEqualTo(SalesOrderStatus.SHIPPED);
    }

    @Test
    void shipmentStatusTransitionsFromPreparingToInTransitToDelivered() {
        SalesOrder so = new SalesOrder();
        Shipment shipment = new Shipment("TRK-1", so, "Yurtiçi", ShipmentStatus.PREPARING, LocalDateTime.now());

        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.PREPARING);
        shipment.setStatus(ShipmentStatus.IN_TRANSIT);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.IN_TRANSIT);
        shipment.setStatus(ShipmentStatus.DELIVERED);
        assertThat(shipment.getStatus()).isEqualTo(ShipmentStatus.DELIVERED);
    }

    @Test
    void stockAuditTracksWarehouseAndDiscrepancyAndCompletion() {
        Warehouse warehouse = new Warehouse("Merkez", "İstanbul");
        StockAudit audit = new StockAudit("AUD-1", warehouse, "Denetçi", 2, AuditStatus.OPEN, LocalDateTime.now());

        assertThat(audit.getStatus()).isEqualTo(AuditStatus.OPEN);
        assertThat(audit.getDiscrepancyCount()).isEqualTo(2);
        audit.setDiscrepancyCount(0);
        audit.setStatus(AuditStatus.COMPLETED);
        assertThat(audit.getStatus()).isEqualTo(AuditStatus.COMPLETED);
        assertThat(audit.getDiscrepancyCount()).isZero();
    }

    @Test
    void shelfAssociatesWithWarehouseAndPositiveCapacity() {
        Warehouse warehouse = new Warehouse("Merkez", "İstanbul");
        Shelf shelf = new Shelf("A-01", "A Blok", 250, warehouse);

        assertThat(shelf.getCode()).isEqualTo("A-01");
        assertThat(shelf.getZone()).isEqualTo("A Blok");
        assertThat(shelf.getCapacity()).isEqualTo(250);
        assertThat(shelf.getWarehouse()).isEqualTo(warehouse);
    }

    @Test
    void categoryEntityStoresNameAndDescription() {
        Category category = new Category("Elektronik", "Barkod cihazları");
        assertThat(category.getName()).isEqualTo("Elektronik");
        assertThat(category.getDescription()).isEqualTo("Barkod cihazları");
    }

    @Test
    void brandEntityStoresNameAndCountry() {
        Brand brand = new Brand("Zebra", "ABD");
        assertThat(brand.getName()).isEqualTo("Zebra");
        assertThat(brand.getCountry()).isEqualTo("ABD");
    }

    @Test
    void supplierEntityStoresContactDetails() {
        Supplier supplier = new Supplier("Anadolu", "info@anadolu.com", "0212", "İstanbul");
        assertThat(supplier.getName()).isEqualTo("Anadolu");
        assertThat(supplier.getContactEmail()).isEqualTo("info@anadolu.com");
        assertThat(supplier.getPhone()).isEqualTo("0212");
        assertThat(supplier.getAddress()).isEqualTo("İstanbul");
    }

    @Test
    void customerEntityStoresContactDetails() {
        Customer customer = new Customer("Ege", "ege@ege.com", "0232", "İzmir");
        assertThat(customer.getName()).isEqualTo("Ege");
        assertThat(customer.getEmail()).isEqualTo("ege@ege.com");
        assertThat(customer.getPhone()).isEqualTo("0232");
        assertThat(customer.getCity()).isEqualTo("İzmir");
    }

    @Test
    void appUserDefaultsToActiveWhenConstructed() {
        AppUser user = new AppUser("test", "hash", "Test User", Role.STAFF, true);
        assertThat(user.isActive()).isTrue();
        assertThat(user.getRole()).isEqualTo(Role.STAFF);
    }
}
