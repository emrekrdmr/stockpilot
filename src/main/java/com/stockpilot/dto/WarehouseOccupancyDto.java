package com.stockpilot.dto;

public record WarehouseOccupancyDto(
        Long warehouseId,
        String warehouseCode,
        String warehouseName,
        Integer capacity,
        long currentStock,
        double occupancyPercent,
        boolean capacityDefined,
        String unitBreakdown
) {
}
