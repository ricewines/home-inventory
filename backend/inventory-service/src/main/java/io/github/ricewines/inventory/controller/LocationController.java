package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.service.InventoryService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 五级位置接口（FR-B）：位置树、新增、改名、删除、按位置查物品。
 *
 * @author 池老师
 */
@RestController
@RequestMapping("/api/locations")
public class LocationController {
    private final InventoryService inventory;

    public LocationController(InventoryService inventory) {
        this.inventory = inventory;
    }

    /** 位置树。 */
    @GetMapping("/tree")
    public ApiResponse<List<Views.LocationNodeView>> tree() {
        return ApiResponse.ok(inventory.locationTree());
    }

    /** 位置树（别名）。 */
    @GetMapping
    public ApiResponse<List<Views.LocationNodeView>> treeAlias() {
        return ApiResponse.ok(inventory.locationTree());
    }

    /** 新增位置。 */
    @PostMapping
    public ApiResponse<Views.LocationNodeView> create(@RequestBody Dtos.LocationCreate in) {
        return ApiResponse.ok(inventory.createLocation(in));
    }

    /** 重命名位置。 */
    @PatchMapping("/{code}")
    public ApiResponse<Void> rename(@PathVariable String code, @RequestBody Dtos.RenameInput in) {
        inventory.renameLocation(code, in.name());
        return ApiResponse.ok(null);
    }

    /** 删除位置。 */
    @DeleteMapping("/{code}")
    public ApiResponse<Void> remove(@PathVariable String code) {
        inventory.removeLocation(code);
        return ApiResponse.ok(null);
    }

    /** 按位置查物品。 */
    @GetMapping("/{code}/items")
    public ApiResponse<List<Views.ItemView>> items(@PathVariable String code) {
        return ApiResponse.ok(inventory.locationItems(code));
    }
}
