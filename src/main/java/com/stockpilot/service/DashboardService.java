package com.stockpilot.service;

import com.stockpilot.dto.DashboardSummaryDto;
import com.stockpilot.entity.Product;
import com.stockpilot.entity.StockMovement;
import com.stockpilot.entity.enums.PurchaseOrderStatus;
import com.stockpilot.entity.enums.SalesOrderStatus;
import com.stockpilot.entity.enums.ShipmentStatus;
import com.stockpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final ProductRepository productRepository;
    private final WarehouseRepository warehouseRepository;
    private final StockBalanceRepository stockBalanceRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SalesOrderRepository salesOrderRepository;
    private final ShipmentRepository shipmentRepository;
    private final StockService stockService;

    @Transactional(readOnly = true)
    public DashboardSummaryDto getDashboardSummary() {
        long totalProducts = productRepository.countByActiveTrue();
        long totalWarehouses = warehouseRepository.countByActiveTrue();
        long totalStockQty = stockBalanceRepository.sumTotalQuantity();
        List<Product> lowStockProducts = stockService.getLowStockProducts();

        long openPoCount = purchaseOrderRepository.countByStatus(PurchaseOrderStatus.DRAFT)
                + purchaseOrderRepository.countByStatus(PurchaseOrderStatus.APPROVED);

        long openSoCount = salesOrderRepository.countByStatus(SalesOrderStatus.DRAFT)
                + salesOrderRepository.countByStatus(SalesOrderStatus.APPROVED);

        long activeShipmentsCount = shipmentRepository.countByStatus(ShipmentStatus.PREPARING)
                + shipmentRepository.countByStatus(ShipmentStatus.IN_TRANSIT);

        List<StockMovement> recentMovements = stockService.findRecentMovements();

        return new DashboardSummaryDto(
                totalProducts,
                totalWarehouses,
                totalStockQty,
                lowStockProducts,
                openPoCount,
                openSoCount,
                activeShipmentsCount,
                recentMovements
        );
    }
}
