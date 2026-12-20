package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.service.InventoryService;
import io.github.ricewines.inventory.service.OperationService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 物品台账与库存接口（FR-A / FR-C / FR-F）。
 *
 * @author 池老师
 */
@RestController
@RequestMapping("/api")
public class ItemController {
    private final InventoryService inventory;
    private final OperationService operation;

    public ItemController(InventoryService inventory, OperationService operation) {
        this.inventory = inventory;
        this.operation = operation;
    }

    /** 分页查询物品列表。 */
    @GetMapping("/items")
    public ApiResponse<Views.ItemPageView> list(@RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) Long categoryId,
                                                @RequestParam(required = false) String locationCode,
                                                @RequestParam(required = false) String status,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(inventory.listItems(keyword, categoryId, locationCode, status, page, size));
    }

    /** 新增物品。 */
    @PostMapping("/items")
    public ApiResponse<Views.ItemView> create(@RequestBody Dtos.ItemCreate in) {
        return ApiResponse.ok(inventory.addItem(in));
    }

    /** 物品详情。 */
    @GetMapping("/items/{id}")
    public ApiResponse<Views.ItemView> detail(@PathVariable Long id) {
        return ApiResponse.ok(inventory.snapshot(id));
    }

    /** 编辑物品。 */
    @PatchMapping("/items/{id}")
    public ApiResponse<Views.ItemView> update(@PathVariable Long id, @RequestBody Dtos.ItemPatch in) {
        return ApiResponse.ok(inventory.editItem(id, in));
    }

    /** 归档物品。 */
    @DeleteMapping("/items/{id}")
    public ApiResponse<Void> archive(@PathVariable Long id) {
        inventory.archiveItem(id);
        return ApiResponse.ok(null);
    }

    /** 库存调整。 */
    @PostMapping("/items/{id}/stock")
    public ApiResponse<Void> adjustStock(@PathVariable Long id, @RequestBody Dtos.StockInput in) {
        inventory.adjustStock(id, in);
        return ApiResponse.ok(null);
    }

    /** 物品流水。 */
    @GetMapping("/items/{id}/txns")
    public ApiResponse<List<Views.TxnView>> txns(@PathVariable Long id) {
        return ApiResponse.ok(inventory.txns(id, 200));
    }

    /** 采购入库。 */
    @PostMapping("/items/{id}/purchase")
    public ApiResponse<Views.PurchaseResultView> purchase(@PathVariable Long id,
                                                          @RequestBody Dtos.PurchaseInput in) {
        return ApiResponse.ok(operation.purchase(id, in));
    }

    /** 临期处理。 */
    @PostMapping("/items/{id}/expiry-handle")
    public ApiResponse<Views.ExpiryHandleResultView> handleExpiry(@PathVariable Long id,
                                                                  @RequestBody Dtos.ExpiryHandleInput in) {
        return ApiResponse.ok(operation.handleExpiry(id, in.action(), in.qty(), in.bizDate()));
    }

    /** 关键字检索。 */
    @GetMapping("/search")
    public ApiResponse<List<Views.ItemView>> search(@RequestParam String keyword) {
        return ApiResponse.ok(inventory.search(keyword));
    }

    /** 最近流水。 */
    @GetMapping("/txns")
    public ApiResponse<List<Views.TxnView>> recentTxns(@RequestParam(required = false) Long itemId,
                                                       @RequestParam(defaultValue = "100") int limit) {
        return ApiResponse.ok(inventory.txns(itemId, limit));
    }
}
