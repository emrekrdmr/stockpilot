package com.stockpilot.unit;

import com.stockpilot.exception.InsufficientStockException;
import com.stockpilot.model.MovementType;
import com.stockpilot.model.Product;
import com.stockpilot.model.Stock;
import com.stockpilot.model.StockMovement;
import com.stockpilot.model.Warehouse;
import com.stockpilot.repository.ProductRepository;
import com.stockpilot.repository.StockMovementRepository;
import com.stockpilot.repository.StockRepository;
import com.stockpilot.repository.WarehouseRepository;
import com.stockpilot.service.StockService;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StockServiceUnitTest {

    @Mock
    private WarehouseRepository warehouseRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private StockRepository stockRepository;

    @Mock
    private StockMovementRepository stockMovementRepository;

    @InjectMocks
    private StockService stockService;

    private Warehouse merkezDepo;
    private Warehouse subeDepo;
    private Product product;

    @BeforeEach
    void setUp() {
        merkezDepo = new Warehouse("Merkez Depo", "İstanbul");
        merkezDepo.setId(1L);

        subeDepo = new Warehouse("Şube Depo", "Ankara");
        subeDepo.setId(2L);

        product = new Product("SP-1001", "Kablosuz Barkod Okuyucu", new BigDecimal("2450.00"));
        product.setId(10L);
    }

    @Test
    void stockInIncreasesQuantityAndSavesInMovement() {
        Stock existingStock = new Stock(merkezDepo, product, 15);
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(merkezDepo));
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(stockRepository.findByWarehouseIdAndProductId(1L, 10L)).thenReturn(Optional.of(existingStock));
        when(stockRepository.save(any(Stock.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

        StockMovement result = stockService.stockIn(1L, 10L, 10);

        assertThat(existingStock.getQuantity()).isEqualTo(25);
        verify(stockRepository).save(existingStock);

        ArgumentCaptor<StockMovement> movementCaptor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(movementCaptor.capture());

        StockMovement savedMovement = movementCaptor.getValue();
        assertThat(savedMovement.getMovementType()).isEqualTo(MovementType.IN);
        assertThat(savedMovement.getSourceWarehouse()).isNull();
        assertThat(savedMovement.getTargetWarehouse()).isEqualTo(merkezDepo);
        assertThat(savedMovement.getProduct()).isEqualTo(product);
        assertThat(savedMovement.getQuantity()).isEqualTo(10);
        assertThat(result).isEqualTo(savedMovement);
    }

    @Test
    void transferStockUpdatesBothWarehousesAndSavesTransferMovement() {
        Stock sourceStock = new Stock(merkezDepo, product, 40);
        Stock targetStock = new Stock(subeDepo, product, 5);

        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(merkezDepo));
        when(warehouseRepository.findById(2L)).thenReturn(Optional.of(subeDepo));
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(stockRepository.findByWarehouseIdAndProductId(1L, 10L)).thenReturn(Optional.of(sourceStock));
        when(stockRepository.findByWarehouseIdAndProductId(2L, 10L)).thenReturn(Optional.of(targetStock));
        when(stockRepository.save(any(Stock.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

        StockMovement movement = stockService.transferStock(1L, 2L, 10L, 15);

        assertThat(sourceStock.getQuantity()).isEqualTo(25);
        assertThat(targetStock.getQuantity()).isEqualTo(20);
        verify(stockRepository, times(2)).save(any(Stock.class));

        ArgumentCaptor<StockMovement> movementCaptor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(movementCaptor.capture());

        StockMovement savedMovement = movementCaptor.getValue();
        assertThat(savedMovement.getMovementType()).isEqualTo(MovementType.TRANSFER);
        assertThat(savedMovement.getSourceWarehouse()).isEqualTo(merkezDepo);
        assertThat(savedMovement.getTargetWarehouse()).isEqualTo(subeDepo);
        assertThat(savedMovement.getProduct()).isEqualTo(product);
        assertThat(savedMovement.getQuantity()).isEqualTo(15);
        assertThat(movement).isEqualTo(savedMovement);
    }

    @Test
    void transferWithZeroOrNegativeQuantityThrowsIllegalArgumentExceptionAndNeverSaves() {
        assertThatThrownBy(() -> stockService.transferStock(1L, 2L, 10L, 0))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> stockService.transferStock(1L, 2L, 10L, -3))
                .isInstanceOf(IllegalArgumentException.class);

        verify(stockRepository, never()).save(any());
        verify(stockMovementRepository, never()).save(any());
        verifyNoInteractions(warehouseRepository, productRepository, stockRepository, stockMovementRepository);
    }

    @Test
    void transferToSameWarehouseThrowsIllegalArgumentExceptionAndNeverSaves() {
        assertThatThrownBy(() -> stockService.transferStock(1L, 1L, 10L, 5))
                .isInstanceOf(IllegalArgumentException.class);

        verify(stockRepository, never()).save(any());
        verify(stockMovementRepository, never()).save(any());
        verifyNoInteractions(warehouseRepository, productRepository, stockRepository, stockMovementRepository);
    }

    @Test
    void transferWithInsufficientStockThrowsInsufficientStockExceptionAndNeverSaves() {
        Stock sourceStock = new Stock(merkezDepo, product, 4);

        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(merkezDepo));
        when(warehouseRepository.findById(2L)).thenReturn(Optional.of(subeDepo));
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(stockRepository.findByWarehouseIdAndProductId(1L, 10L)).thenReturn(Optional.of(sourceStock));

        assertThatThrownBy(() -> stockService.transferStock(1L, 2L, 10L, 10))
                .isInstanceOf(InsufficientStockException.class);

        assertThat(sourceStock.getQuantity()).isEqualTo(4);
        verify(stockRepository, never()).save(any());
        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    void removeStock_validQuantity_decreasesStockAndSavesOutMovement() {
        Stock existingStock = new Stock(merkezDepo, product, 25);
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(merkezDepo));
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(stockRepository.findByWarehouseIdAndProductId(1L, 10L)).thenReturn(Optional.of(existingStock));
        when(stockRepository.save(any(Stock.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

        StockMovement result = stockService.removeStock(1L, 10L, 10);

        assertThat(existingStock.getQuantity()).isEqualTo(15);
        verify(stockRepository).save(existingStock);

        ArgumentCaptor<StockMovement> movementCaptor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(movementCaptor.capture());

        StockMovement savedMovement = movementCaptor.getValue();
        assertThat(savedMovement.getMovementType()).isEqualTo(MovementType.OUT);
        assertThat(savedMovement.getSourceWarehouse()).isEqualTo(merkezDepo);
        assertThat(savedMovement.getTargetWarehouse()).isNull();
        assertThat(savedMovement.getProduct()).isEqualTo(product);
        assertThat(savedMovement.getQuantity()).isEqualTo(10);
        assertThat(result).isEqualTo(savedMovement);
    }

    @Test
    void removeStock_insufficientStock_throwsInsufficientStockException() {
        Stock existingStock = new Stock(merkezDepo, product, 5);
        when(warehouseRepository.findById(1L)).thenReturn(Optional.of(merkezDepo));
        when(productRepository.findById(10L)).thenReturn(Optional.of(product));
        when(stockRepository.findByWarehouseIdAndProductId(1L, 10L)).thenReturn(Optional.of(existingStock));

        assertThatThrownBy(() -> stockService.removeStock(1L, 10L, 12))
                .isInstanceOf(InsufficientStockException.class);

        assertThat(existingStock.getQuantity()).isEqualTo(5);
        verify(stockRepository, never()).save(any());
        verify(stockMovementRepository, never()).save(any());
    }
}
