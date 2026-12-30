package com.stockpilot.service;

import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.PurchaseOrderStatus;
import com.stockpilot.entity.enums.SalesOrderStatus;
import com.stockpilot.entity.enums.ShipmentStatus;
import com.stockpilot.entity.enums.ZoneType;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MasterDataService {

    private final WarehouseRepository warehouseRepository;
    private final StorageZoneRepository storageZoneRepository;
    private final CategoryRepository categoryRepository;
    private final UnitOfMeasureRepository unitOfMeasureRepository;
    private final ProductRepository productRepository;
    private final SupplierRepository supplierRepository;
    private final CustomerRepository customerRepository;
    private final StockBalanceRepository stockBalanceRepository;
    private final StockMovementRepository stockMovementRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final ShipmentRepository shipmentRepository;
    private final AuditLogService auditLogService;

    // --- Warehouses ---
    @Transactional(readOnly = true)
    public List<Warehouse> findAllWarehouses() {
        return warehouseRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<Warehouse> findActiveWarehouses() {
        return warehouseRepository.findByActiveTrue();
    }

    @Transactional(readOnly = true)
    public Warehouse findWarehouseById(Long id) {
        return warehouseRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException("Depo bulunamadı: " + id));
    }

    @Transactional
    public Warehouse saveWarehouse(Long id, String code, String name, String city, String address,
                                   Integer capacity, String actorUsername) {
        requireNonBlank(code, "Depo kodu");
        requireNonBlank(name, "Depo adı");
        requireNonBlank(city, "Şehir");
        if (capacity != null && capacity < 0) {
            throw new BusinessRuleException("Depo kapasitesi negatif olamaz.");
        }

        Warehouse warehouse = (id != null) ? findWarehouseById(id) : new Warehouse();
        warehouse.setCode(code.trim());
        warehouse.setName(name.trim());
        warehouse.setCity(city.trim());
        warehouse.setAddress(address);
        warehouse.setCapacity(capacity != null ? capacity : 0);
        Warehouse saved = warehouseRepository.save(warehouse);
        auditLogService.log(actorUsername, id != null ? "UPDATE_WAREHOUSE" : "CREATE_WAREHOUSE",
                "Warehouse", saved.getId(), "Depo kaydedildi: " + saved.getCode() + " - " + saved.getName());
        return saved;
    }

    @Transactional
    public Warehouse toggleWarehouseActive(Long id, boolean active, String actorUsername) {
        Warehouse warehouse = findWarehouseById(id);
        if (!active && warehouse.isActive()) {
            ensureNoStockOrReservation(stockBalanceRepository.findByWarehouseId(id));
            ensureNoActiveWarehouseOperations(id);
        }
        warehouse.setActive(active);
        Warehouse saved = warehouseRepository.save(warehouse);
        auditLogService.log(actorUsername, active ? "ACTIVATE_WAREHOUSE" : "DEACTIVATE_WAREHOUSE",
                "Warehouse", saved.getId(), "Depo durumu: " + saved.getCode() + " -> " + (active ? "AKTİF" : "PASİF"));
        return saved;
    }

    // --- Storage Zones ---
    @Transactional(readOnly = true)
    public List<StorageZone> findAllZones() {
        return storageZoneRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<StorageZone> findActiveZones() {
        return storageZoneRepository.findByActiveTrue();
    }

    @Transactional(readOnly = true)
    public List<StorageZone> findZonesByWarehouse(Long warehouseId) {
        return storageZoneRepository.findByWarehouseId(warehouseId);
    }

    @Transactional(readOnly = true)
    public StorageZone findZoneById(Long id) {
        return storageZoneRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException("Raf/Bölge bulunamadı: " + id));
    }

    @Transactional
    public StorageZone saveZone(Long id, Long warehouseId, String zoneCode, ZoneType zoneType, String actorUsername) {
        requireNonBlank(zoneCode, "Bölge kodu");
        if (zoneType == null) {
            throw new BusinessRuleException("Bölge tipi belirtilmelidir.");
        }
        Warehouse warehouse = findWarehouseById(warehouseId);
        if (!warehouse.isActive()) {
            throw new BusinessRuleException("Pasif depoya raf/bölge eklenemez: " + warehouse.getName());
        }
        StorageZone zone;
        if (id != null) {
            zone = findZoneById(id);
            if (!zone.getWarehouse().getId().equals(warehouseId)) {
                throw new BusinessRuleException("Mevcut bir raf/bölgenin bağlı olduğu depo değiştirilemez.");
            }
        } else {
            zone = new StorageZone();
        }
        zone.setWarehouse(warehouse);
        zone.setZoneCode(zoneCode.trim());
        zone.setZoneType(zoneType);
        StorageZone saved = storageZoneRepository.save(zone);
        auditLogService.log(actorUsername, id != null ? "UPDATE_ZONE" : "CREATE_ZONE",
                "StorageZone", saved.getId(), "Bölge kaydedildi: " + warehouse.getCode() + "/" + saved.getZoneCode());
        return saved;
    }

    @Transactional
    public StorageZone toggleZoneActive(Long id, boolean active, String actorUsername) {
        StorageZone zone = findZoneById(id);
        if (!active && zone.isActive()) {
            ensureNoStockOrReservation(stockBalanceRepository.findByZoneId(id));
            ensureNoActiveZoneOperations(id);
        }
        zone.setActive(active);
        StorageZone saved = storageZoneRepository.save(zone);
        auditLogService.log(actorUsername, active ? "ACTIVATE_ZONE" : "DEACTIVATE_ZONE",
                "StorageZone", saved.getId(), "Bölge durumu: " + saved.getZoneCode() + " -> " + (active ? "AKTİF" : "PASİF"));
        return saved;
    }

    // --- Categories & Units ---
    @Transactional(readOnly = true)
    public List<Category> findAllCategories() {
        return categoryRepository.findAll();
    }

    @Transactional
    public Category saveCategory(Long id, String code, String name, String description, String actorUsername) {
        requireNonBlank(code, "Kategori kodu");
        requireNonBlank(name, "Kategori adı");
        Category category = (id != null)
                ? categoryRepository.findById(id).orElseThrow(() -> new BusinessRuleException("Kategori bulunamadı: " + id))
                : new Category();
        category.setCode(code.trim());
        category.setName(name.trim());
        category.setDescription(description);
        Category saved = categoryRepository.save(category);
        auditLogService.log(actorUsername, id != null ? "UPDATE_CATEGORY" : "CREATE_CATEGORY",
                "Category", saved.getId(), "Kategori kaydedildi: " + saved.getCode() + " - " + saved.getName());
        return saved;
    }

    @Transactional(readOnly = true)
    public List<UnitOfMeasure> findAllUnits() {
        return unitOfMeasureRepository.findAll();
    }

    @Transactional
    public UnitOfMeasure saveUnit(Long id, String code, String name, String actorUsername) {
        requireNonBlank(code, "Birim kodu");
        requireNonBlank(name, "Birim adı");
        String trimmedCode = code.trim();
        String trimmedName = name.trim();
        UnitOfMeasure unit;
        if (id != null) {
            unit = unitOfMeasureRepository.findById(id)
                    .orElseThrow(() -> new BusinessRuleException("Ölçü birimi bulunamadı: " + id));
            boolean changed = !trimmedCode.equals(unit.getCode()) || !trimmedName.equals(unit.getName());
            if (changed && productRepository.existsByUnitId(id)) {
                throw new BusinessRuleException("Bu ölçü birimi aktif veya geçmiş ürün kayıtlarında kullanıldığı için değiştirilemez.");
            }
        } else {
            unit = new UnitOfMeasure();
        }
        unit.setCode(trimmedCode);
        unit.setName(trimmedName);
        UnitOfMeasure saved = unitOfMeasureRepository.save(unit);
        auditLogService.log(actorUsername, id != null ? "UPDATE_UNIT" : "CREATE_UNIT",
                "UnitOfMeasure", saved.getId(), "Birim kaydedildi: " + saved.getCode());
        return saved;
    }

    // --- Products ---
    @Transactional(readOnly = true)
    public List<Product> findAllProducts() {
        return productRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<Product> findActiveProducts() {
        return productRepository.findByActiveTrue();
    }

    @Transactional(readOnly = true)
    public Product findProductById(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException("Ürün bulunamadı: " + id));
    }

    @Transactional(readOnly = true)
    public boolean isProductUnitLocked(Long productId) {
        if (productId == null) {
            return false;
        }
        return !stockBalanceRepository.findByProductId(productId).isEmpty()
                || stockMovementRepository.existsByProductId(productId)
                || purchaseOrderRepository.existsByItemsProductIdAndStatusIn(
                        productId, List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.APPROVED))
                || salesOrderRepository.existsByItemsProductIdAndStatusIn(
                        productId, List.of(SalesOrderStatus.DRAFT, SalesOrderStatus.APPROVED));
    }

    @Transactional
    public Product saveProduct(Long id, String sku, String name, Long categoryId, Long unitId,
                               BigDecimal unitCost, BigDecimal salePrice, Integer minStockLevel, String actorUsername) {
        requireNonBlank(sku, "SKU");
        requireNonBlank(name, "Ürün adı");
        if (minStockLevel == null || minStockLevel < 0) {
            throw new BusinessRuleException("Minimum stok seviyesi negatif olamaz.");
        }

        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new BusinessRuleException("Kategori bulunamadı: " + categoryId));
        UnitOfMeasure unit = unitOfMeasureRepository.findById(unitId)
                .orElseThrow(() -> new BusinessRuleException("Ölçü birimi bulunamadı: " + unitId));

        BigDecimal resolvedUnitCost = (unitCost != null ? unitCost : BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal resolvedSalePrice = (salePrice != null ? salePrice : BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        if (resolvedUnitCost.compareTo(BigDecimal.ZERO) < 0 || resolvedSalePrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("Ürün maliyeti ve satış fiyatı negatif olamaz.");
        }

        Product product;
        if (id != null) {
            product = findProductById(id);
            if (product.getUnit() != null && !product.getUnit().getId().equals(unitId) && isProductUnitLocked(id)) {
                throw new BusinessRuleException("Stok bakiyesi veya hareket geçmişi bulunan ürünün ölçü birimi değiştirilemez.");
            }
        } else {
            product = new Product();
        }
        product.setSku(sku.trim());
        product.setName(name.trim());
        product.setCategory(category);
        product.setUnit(unit);
        product.setUnitCost(resolvedUnitCost);
        product.setSalePrice(resolvedSalePrice);
        product.setMinStockLevel(minStockLevel);

        Product saved = productRepository.save(product);
        auditLogService.log(actorUsername, id != null ? "UPDATE_PRODUCT" : "CREATE_PRODUCT",
                "Product", saved.getId(), "Ürün kaydedildi: " + saved.getSku() + " - " + saved.getName());
        return saved;
    }

    @Transactional
    public Product toggleProductActive(Long id, boolean active, String actorUsername) {
        Product product = findProductById(id);
        if (!active && product.isActive()) {
            ensureNoStockOrReservation(stockBalanceRepository.findByProductId(id));
            ensureNoActiveProductOperations(id);
        }
        product.setActive(active);
        Product saved = productRepository.save(product);
        auditLogService.log(actorUsername, active ? "ACTIVATE_PRODUCT" : "DEACTIVATE_PRODUCT",
                "Product", saved.getId(), "Ürün durumu: " + saved.getSku() + " -> " + (active ? "AKTİF" : "PASİF"));
        return saved;
    }

    // --- Suppliers ---
    @Transactional(readOnly = true)
    public List<Supplier> findAllSuppliers() {
        return supplierRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<Supplier> findActiveSuppliers() {
        return supplierRepository.findByActiveTrue();
    }

    @Transactional
    public Supplier saveSupplier(Long id, String taxNo, String name, String contactPerson,
                                 String phone, String email, String actorUsername) {
        requireNonBlank(taxNo, "Vergi numarası");
        requireNonBlank(name, "Tedarikçi adı");
        Supplier supplier = (id != null)
                ? supplierRepository.findById(id).orElseThrow(() -> new BusinessRuleException("Tedarikçi bulunamadı: " + id))
                : new Supplier();
        supplier.setTaxNo(taxNo.trim());
        supplier.setName(name.trim());
        supplier.setContactPerson(contactPerson);
        supplier.setPhone(phone);
        supplier.setEmail(email);
        Supplier saved = supplierRepository.save(supplier);
        auditLogService.log(actorUsername, id != null ? "UPDATE_SUPPLIER" : "CREATE_SUPPLIER",
                "Supplier", saved.getId(), "Tedarikçi kaydedildi: " + saved.getName());
        return saved;
    }

    @Transactional
    public Supplier toggleSupplierActive(Long id, boolean active, String actorUsername) {
        Supplier supplier = supplierRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException("Tedarikçi bulunamadı: " + id));
        if (!active && supplier.isActive()) {
            boolean hasActivePo = purchaseOrderRepository.existsBySupplierIdAndStatusIn(
                    id, List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.APPROVED));
            if (hasActivePo) {
                throw new BusinessRuleException("Devam eden satın alma siparişi bulunan tedarikçi pasife alınamaz.");
            }
        }
        supplier.setActive(active);
        Supplier saved = supplierRepository.save(supplier);
        auditLogService.log(actorUsername, active ? "ACTIVATE_SUPPLIER" : "DEACTIVATE_SUPPLIER",
                "Supplier", saved.getId(), "Tedarikçi durumu: " + saved.getName() + " -> " + (active ? "AKTİF" : "PASİF"));
        return saved;
    }

    // --- Customers ---
    @Transactional(readOnly = true)
    public List<Customer> findAllCustomers() {
        return customerRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<Customer> findActiveCustomers() {
        return customerRepository.findByActiveTrue();
    }

    @Transactional
    public Customer saveCustomer(Long id, String taxNo, String name, String contactPerson,
                                 String phone, String email, String city, String actorUsername) {
        requireNonBlank(taxNo, "Vergi numarası");
        requireNonBlank(name, "Müşteri adı");
        Customer customer = (id != null)
                ? customerRepository.findById(id).orElseThrow(() -> new BusinessRuleException("Müşteri bulunamadı: " + id))
                : new Customer();
        customer.setTaxNo(taxNo.trim());
        customer.setName(name.trim());
        customer.setContactPerson(contactPerson);
        customer.setPhone(phone);
        customer.setEmail(email);
        customer.setCity(city);
        Customer saved = customerRepository.save(customer);
        auditLogService.log(actorUsername, id != null ? "UPDATE_CUSTOMER" : "CREATE_CUSTOMER",
                "Customer", saved.getId(), "Müşteri kaydedildi: " + saved.getName());
        return saved;
    }

    @Transactional
    public Customer toggleCustomerActive(Long id, boolean active, String actorUsername) {
        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new BusinessRuleException("Müşteri bulunamadı: " + id));
        if (!active && customer.isActive()) {
            boolean hasActiveSo = salesOrderRepository.existsByCustomerIdAndStatusIn(
                    id, List.of(SalesOrderStatus.DRAFT, SalesOrderStatus.APPROVED));
            if (hasActiveSo) {
                throw new BusinessRuleException("Devam eden satış siparişi bulunan müşteri pasife alınamaz.");
            }
        }
        customer.setActive(active);
        Customer saved = customerRepository.save(customer);
        auditLogService.log(actorUsername, active ? "ACTIVATE_CUSTOMER" : "DEACTIVATE_CUSTOMER",
                "Customer", saved.getId(), "Müşteri durumu: " + saved.getName() + " -> " + (active ? "AKTİF" : "PASİF"));
        return saved;
    }

    private void requireNonBlank(String value, String fieldLabel) {
        if (value == null || value.isBlank()) {
            throw new BusinessRuleException(fieldLabel + " boş bırakılamaz.");
        }
    }

    private void ensureNoStockOrReservation(List<StockBalance> balances) {
        boolean hasStockOrReservation = balances.stream()
                .anyMatch(b -> (b.getQuantity() != null && b.getQuantity() > 0)
                        || (b.getReservedQuantity() != null && b.getReservedQuantity() > 0));
        if (hasStockOrReservation) {
            throw new BusinessRuleException("Üzerinde stok veya rezervasyon bulunan kayıt pasife alınamaz.");
        }
    }

    private void ensureNoActiveWarehouseOperations(Long warehouseId) {
        boolean hasPo = purchaseOrderRepository.existsByWarehouseIdAndStatusIn(
                warehouseId, List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.APPROVED));
        boolean hasSo = salesOrderRepository.existsByWarehouseIdAndStatusIn(
                warehouseId, List.of(SalesOrderStatus.DRAFT, SalesOrderStatus.APPROVED));
        boolean hasShipment = shipmentRepository.existsBySalesOrderWarehouseIdAndStatusIn(
                warehouseId, List.of(ShipmentStatus.PREPARING, ShipmentStatus.IN_TRANSIT));
        if (hasPo || hasSo || hasShipment) {
            throw new BusinessRuleException("Devam eden satın alma, satış siparişi veya aktif sevkiyat bulunan depo pasife alınamaz.");
        }
    }

    private void ensureNoActiveZoneOperations(Long zoneId) {
        boolean hasPo = purchaseOrderRepository.existsByItemsZoneIdAndStatusIn(
                zoneId, List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.APPROVED));
        boolean hasSo = salesOrderRepository.existsByItemsZoneIdAndStatusIn(
                zoneId, List.of(SalesOrderStatus.DRAFT, SalesOrderStatus.APPROVED));
        boolean hasShipment = shipmentRepository.existsBySalesOrderItemsZoneIdAndStatusIn(
                zoneId, List.of(ShipmentStatus.PREPARING, ShipmentStatus.IN_TRANSIT));
        if (hasPo || hasSo || hasShipment) {
            throw new BusinessRuleException("Devam eden satın alma, satış siparişi veya aktif sevkiyat bulunan raf/bölge pasife alınamaz.");
        }
    }

    private void ensureNoActiveProductOperations(Long productId) {
        boolean hasPo = purchaseOrderRepository.existsByItemsProductIdAndStatusIn(
                productId, List.of(PurchaseOrderStatus.DRAFT, PurchaseOrderStatus.APPROVED));
        boolean hasSo = salesOrderRepository.existsByItemsProductIdAndStatusIn(
                productId, List.of(SalesOrderStatus.DRAFT, SalesOrderStatus.APPROVED));
        boolean hasShipment = shipmentRepository.existsBySalesOrderItemsProductIdAndStatusIn(
                productId, List.of(ShipmentStatus.PREPARING, ShipmentStatus.IN_TRANSIT));
        if (hasPo || hasSo || hasShipment) {
            throw new BusinessRuleException("Devam eden satın alma, satış siparişi veya aktif sevkiyat bulunan ürün pasife alınamaz.");
        }
    }
}
