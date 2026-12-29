package com.stockpilot.unit;

import com.stockpilot.dto.WarehouseOccupancyDto;
import com.stockpilot.entity.*;
import com.stockpilot.entity.enums.MovementType;
import com.stockpilot.entity.enums.RoleName;
import com.stockpilot.entity.enums.ZoneType;
import com.stockpilot.exception.BusinessRuleException;
import com.stockpilot.repository.*;
import com.stockpilot.service.AuditLogService;
import com.stockpilot.service.StockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StockServiceUnitTest {

    @Mock private StockBalanceRepository stockBalanceRepository;
    @Mock private StockMovementRepository stockMovementRepository;
    @Mock private ProductRepository productRepository;
    @Mock private WarehouseRepository warehouseRepository;
    @Mock private StorageZoneRepository storageZoneRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditLogService auditLogService;

    @InjectMocks
    private StockService stockService;

    private Product product;
    private Warehouse wh1;
    private Warehouse wh2;
    private StorageZone zone1;
    private StorageZone zone2;
    private User actor;

    @BeforeEach
    void setUp() {
        product = new Product();
        product.setId(1L);
        product.setSku("SKU-100");
        product.setName("Test Product");
        product.setMinStockLevel(10);
        product.setActive(true);

        wh1 = new Warehouse();
        wh1.setId(1L);
        wh1.setCode("WH-1");
        wh1.setName("Depo 1");
        wh1.setCapacity(100);
        wh1.setActive(true);

        wh2 = new Warehouse();
        wh2.setId(2L);
        wh2.setCode("WH-2");
        wh2.setName("Depo 2");
        wh2.setCapacity(200);
        wh2.setActive(true);

        zone1 = new StorageZone();
        zone1.setId(10L);
        zone1.setWarehouse(wh1);
        zone1.setZoneCode("Z-1");
        zone1.setZoneType(ZoneType.DRY);
        zone1.setActive(true);

        zone2 = new StorageZone();
        zone2.setId(20L);
        zone2.setWarehouse(wh2);
        zone2.setZoneCode("Z-2");
        zone2.setZoneType(ZoneType.GENERAL);
        zone2.setActive(true);

        Role role = new Role();
        role.setName(RoleName.MANAGER);
        actor = new User();
        actor.setId(1L);
        actor.setUsername("manager");
        actor.setRole(role);
    }

    private void mockCommonLookups(Warehouse wh, StorageZone zone) {
        when(productRepository.findById(product.getId())).thenReturn(Optional.of(product));
        when(warehouseRepository.findById(wh.getId())).thenReturn(Optional.of(wh));
        when(storageZoneRepository.findById(zone.getId())).thenReturn(Optional.of(zone));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));
    }

    @Test
    void recordManualMovement_in_createsOrIncreasesBalanceAndSavesMovement() {
        mockCommonLookups(wh1, zone1);
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 1L, 10L))
                .thenReturn(Optional.empty());
        when(stockBalanceRepository.save(any(StockBalance.class))).thenAnswer(i -> i.getArgument(0));
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> {
            StockMovement m = i.getArgument(0);
            m.setId(99L);
            return m;
        });

        StockMovement result = stockService.recordManualMovement(1L, 1L, 10L, MovementType.IN, 25, "İlk giriş", "manager");

        ArgumentCaptor<StockBalance> balanceCaptor = ArgumentCaptor.forClass(StockBalance.class);
        verify(stockBalanceRepository).save(balanceCaptor.capture());
        assertThat(balanceCaptor.getValue().getQuantity()).isEqualTo(25);
        assertThat(result.getMovementType()).isEqualTo(MovementType.IN);
        assertThat(result.getQuantity()).isEqualTo(25);
        verify(auditLogService).log(eq("manager"), eq("STOCK_MOVEMENT_IN"), eq("StockMovement"), eq(99L), anyString());
    }

    @Test
    void recordManualMovement_out_succeedsWhenAvailableStockIsSufficient() {
        mockCommonLookups(wh1, zone1);
        StockBalance balance = new StockBalance();
        balance.setProduct(product);
        balance.setWarehouse(wh1);
        balance.setZone(zone1);
        balance.setQuantity(30);
        balance.setReservedQuantity(10); // available = 20

        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 1L, 10L))
                .thenReturn(Optional.of(balance));
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));

        stockService.recordManualMovement(1L, 1L, 10L, MovementType.OUT, 15, "Çıkış", "manager");

        assertThat(balance.getQuantity()).isEqualTo(15);
        assertThat(balance.getAvailableQuantity()).isEqualTo(5);
        verify(stockBalanceRepository).save(balance);
    }

    @Test
    void recordManualMovement_out_throwsWhenReservedLeavesInsufficientAvailableStock() {
        mockCommonLookups(wh1, zone1);
        StockBalance balance = new StockBalance();
        balance.setProduct(product);
        balance.setWarehouse(wh1);
        balance.setZone(zone1);
        balance.setQuantity(30);
        balance.setReservedQuantity(20); // available = 10

        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 1L, 10L))
                .thenReturn(Optional.of(balance));

        assertThatThrownBy(() -> stockService.recordManualMovement(1L, 1L, 10L, MovementType.OUT, 15, "Çıkış", "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Yetersiz kullanılabilir stok");

        verify(stockBalanceRepository, never()).save(any());
        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    void recordManualMovement_adjustment_positiveAndNegativeWithinAvailable() {
        mockCommonLookups(wh1, zone1);
        StockBalance balance = new StockBalance();
        balance.setProduct(product);
        balance.setWarehouse(wh1);
        balance.setZone(zone1);
        balance.setQuantity(20);
        balance.setReservedQuantity(5);

        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 1L, 10L))
                .thenReturn(Optional.of(balance));
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));

        stockService.recordManualMovement(1L, 1L, 10L, MovementType.ADJUSTMENT, -10, "Sayım eksiği", "manager");
        assertThat(balance.getQuantity()).isEqualTo(10);

        stockService.recordManualMovement(1L, 1L, 10L, MovementType.ADJUSTMENT, 5, "Sayım fazlası", "manager");
        assertThat(balance.getQuantity()).isEqualTo(15);
    }

    @Test
    void recordManualMovement_adjustment_savesSignedNegativeQuantityInMovement() {
        mockCommonLookups(wh1, zone1);
        StockBalance balance = new StockBalance();
        balance.setProduct(product);
        balance.setWarehouse(wh1);
        balance.setZone(zone1);
        balance.setQuantity(20);
        balance.setReservedQuantity(0);

        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 1L, 10L))
                .thenReturn(Optional.of(balance));
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));

        StockMovement result = stockService.recordManualMovement(
                1L, 1L, 10L, MovementType.ADJUSTMENT, -7, "Kayıp sayım", "manager");

        assertThat(result.getQuantity()).isEqualTo(-7);
        assertThat(balance.getQuantity()).isEqualTo(13);
    }

    @Test
    void recordManualMovement_adjustment_throwsWhenNegativeExceedsAvailable() {
        mockCommonLookups(wh1, zone1);
        StockBalance balance = new StockBalance();
        balance.setQuantity(10);
        balance.setReservedQuantity(6); // available = 4

        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 1L, 10L))
                .thenReturn(Optional.of(balance));

        assertThatThrownBy(() -> stockService.recordManualMovement(1L, 1L, 10L, MovementType.ADJUSTMENT, -5, "Eksik", "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("yetersiz kullanılabilir stok");
    }

    @Test
    void recordManualMovement_throwsWhenZeroQuantityForAdjustment() {
        assertThatThrownBy(() -> stockService.recordManualMovement(1L, 1L, 10L, MovementType.ADJUSTMENT, 0, "Sıfır", "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("sıfır olamaz");
    }

    @Test
    void transferStock_movesQuantityAtomicallyBetweenZonesAndCreatesTwoMovements() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(wh1));
        when(warehouseRepository.findById(2L)).thenReturn(Optional.of(wh2));
        when(storageZoneRepository.findById(10L)).thenReturn(Optional.of(zone1));
        when(storageZoneRepository.findById(20L)).thenReturn(Optional.of(zone2));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));

        StockBalance srcBalance = new StockBalance();
        srcBalance.setQuantity(40);
        srcBalance.setReservedQuantity(10); // available = 30

        StockBalance dstBalance = new StockBalance();
        dstBalance.setQuantity(5);
        dstBalance.setReservedQuantity(0);

        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 1L, 10L)).thenReturn(Optional.of(srcBalance));
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 2L, 20L)).thenReturn(Optional.of(dstBalance));
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));

        stockService.transferStock(1L, 1L, 10L, 2L, 20L, 12, "Şube transferi", "manager");

        assertThat(srcBalance.getQuantity()).isEqualTo(28);
        assertThat(dstBalance.getQuantity()).isEqualTo(17);
        verify(stockMovementRepository, times(2)).save(any(StockMovement.class));
        verify(auditLogService).log(eq("manager"), eq("STOCK_TRANSFER"), eq("StockMovement"), any(), anyString());
    }

    @Test
    void transferStock_throwsWhenSourceAndTargetAreIdentical() {
        assertThatThrownBy(() -> stockService.transferStock(1L, 1L, 10L, 1L, 10L, 5, "Aynı yer", "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("aynı olamaz");
    }

    @Test
    void transferStock_throwsWhenSourceAvailableStockIsInsufficient() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(product));
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(wh1));
        when(warehouseRepository.findById(2L)).thenReturn(Optional.of(wh2));
        when(storageZoneRepository.findById(10L)).thenReturn(Optional.of(zone1));
        when(storageZoneRepository.findById(20L)).thenReturn(Optional.of(zone2));
        when(userRepository.findByUsername("manager")).thenReturn(Optional.of(actor));

        StockBalance srcBalance = new StockBalance();
        srcBalance.setQuantity(15);
        srcBalance.setReservedQuantity(10); // available = 5

        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 1L, 10L)).thenReturn(Optional.of(srcBalance));

        assertThatThrownBy(() -> stockService.transferStock(1L, 1L, 10L, 2L, 20L, 8, "Yetersiz", "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("yetersiz kullanılabilir stok");
    }

    @Test
    void getLowStockProducts_filtersProductsAtOrBelowMinStockLevel() {
        Product pLow = new Product();
        pLow.setId(1L);
        pLow.setMinStockLevel(10);

        Product pOk = new Product();
        pOk.setId(2L);
        pOk.setMinStockLevel(10);

        when(productRepository.findByActiveTrue()).thenReturn(List.of(pLow, pOk));
        when(stockBalanceRepository.sumAvailableQuantityByProductId(1L)).thenReturn(10L);
        when(stockBalanceRepository.sumAvailableQuantityByProductId(2L)).thenReturn(25L);

        List<Product> lowProducts = stockService.getLowStockProducts();

        assertThat(lowProducts).containsExactly(pLow);
    }

    @Test
    void getWarehouseOccupancySummaries_groupsByUnitOfMeasureWhenCapacityIsDefined() {
        UnitOfMeasure unitAdet = new UnitOfMeasure();
        unitAdet.setCode("ADET");
        Product pAdet = new Product();
        pAdet.setUnit(unitAdet);

        UnitOfMeasure unitKg = new UnitOfMeasure();
        unitKg.setCode("KG");
        Product pKg = new Product();
        pKg.setUnit(unitKg);

        StockBalance sb1 = new StockBalance();
        sb1.setProduct(pAdet);
        sb1.setQuantity(40);

        StockBalance sb2 = new StockBalance();
        sb2.setProduct(pKg);
        sb2.setQuantity(15);

        when(warehouseRepository.findByActiveTrue()).thenReturn(List.of(wh1));
        when(stockBalanceRepository.findByWarehouseId(1L)).thenReturn(List.of(sb1, sb2));

        List<WarehouseOccupancyDto> summaries = stockService.getWarehouseOccupancySummaries();

        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0).capacityDefined()).isTrue();
        assertThat(summaries.get(0).capacity()).isEqualTo(100);
        assertThat(summaries.get(0).unitBreakdown()).isEqualTo("40 ADET, 15 KG");
    }

    @Test
    void getWarehouseOccupancySummaries_zeroCapacity_marksCapacityUndefined() {
        wh1.setCapacity(0);
        StockBalance sb = new StockBalance();
        sb.setQuantity(25);
        when(warehouseRepository.findByActiveTrue()).thenReturn(List.of(wh1));
        when(stockBalanceRepository.findByWarehouseId(1L)).thenReturn(List.of(sb));

        List<WarehouseOccupancyDto> summaries = stockService.getWarehouseOccupancySummaries();

        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0).capacityDefined()).isFalse();
        assertThat(summaries.get(0).unitBreakdown()).isEqualTo("25 BİRİM");
    }

    @Test
    void recordManualMovement_throwsOnIntegerMinValueAndOverflow() {
        assertThatThrownBy(() -> stockService.recordManualMovement(
                1L, 1L, 10L, MovementType.ADJUSTMENT, Integer.MIN_VALUE, "Taşma", "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Geçersiz stok miktarı");

        mockCommonLookups(wh1, zone1);
        StockBalance balance = new StockBalance();
        balance.setQuantity(Integer.MAX_VALUE - 5);
        balance.setReservedQuantity(0);
        when(stockBalanceRepository.findByProductIdAndWarehouseIdAndZoneId(1L, 1L, 10L))
                .thenReturn(Optional.of(balance));

        assertThatThrownBy(() -> stockService.recordManualMovement(
                1L, 1L, 10L, MovementType.IN, 10, "Üst sınır taşması", "manager"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("sınırları aşıyor");
    }
}
