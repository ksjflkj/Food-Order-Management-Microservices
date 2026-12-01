package com.foodorder.product.controller;

import com.foodorder.common.result.Result;
import com.foodorder.product.dto.PartialStockRestoreDTO;
import com.foodorder.product.service.impl.PartialStockRestoreService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/product/stock")
public class InternalPartialStockController {
    private final PartialStockRestoreService stocks;

    public InternalPartialStockController(PartialStockRestoreService stocks) {
        this.stocks = stocks;
    }

    @PostMapping("/restore-partial")
    public Result<String> restore(@Valid @RequestBody PartialStockRestoreDTO command) {
        stocks.restore(command);
        return Result.successMessage("单笔售后库存已恢复");
    }
}
