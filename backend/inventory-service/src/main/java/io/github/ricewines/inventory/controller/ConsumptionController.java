package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.service.ConsumptionService;
import io.github.ricewines.inventory.service.InventoryService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 消耗预测与补货接口（FR-J / FR-F）。 */
@RestController
@RequestMapping("/api")
public class ConsumptionController {
    private final ConsumptionService consumption;
    private final InventoryService inventory;

    public ConsumptionController(ConsumptionService consumption, InventoryService inventory) {
        this.consumption = consumption;
        this.inventory = inventory;
    }

    @GetMapping("/consumption/forecast")
    public ApiResponse<List<Map<String, Object>>> forecastBoard() {
        return ApiResponse.ok(consumption.forecastBoard());
    }

    @GetMapping("/consumption/{itemId}")
    public ApiResponse<Map<String, Object>> forecast(@PathVariable Long itemId) {
        return ApiResponse.ok(consumption.forecast(itemId));
    }

    @PostMapping("/consumption/recalc")
    public ApiResponse<Map<String, Object>> recalc(@RequestParam(defaultValue = "manual") String trigger) {
        return ApiResponse.ok(consumption.recalcAll(trigger));
    }

    @PostMapping("/consumption/{itemId}/handle")
    public ApiResponse<Void> handle(@PathVariable Long itemId, @RequestBody Dtos.ForecastHandleInput in) {
        consumption.handle(itemId, in.action());
        return ApiResponse.ok(null);
    }

    @PatchMapping("/consumption/{itemId}/alert-days")
    public ApiResponse<Void> alertDays(@PathVariable Long itemId, @RequestBody Dtos.AlertDaysInput in) {
        consumption.setAlertDays(itemId, in.days());
        return ApiResponse.ok(null);
    }

    /** 合并补货清单：阈值路径 + 预测路径去重。 */
    @GetMapping("/restock")
    public ApiResponse<List<Map<String, Object>>> restock() {
        return ApiResponse.ok(consumption.mergedRestock());
    }

    /** 仅阈值路径（低库存）。 */
    @GetMapping("/restock/threshold")
    public ApiResponse<List<Map<String, Object>>> thresholdRestock() {
        return ApiResponse.ok(inventory.restockList());
    }
}
