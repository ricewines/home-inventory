package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.service.TemporalService;
import io.github.ricewines.inventory.util.DateSupport;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 时态查询接口（双时间维度）：
 * <ul>
 *   <li>系统时间历史：/temporal/items/{id}/history、/temporal/config/{key}/history；</li>
 *   <li>业务时点回看：/temporal/items?asOf=、/temporal/items/{id}?asOf=、/temporal/locations/tree?asOf=、/temporal/config?asOf=；</li>
 *   <li>预测快照：/temporal/consumption/{itemId}/snapshots?from=&amp;to=。</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/temporal")
public class TemporalController {
    private final TemporalService temporal;

    public TemporalController(TemporalService temporal) {
        this.temporal = temporal;
    }

    @GetMapping("/items")
    public ApiResponse<List<Map<String, Object>>> itemsAsOf(@RequestParam String asOf) {
        return ApiResponse.ok(temporal.itemsAsOf(requireDate(asOf, "asOf")));
    }

    @GetMapping("/items/{id}")
    public ApiResponse<Map<String, Object>> itemAsOf(@PathVariable Long id, @RequestParam String asOf) {
        return ApiResponse.ok(temporal.itemAsOf(id, requireDate(asOf, "asOf")));
    }

    @GetMapping("/items/{id}/history")
    public ApiResponse<List<Map<String, Object>>> itemHistory(@PathVariable Long id) {
        return ApiResponse.ok(temporal.itemHistory(id));
    }

    @GetMapping("/locations/tree")
    public ApiResponse<List<Map<String, Object>>> locationTreeAsOf(@RequestParam String asOf) {
        return ApiResponse.ok(temporal.locationTreeAsOf(requireDate(asOf, "asOf")));
    }

    @GetMapping("/config")
    public ApiResponse<Map<String, String>> configAsOf(@RequestParam String asOf) {
        return ApiResponse.ok(temporal.configAsOf(requireDate(asOf, "asOf")));
    }

    @GetMapping("/config/{key}/history")
    public ApiResponse<List<Map<String, Object>>> configHistory(@PathVariable String key) {
        return ApiResponse.ok(temporal.configHistory(key));
    }

    @GetMapping("/consumption/{itemId}/snapshots")
    public ApiResponse<List<Map<String, Object>>> snapshots(@PathVariable Long itemId,
                                                            @RequestParam(required = false) String from,
                                                            @RequestParam(required = false) String to) {
        LocalDate f = DateSupport.parseDate(from);
        LocalDate t = DateSupport.parseDate(to);
        return ApiResponse.ok(temporal.consumptionSnapshots(itemId, f, t));
    }

    private static LocalDate requireDate(String value, String name) {
        LocalDate d = DateSupport.parseDate(value);
        if (d == null) throw AppError.of("E1000", name + " 不能为空，格式 yyyy-MM-dd");
        return d;
    }
}
