package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.service.ConsumptionService;
import io.github.ricewines.inventory.service.InventoryService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 消耗预测与补货接口（FR-J / FR-F）。
 *
 * @author 池老师
 */
@RestController
@RequestMapping("/api")
public class ConsumptionController {
    private final ConsumptionService consumption;
    private final InventoryService inventory;

    public ConsumptionController(ConsumptionService consumption, InventoryService inventory) {
        this.consumption = consumption;
        this.inventory = inventory;
    }

    /** 预测看板。 */
    @GetMapping("/consumption/forecast")
    public ApiResponse<List<Views.ForecastView>> forecastBoard() {
        return ApiResponse.ok(consumption.forecastBoard());
    }

    /** 单品预测。 */
    @GetMapping("/consumption/{itemId}")
    public ApiResponse<Views.ForecastView> forecast(@PathVariable Long itemId) {
        return ApiResponse.ok(consumption.forecast(itemId));
    }

    /** 全量重算。 */
    @PostMapping("/consumption/recalc")
    public ApiResponse<Views.RecalcResultView> recalc(@RequestParam(defaultValue = "manual") String trigger) {
        return ApiResponse.ok(consumption.recalcAll(trigger));
    }

    /** 处理预测项。 */
    @PostMapping("/consumption/{itemId}/handle")
    public ApiResponse<Void> handle(@PathVariable Long itemId, @RequestBody Dtos.ForecastHandleInput in) {
        consumption.handle(itemId, in.action());
        return ApiResponse.ok(null);
    }

    /** 设置提醒提前量。 */
    @PatchMapping("/consumption/{itemId}/alert-days")
    public ApiResponse<Void> alertDays(@PathVariable Long itemId, @RequestBody Dtos.AlertDaysInput in) {
        consumption.setAlertDays(itemId, in.days());
        return ApiResponse.ok(null);
    }

    /** 合并补货清单：阈值路径 + 预测路径去重。 */
    @GetMapping("/restock")
    public ApiResponse<List<Views.RestockView>> restock() {
        return ApiResponse.ok(consumption.mergedRestock());
    }

    /** 仅阈值路径（低库存）。 */
    @GetMapping("/restock/threshold")
    public ApiResponse<List<Views.ItemView>> thresholdRestock() {
        return ApiResponse.ok(inventory.restockList());
    }
}
