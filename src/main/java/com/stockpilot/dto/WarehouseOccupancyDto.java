package com.stockpilot.dto;

public record WarehouseOccupancyDto(
        Long warehouseId,
        String warehouseCode,
        String warehouseName,
        Integer capacity,
        boolean capacityDefined,
        String unitBreakdown
) {
}
