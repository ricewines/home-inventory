package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.service.InventoryService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 五级位置接口（FR-B）：位置树、新增、改名、删除、按位置查物品。 */
@RestController
@RequestMapping("/api/locations")
public class LocationController {
    private final InventoryService inventory;

    public LocationController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/tree")
    public ApiResponse<List<Map<String, Object>>> tree() {
        return ApiResponse.ok(inventory.locationTree());
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> treeAlias() {
        return ApiResponse.ok(inventory.locationTree());
    }

    @PostMapping
    public ApiResponse<Map<String, Object>> create(@RequestBody Dtos.LocationCreate in) {
        return ApiResponse.ok(inventory.createLocation(in));
    }

    @PatchMapping("/{code}")
    public ApiResponse<Void> rename(@PathVariable String code, @RequestBody Dtos.RenameInput in) {
        inventory.renameLocation(code, in.name());
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/{code}")
    public ApiResponse<Void> remove(@PathVariable String code) {
        inventory.removeLocation(code);
        return ApiResponse.ok(null);
    }

    @GetMapping("/{code}/items")
    public ApiResponse<List<Map<String, Object>>> items(@PathVariable String code) {
        return ApiResponse.ok(inventory.locationItems(code));
    }
}
