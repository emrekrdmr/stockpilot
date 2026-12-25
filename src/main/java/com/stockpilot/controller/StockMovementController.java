package com.stockpilot.controller;

import com.stockpilot.service.StockService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/stock-movements")
@RequiredArgsConstructor
public class StockMovementController {

    private final StockService stockService;

    @GetMapping
    public String listMovements(Model model) {
        model.addAttribute("movements", stockService.findAllMovements());
        return "stock-movements";
    }
}
