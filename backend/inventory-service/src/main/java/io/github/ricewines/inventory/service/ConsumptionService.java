package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.Entities;
import io.github.ricewines.inventory.domain.ForecastMath;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.repository.ConsumptionRepository;
import io.github.ricewines.inventory.repository.ItemRepository;
import io.github.ricewines.inventory.repository.ReminderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 消耗预测服务（FR-J）：
 * R = 窗口内出库总量 / 窗口天数；D_left = floor(qty / R)；
 * 触发条件 = 样本数 >= N_min 且 R > 0 且 D_left <= L。
 *
 * 分层约定：jOOQ 访问由 ConsumptionRepository / ItemRepository / ReminderRepository 承担，
 * 计算中间结果统一用 ForecastView POJO，不再使用 Map。
 *
 * @author 池老师
 */
@Service
public class ConsumptionService {
    private final ItemRepository items;           // 物品数据访问
    private final ConsumptionRepository consumption; // 消耗画像数据访问
    private final ReminderRepository reminders;   // 提醒数据访问
    private final ConfigService cfg;              // 口径配置
    private final TemporalService temporal;       // 预测快照

    public ConsumptionService(ItemRepository items, ConsumptionRepository consumption,
                              ReminderRepository reminders, ConfigService cfg,
                              TemporalService temporal) {
        this.items = items;
        this.consumption = consumption;
        this.reminders = reminders;
        this.cfg = cfg;
        this.temporal = temporal;
    }

    /** 单品实时预测（不写缓存）。 */
    public Views.ForecastView forecast(Long itemId) {
        var item = items.findById(itemId)
                .orElseThrow(() -> AppError.of("E2000", "物品不存在: " + itemId));
        return compute(item, currentAlertDays(itemId));
    }

    /** 采购预测看板：全部 active 物品按预计耗尽日升序。 */
    public List<Views.ForecastView> forecastBoard() {
        // 1. 逐物品计算预测
        List<Views.ForecastView> out = items.findActive().stream()
                .map(it -> compute(it, currentAlertDays(it.id())))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        // 2. 按预计耗尽日升序，null 排末尾（与原 Map 排序口径一致）
        out.sort((a, b) -> {
            String da = a.predictedEmptyDate();
            String db = b.predictedEmptyDate();
            if (da == null && db == null) return 0;
            if (da == null) return 1;
            if (db == null) return -1;
            return da.compareTo(db);
        });
        return out;
    }

    /** 预测补货 + 阈值补货合并去重。 */
    public List<Views.RestockView> mergedRestock() {
        Map<Long, Views.RestockView> merged = new LinkedHashMap<>();
        // 1. 逐物品判断阈值路径与预测路径
        for (var it : items.findActive()) {
            Views.RestockView row = null;
            List<String> sources = new ArrayList<>();
            // 阈值路径：数量 < 安全库存才进补货清单，等于安全库存视为正常（口径与库存分级一致）
            if (it.lowStock() != null && it.qty().compareTo(it.lowStock()) < 0) {
                row = base(it);
                sources.add("threshold");
            }
            // 预测路径
            var fc = compute(it, currentAlertDays(it.id()));
            if ("predicted".equals(fc.status())) {
                if (row == null) row = base(it);
                sources.add("predicted");
                row = new Views.RestockView(row.itemId(), row.name(), row.qty(), row.unit(),
                        row.locationCode(), fc.daysLeft(), fc.predictedEmptyDate(), fc.dailyRate(),
                        sources, row.suggestedQty());
            }
            if (row != null) {
                // 统一用维护的 sources 列表重建行（阈值路径 base 的 sources 为空），建议量缺省归零
                BigDecimal sug = row.suggestedQty() == null ? BigDecimal.ZERO : row.suggestedQty();
                row = new Views.RestockView(row.itemId(), row.name(), row.qty(), row.unit(),
                        row.locationCode(), row.daysLeft(), row.predictedEmptyDate(),
                        row.dailyRate(), sources, sug);
                merged.put(it.id(), row);
            }
        }
        return new ArrayList<>(merged.values());
    }

    /** 单品重算并写缓存 + 生成预测提醒（同日去重）。 */
    @Transactional
    public Views.ForecastView recalc(Long itemId) {
        var item = items.findById(itemId)
                .orElseThrow(() -> AppError.of("E2000", "物品不存在: " + itemId));
        int alert = currentAlertDays(itemId);
        Views.ForecastView fc = compute(item, alert);
        consumption.upsertProfile(itemId, fc, alert, LocalDateTime.now());
        // 每日预测快照（业务日期维度），保留预测历史
        temporal.saveConsumptionSnapshot(itemId, fc, alert);
        if ("predicted".equals(fc.status())) {
            createPredictedReminderIfAbsent(itemId, fc);
        }
        return fc;
    }

    /** 全量重算（定时巡检 / 启动补算），按 last_scan_date 幂等。 */
    @Transactional
    public Views.RecalcResultView recalcAll(String trigger) {
        LocalDate today = LocalDate.now();
        String last = cfg.get("last_scan_date");
        // 1. 当日已巡检，幂等跳过
        if ("scheduled".equals(trigger) && today.toString().equals(last)) {
            return new Views.RecalcResultView(0, 0, 1, today.toString());
        }
        // 2. 逐物品重算
        var all = items.findActive();
        int predicted = 0;
        for (var it : all) {
            int alert = currentAlertDays(it.id());
            Views.ForecastView fc = compute(it, alert);
            consumption.upsertProfile(it.id(), fc, alert, LocalDateTime.now());
            // 每日预测快照（业务日期维度），保留预测历史
            temporal.saveConsumptionSnapshot(it.id(), fc, alert);
            if ("predicted".equals(fc.status())) {
                predicted++;
                createPredictedReminderIfAbsent(it.id(), fc);
            }
        }
        cfg.set("last_scan_date", today.toString());
        return new Views.RecalcResultView(all.size(), predicted, 0, today.toString());
    }

    /** 处理预测项：purchased 重置画像 / ignored / deferred。 */
    @Transactional
    public void handle(Long itemId, String action) {
        if (action == null) throw AppError.of("E1000", "缺少处理动作");
        LocalDateTime now = LocalDateTime.now();
        switch (action) {
            case "purchased" -> {
                // 采购入库后重置画像缓存，由下一次出库重新积累样本
                consumption.deleteProfile(itemId);
                reminders.markHandled(itemId, "predicted_restock", now);
            }
            case "ignored", "deferred" -> reminders.markHandled(itemId, "predicted_restock", now);
            default -> throw AppError.of("E1000", "未知处理动作: " + action);
        }
    }

    /** 设置单品提醒提前量 L（覆盖全局），并触发重算。 */
    @Transactional
    public void setAlertDays(Long itemId, Integer days) {
        if (days == null || days < 0) throw AppError.of("E1000", "提前量须为非负整数");
        consumption.setAlertDays(itemId, days);
        recalc(itemId);
    }

    // ==================== 计算核心 ====================

    /** 单品预测计算：基于窗口出库流水与配置口径，返回 ForecastView POJO。 */
    private Views.ForecastView compute(Entities.Item item, int alertDays) {
        // 1. 读取口径参数
        int window = cfg.integer("consumption_window_days", 90);
        int minSamples = cfg.integer("consumption_min_samples", 3);
        LocalDate today = LocalDate.now();
        // 2. 业务时间窗口：按 biz_date（可回填）统计，而不是系统写入时间
        LocalDate since = today.minusDays(window);
        var outs = consumption.findOutTxnsSince(item.id(), since);
        // 3. 统计样本数、出库总量与首个出库日
        int sampleCount = outs.size();
        BigDecimal totalConsumed = BigDecimal.ZERO;
        LocalDate firstOutDate = null;
        for (var t : outs) {
            totalConsumed = totalConsumed.add(t.qtyDelta().abs());
            if (firstOutDate == null && t.bizDate() != null) {
                firstOutDate = t.bizDate();
            }
        }
        // 4. 窗口天数：首个出库日到今天的跨度，限制在 [1, window]
        int windowDays;
        if (firstOutDate == null) {
            windowDays = 0;
        } else {
            long diff = ChronoUnit.DAYS.between(firstOutDate, today);
            windowDays = (int) Math.max(1, Math.min(window, diff));
        }
        // 5. 调用纯计算核心
        ForecastMath.Result r = ForecastMath.calculate(
                item.qty(), item.lowStock(), item.targetStock(),
                sampleCount, totalConsumed, windowDays, minSamples, alertDays, today);
        // 6. 组装 ForecastView POJO
        return new Views.ForecastView(
                item.id(), item.name(), item.qty(), item.unit(), item.locationCode(),
                r.sampleCount(), r.totalConsumed(), r.windowDays(), r.dailyRate(),
                r.daysLeft(), r.predictedEmptyDate() == null ? null : r.predictedEmptyDate().toString(),
                r.suggestedQty(), alertDays, r.status(), r.reason());
    }

    /** 构造补货行的基础视图（阈值路径复用）。 */
    private Views.RestockView base(Entities.Item item) {
        return new Views.RestockView(item.id(), item.name(), item.qty(), item.unit(),
                item.locationCode(), null, null, null, new ArrayList<>(), null);
    }

    /** 读取单品提醒提前量 L（画像覆盖值，否则全局默认）。 */
    private int currentAlertDays(Long itemId) {
        Integer override = consumption.findAlertDays(itemId);
        return override != null ? override : cfg.integer("consumption_alert_days", 7);
    }

    /** 生成预测提醒（同自然日同物品仅 1 条）。 */
    private void createPredictedReminderIfAbsent(Long itemId, Views.ForecastView fc) {
        LocalDate today = LocalDate.now();
        if (reminders.hasPendingOnDate(itemId, "predicted_restock", today)) return;
        LocalDate dueDate = fc.predictedEmptyDate() == null ? null : LocalDate.parse(fc.predictedEmptyDate());
        reminders.insertPredicted(itemId, "warn", dueDate);
    }
}
