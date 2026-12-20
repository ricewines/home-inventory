package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.service.ConfigService;
import io.github.ricewines.inventory.service.InventoryService;
import io.github.ricewines.inventory.service.OperationService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 系统类接口：临期看板、资产汇总、分类、配置、提醒、备份。
 *
 * @author 池老师
 */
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

    /** 临期看板。 */
    @GetMapping("/expiry/board")
    public ApiResponse<Views.ExpiryBoardView> expiryBoard() {
        return ApiResponse.ok(inventory.expiryBoard());
    }

    /** 资产汇总。 */
    @GetMapping("/assets/summary")
    public ApiResponse<Views.AssetSummaryView> assetSummary() {
        return ApiResponse.ok(inventory.assetSummary());
    }

    /** 分类字典。 */
    @GetMapping("/categories")
    public ApiResponse<List<Views.CategoryView>> categories() {
        return ApiResponse.ok(operation.categories());
    }

    /** 待处理提醒。 */
    @GetMapping("/reminders")
    public ApiResponse<List<Views.ReminderView>> reminders() {
        return ApiResponse.ok(operation.pendingReminders());
    }

    /** 配置字典（key-value 结构保留 Map）。 */
    @GetMapping("/config")
    public ApiResponse<Map<String, String>> config() {
        return ApiResponse.ok(config.all());
    }

    /** 写入配置。 */
    @PutMapping("/config/{key}")
    public ApiResponse<Void> setConfig(@PathVariable String key, @RequestBody Map<String, String> body) {
        config.set(key, body.get("value"));
        return ApiResponse.ok(null);
    }

    /** 全量备份导出。 */
    @GetMapping("/backup/export")
    public ApiResponse<Views.BackupExportView> exportAll() {
        return ApiResponse.ok(operation.exportAll());
    }

    /** 合并导入。 */
    @PostMapping("/backup/import")
    public ApiResponse<Views.ImportResultView> importData(@RequestBody Map<String, Object> payload) {
        return ApiResponse.ok(operation.importData(payload));
    }
}
