package com.stockpilot.service;

import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.ZoneType;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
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
        Warehouse warehouse = (id != null) ? findWarehouseById(id) : new Warehouse();
        warehouse.setCode(code);
        warehouse.setName(name);
        warehouse.setCity(city);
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
        zone.setZoneCode(zoneCode);
        zone.setZoneType(zoneType);
        StorageZone saved = storageZoneRepository.save(zone);
        auditLogService.log(actorUsername, id != null ? "UPDATE_ZONE" : "CREATE_ZONE",
                "StorageZone", saved.getId(), "Bölge kaydedildi: " + warehouse.getCode() + "/" + saved.getZoneCode());
        return saved;
    }

    @Transactional
    public StorageZone toggleZoneActive(Long id, boolean active, String actorUsername) {
        StorageZone zone = findZoneById(id);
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
        Category category = (id != null)
                ? categoryRepository.findById(id).orElseThrow(() -> new BusinessRuleException("Kategori bulunamadı: " + id))
                : new Category();
        category.setCode(code);
        category.setName(name);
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
        UnitOfMeasure unit = (id != null)
                ? unitOfMeasureRepository.findById(id).orElseThrow(() -> new BusinessRuleException("Ölçü birimi bulunamadı: " + id))
                : new UnitOfMeasure();
        unit.setCode(code);
        unit.setName(name);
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

    @Transactional
    public Product saveProduct(Long id, String sku, String name, Long categoryId, Long unitId,
                               BigDecimal unitCost, BigDecimal salePrice, Integer minStockLevel, String actorUsername) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new BusinessRuleException("Kategori bulunamadı: " + categoryId));
        UnitOfMeasure unit = unitOfMeasureRepository.findById(unitId)
                .orElseThrow(() -> new BusinessRuleException("Ölçü birimi bulunamadı: " + unitId));

        Product product = (id != null) ? findProductById(id) : new Product();
        product.setSku(sku);
        product.setName(name);
        product.setCategory(category);
        product.setUnit(unit);
        product.setUnitCost(unitCost != null ? unitCost : BigDecimal.ZERO);
        product.setSalePrice(salePrice != null ? salePrice : BigDecimal.ZERO);
        product.setMinStockLevel(minStockLevel != null ? minStockLevel : 0);

        Product saved = productRepository.save(product);
        auditLogService.log(actorUsername, id != null ? "UPDATE_PRODUCT" : "CREATE_PRODUCT",
                "Product", saved.getId(), "Ürün kaydedildi: " + saved.getSku() + " - " + saved.getName());
        return saved;
    }

    @Transactional
    public Product toggleProductActive(Long id, boolean active, String actorUsername) {
        Product product = findProductById(id);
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
        Supplier supplier = (id != null)
                ? supplierRepository.findById(id).orElseThrow(() -> new BusinessRuleException("Tedarikçi bulunamadı: " + id))
                : new Supplier();
        supplier.setTaxNo(taxNo);
        supplier.setName(name);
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
        Customer customer = (id != null)
                ? customerRepository.findById(id).orElseThrow(() -> new BusinessRuleException("Müşteri bulunamadı: " + id))
                : new Customer();
        customer.setTaxNo(taxNo);
        customer.setName(name);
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
        customer.setActive(active);
        Customer saved = customerRepository.save(customer);
        auditLogService.log(actorUsername, active ? "ACTIVATE_CUSTOMER" : "DEACTIVATE_CUSTOMER",
                "Customer", saved.getId(), "Müşteri durumu: " + saved.getName() + " -> " + (active ? "AKTİF" : "PASİF"));
        return saved;
    }
}
