package io.github.ricewines.inventory.controller;

import io.github.ricewines.inventory.common.ApiResponse;
import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.Views;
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
 *
 * @author 池老师
 */
@RestController
@RequestMapping("/api/temporal")
public class TemporalController {
    private final TemporalService temporal;

    public TemporalController(TemporalService temporal) {
        this.temporal = temporal;
    }

    /** 某时点全部在册物品。 */
    @GetMapping("/items")
    public ApiResponse<List<Views.ItemAsOfView>> itemsAsOf(@RequestParam String asOf) {
        return ApiResponse.ok(temporal.itemsAsOf(requireDate(asOf, "asOf")));
    }

    /** 某时点单品。 */
    @GetMapping("/items/{id}")
    public ApiResponse<Views.ItemAsOfView> itemAsOf(@PathVariable Long id, @RequestParam String asOf) {
        return ApiResponse.ok(temporal.itemAsOf(id, requireDate(asOf, "asOf")));
    }

    /** 物品历史版本。 */
    @GetMapping("/items/{id}/history")
    public ApiResponse<List<Views.ItemHistoryView>> itemHistory(@PathVariable Long id) {
        return ApiResponse.ok(temporal.itemHistory(id));
    }

    /** 某时点位置树。 */
    @GetMapping("/locations/tree")
    public ApiResponse<List<Views.LocationNodeView>> locationTreeAsOf(@RequestParam String asOf) {
        return ApiResponse.ok(temporal.locationTreeAsOf(requireDate(asOf, "asOf")));
    }

    /** 某时点配置字典。 */
    @GetMapping("/config")
    public ApiResponse<Map<String, String>> configAsOf(@RequestParam String asOf) {
        return ApiResponse.ok(temporal.configAsOf(requireDate(asOf, "asOf")));
    }

    /** 配置历史版本。 */
    @GetMapping("/config/{key}/history")
    public ApiResponse<List<Views.ConfigHistoryView>> configHistory(@PathVariable String key) {
        return ApiResponse.ok(temporal.configHistory(key));
    }

    /** 预测快照。 */
    @GetMapping("/consumption/{itemId}/snapshots")
    public ApiResponse<List<Views.ConsumptionSnapshotView>> snapshots(@PathVariable Long itemId,
                                                                      @RequestParam(required = false) String from,
                                                                      @RequestParam(required = false) String to) {
        LocalDate f = DateSupport.parseDate(from);
        LocalDate t = DateSupport.parseDate(to);
        return ApiResponse.ok(temporal.consumptionSnapshots(itemId, f, t));
    }

    /** 解析并校验日期参数。 */
    private static LocalDate requireDate(String value, String name) {
        LocalDate d = DateSupport.parseDate(value);
        if (d == null) throw AppError.of("E1000", name + " 不能为空，格式 yyyy-MM-dd");
        return d;
    }
}
