package com.stockpilot.dto;

import java.math.BigDecimal;

public record OrderItemRequest(
        Long productId,
        Long zoneId,
        Integer quantity,
        BigDecimal unitPrice
) {
}
