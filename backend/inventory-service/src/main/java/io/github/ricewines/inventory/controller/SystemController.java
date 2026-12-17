package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.service.ConfigService;
import io.github.ricewines.inventory.service.InventoryService;
import io.github.ricewines.inventory.service.OperationService;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 系统类接口：临期看板、资产汇总、分类、配置、提醒、备份。 */
@RestController
@RequestMapping("/api")
public class SystemController {
    private final InventoryService inventory;
    private final OperationService operation;
    private final ConfigService config;

    public SystemController(InventoryService inventory, OperationService operation, ConfigService config) {
        this.inventory = inventory;
        this.operation = operation;
        this.config = config;
    }

    @GetMapping("/expiry/board")
    public ApiResponse<Map<String, Object>> expiryBoard() {
        return ApiResponse.ok(inventory.expiryBoard());
    }

    @GetMapping("/assets/summary")
    public ApiResponse<Map<String, Object>> assetSummary() {
        return ApiResponse.ok(inventory.assetSummary());
    }

    @GetMapping("/categories")
    public ApiResponse<List<Map<String, Object>>> categories() {
        return ApiResponse.ok(operation.categories());
    }

    @GetMapping("/reminders")
    public ApiResponse<List<Map<String, Object>>> reminders() {
        return ApiResponse.ok(operation.pendingReminders());
    }

    @GetMapping("/config")
    public ApiResponse<Map<String, String>> config() {
        return ApiResponse.ok(config.all());
    }

    @PutMapping("/config/{key}")
    public ApiResponse<Void> setConfig(@PathVariable String key, @RequestBody Map<String, String> body) {
        config.set(key, body.get("value"));
        return ApiResponse.ok(null);
    }

    @GetMapping("/backup/export")
    public ApiResponse<Map<String, Object>> exportAll() {
        return ApiResponse.ok(operation.exportAll());
    }

    @PostMapping("/backup/import")
    @SuppressWarnings("unchecked")
    public ApiResponse<Map<String, Object>> importData(@RequestBody Map<String, Object> payload) {
        return ApiResponse.ok(operation.importData(payload));
    }
}
