package com.stockpilot.dto;

import com.stockpilot.entity.Product;
import com.stockpilot.entity.StockMovement;

import java.util.List;

public record DashboardSummaryDto(
        long totalProducts,
        long totalWarehouses,
        long totalStockQuantity,
        List<Product> lowStockProducts,
        long openPurchaseOrdersCount,
        long openSalesOrdersCount,
        long activeShipmentsCount,
        List<StockMovement> recentMovements
) {
}
