package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.service.InventoryService;
import io.github.ricewines.inventory.service.OperationService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 物品台账与库存接口（FR-A / FR-C / FR-F）。 */
@RestController
@RequestMapping("/api")
public class ItemController {
    private final InventoryService inventory;
    private final OperationService operation;

    public ItemController(InventoryService inventory, OperationService operation) {
        this.inventory = inventory;
        this.operation = operation;
    }

    @GetMapping("/items")
    public ApiResponse<Map<String, Object>> list(@RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) Long categoryId,
                                                 @RequestParam(required = false) String locationCode,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(defaultValue = "1") int page,
                                                 @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(inventory.listItems(keyword, categoryId, locationCode, status, page, size));
    }

    @PostMapping("/items")
    public ApiResponse<Map<String, Object>> create(@RequestBody Dtos.ItemCreate in) {
        return ApiResponse.ok(inventory.addItem(in));
    }

    @GetMapping("/items/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Long id) {
        return ApiResponse.ok(inventory.snapshot(id));
    }

    @PatchMapping("/items/{id}")
    public ApiResponse<Map<String, Object>> update(@PathVariable Long id, @RequestBody Dtos.ItemPatch in) {
        return ApiResponse.ok(inventory.editItem(id, in));
    }

    @DeleteMapping("/items/{id}")
    public ApiResponse<Void> archive(@PathVariable Long id) {
        inventory.archiveItem(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/items/{id}/stock")
    public ApiResponse<Void> adjustStock(@PathVariable Long id, @RequestBody Dtos.StockInput in) {
        inventory.adjustStock(id, in);
        return ApiResponse.ok(null);
    }

    @GetMapping("/items/{id}/txns")
    public ApiResponse<List<Map<String, Object>>> txns(@PathVariable Long id) {
        return ApiResponse.ok(inventory.txns(id, 200));
    }

    @PostMapping("/items/{id}/purchase")
    public ApiResponse<Map<String, Object>> purchase(@PathVariable Long id, @RequestBody Dtos.PurchaseInput in) {
        return ApiResponse.ok(operation.purchase(id, in));
    }

    @PostMapping("/items/{id}/expiry-handle")
    public ApiResponse<Map<String, Object>> handleExpiry(@PathVariable Long id, @RequestBody Dtos.ExpiryHandleInput in) {
        return ApiResponse.ok(operation.handleExpiry(id, in.action(), in.qty(), in.bizDate()));
    }

    @GetMapping("/search")
    public ApiResponse<List<Map<String, Object>>> search(@RequestParam String keyword) {
        return ApiResponse.ok(inventory.search(keyword));
    }

    @GetMapping("/txns")
    public ApiResponse<List<Map<String, Object>>> recentTxns(@RequestParam(required = false) Long itemId,
                                                             @RequestParam(defaultValue = "100") int limit) {
        return ApiResponse.ok(inventory.txns(itemId, limit));
    }
}
