package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.ForecastMath;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.ricewines.inventory.jooq.tables.ConsumptionProfile.CONSUMPTION_PROFILE;
import static io.github.ricewines.inventory.jooq.tables.Item.ITEM;
import static io.github.ricewines.inventory.jooq.tables.Reminder.REMINDER;
import static io.github.ricewines.inventory.jooq.tables.StockTxn.STOCK_TXN;

/**
 * 消耗预测服务（FR-J）：
 * R = 窗口内出库总量 / 窗口天数；D_left = floor(qty / R)；
 * 触发条件 = 样本数 >= N_min 且 R > 0 且 D_left <= L。
 * 口径与 v_consumption_forecast 视图一致。
 */
@Service
public class ConsumptionService {
    private final DSLContext dsl;
    private final ConfigService cfg;
    private final TemporalService temporal;

    public ConsumptionService(DSLContext dsl, ConfigService cfg, TemporalService temporal) {
        this.dsl = dsl;
        this.cfg = cfg;
        this.temporal = temporal;
    }

    /** 单品实时预测（不写缓存）。 */
    public Map<String, Object> forecast(Long itemId) {
        var item = dsl.selectFrom(ITEM).where(ITEM.ID.eq(itemId)).fetchOne();
        if (item == null) throw AppError.of("E2000", "物品不存在: " + itemId);
        return compute(item, currentAlertDays(itemId));
    }

    /** 采购预测看板：全部 active 物品按预计耗尽日升序。 */
    public List<Map<String, Object>> forecastBoard() {
        var items = dsl.selectFrom(ITEM).where(ITEM.STATUS.eq("active")).fetch();
        List<Map<String, Object>> out = new ArrayList<>();
        for (var it : items) {
            out.add(compute(it, currentAlertDays(it.getId())));
        }
        out.sort((a, b) -> {
            Object da = a.get("predictedEmptyDate");
            Object db = b.get("predictedEmptyDate");
            if (da == null && db == null) return 0;
            if (da == null) return 1;
            if (db == null) return -1;
            return da.toString().compareTo(db.toString());
        });
        return out;
    }

    /** 预测补货 + 阈值补货合并去重。 */
    public List<Map<String, Object>> mergedRestock() {
        Map<Long, Map<String, Object>> merged = new LinkedHashMap<>();
        var items = dsl.selectFrom(ITEM).where(ITEM.STATUS.eq("active")).fetch();

        for (var it : items) {
            Map<String, Object> row = null;
            List<String> sources = new ArrayList<>();
            // 阈值路径
            if (it.getLowStock() != null && it.getQty().compareTo(it.getLowStock()) <= 0) {
                row = base(it);
                sources.add("threshold");
            }
            // 预测路径
            var fc = compute(it, currentAlertDays(it.getId()));
            if ("predicted".equals(fc.get("status"))) {
                if (row == null) row = base(it);
                sources.add("predicted");
                row.put("daysLeft", fc.get("daysLeft"));
                row.put("predictedEmptyDate", fc.get("predictedEmptyDate"));
                row.put("dailyRate", fc.get("dailyRate"));
            }
            if (row != null) {
                row.put("sources", sources);
                if (row.get("suggestedQty") == null) {
                    row.put("suggestedQty", BigDecimal.ZERO);
                }
                merged.put(it.getId(), row);
            }
        }
        return new ArrayList<>(merged.values());
    }

    /** 单品重算并写缓存 + 生成预测提醒（同日去重）。 */
    @Transactional
    public Map<String, Object> recalc(Long itemId) {
        var item = dsl.selectFrom(ITEM).where(ITEM.ID.eq(itemId)).fetchOne();
        if (item == null) throw AppError.of("E2000", "物品不存在: " + itemId);
        Map<String, Object> fc = compute(item, currentAlertDays(itemId));
        upsertProfile(itemId, fc, currentAlertDays(itemId));
        if ("predicted".equals(fc.get("status"))) {
            createPredictedReminderIfAbsent(itemId, fc);
        }
        return fc;
    }

    /** 全量重算（定时巡检 / 启动补算），按 last_scan_date 幂等。 */
    @Transactional
    public Map<String, Object> recalcAll(String trigger) {
        LocalDate today = LocalDate.now();
        String last = cfg.get("last_scan_date");
        int skipped = 0;
        if ("scheduled".equals(trigger) && today.toString().equals(last)) {
            // 当日已巡检，幂等跳过
            var skipResult = new LinkedHashMap<String, Object>();
            skipResult.put("updated", 0);
            skipResult.put("predicted", 0);
            skipResult.put("skippedDedup", 1);
            skipResult.put("scanDate", today.toString());
            return skipResult;
        }
        var items = dsl.selectFrom(ITEM).where(ITEM.STATUS.eq("active")).fetch();
        int predicted = 0;
        for (var it : items) {
            int alert = currentAlertDays(it.getId());
            Map<String, Object> fc = compute(it, alert);
            upsertProfile(it.getId(), fc, alert);
            if ("predicted".equals(fc.get("status"))) {
                predicted++;
                createPredictedReminderIfAbsent(it.getId(), fc);
            }
        }
        cfg.set("last_scan_date", today.toString());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("updated", items.size());
        out.put("predicted", predicted);
        out.put("skippedDedup", skipped);
        out.put("scanDate", today.toString());
        return out;
    }

    /** 处理预测项：purchased 重置画像 / ignored / deferred。 */
    @Transactional
    public void handle(Long itemId, String action) {
        if (action == null) throw AppError.of("E1000", "缺少处理动作");
        switch (action) {
            case "purchased" -> {
                // 采购入库后重置画像缓存，由下一次出库重新积累样本
                dsl.deleteFrom(CONSUMPTION_PROFILE).where(CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)).execute();
                markReminderHandled(itemId, "predicted_restock");
            }
            case "ignored" -> markReminderHandled(itemId, "predicted_restock");
            case "deferred" -> markReminderHandled(itemId, "predicted_restock");
            default -> throw AppError.of("E1000", "未知处理动作: " + action);
        }
    }

    /** 设置单品提醒提前量 L（覆盖全局）。 */
    @Transactional
    public void setAlertDays(Long itemId, Integer days) {
        if (days == null || days < 0) throw AppError.of("E1000", "提前量须为非负整数");
        var existing = dsl.selectFrom(CONSUMPTION_PROFILE)
                .where(CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)).fetchOne();
        if (existing == null) {
            dsl.insertInto(CONSUMPTION_PROFILE)
                    .set(CONSUMPTION_PROFILE.ITEM_ID, itemId)
                    .set(CONSUMPTION_PROFILE.ALERT_DAYS, days)
                    .execute();
        } else {
            dsl.update(CONSUMPTION_PROFILE)
                    .set(CONSUMPTION_PROFILE.ALERT_DAYS, days)
                    .where(CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)).execute();
        }
        recalc(itemId);
    }

    // ==================== 计算核心 ====================

    private Map<String, Object> compute(io.github.ricewines.inventory.jooq.tables.records.ItemRecord item, int alertDays) {
        int window = cfg.integer("consumption_window_days", 90);
        int minSamples = cfg.integer("consumption_min_samples", 3);

        LocalDate today = LocalDate.now();
        // 业务时间窗口：按 biz_date（可回填）统计，而不是系统写入时间
        LocalDate since = today.minusDays(window);

        var outs = dsl.selectFrom(STOCK_TXN)
                .where(STOCK_TXN.ITEM_ID.eq(item.getId()))
                .and(STOCK_TXN.TXN_TYPE.eq("out"))
                .and(STOCK_TXN.BIZ_DATE.ge(since))
                .orderBy(STOCK_TXN.BIZ_DATE.asc(), STOCK_TXN.CREATED_AT.asc())
                .fetch();

        int sampleCount = outs.size();
        BigDecimal totalConsumed = BigDecimal.ZERO;
        LocalDate firstOutDate = null;
        for (var t : outs) {
            totalConsumed = totalConsumed.add(t.getQtyDelta().abs());
            if (firstOutDate == null && t.getBizDate() != null) {
                firstOutDate = t.getBizDate();
            }
        }
        int windowDays;
        if (firstOutDate == null) {
            windowDays = 0;
        } else {
            long diff = ChronoUnit.DAYS.between(firstOutDate, today);
            windowDays = (int) Math.max(1, Math.min(window, diff));
        }

        ForecastMath.Result r = ForecastMath.calculate(
                item.getQty(), item.getLowStock(), item.getTargetStock(),
                sampleCount, totalConsumed, windowDays, minSamples, alertDays, today);

        Map<String, Object> out = base(item);
        out.put("sampleCount", r.sampleCount());
        out.put("totalConsumed", r.totalConsumed());
        out.put("windowDays", r.windowDays());
        out.put("dailyRate", r.dailyRate());
        out.put("daysLeft", r.daysLeft());
        out.put("predictedEmptyDate", r.predictedEmptyDate() == null ? null : r.predictedEmptyDate().toString());
        out.put("suggestedQty", r.suggestedQty());
        out.put("alertDays", alertDays);
        out.put("status", r.status());
        out.put("reason", r.reason());
        return out;
    }

    private Map<String, Object> base(io.github.ricewines.inventory.jooq.tables.records.ItemRecord item) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("itemId", item.getId());
        m.put("name", item.getName());
        m.put("qty", item.getQty());
        m.put("unit", item.getUnit());
        m.put("locationCode", item.getLocationCode());
        return m;
    }

    private int currentAlertDays(Long itemId) {
        var p = dsl.select(CONSUMPTION_PROFILE.ALERT_DAYS).from(CONSUMPTION_PROFILE)
                .where(CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)).fetchOne();
        if (p != null && p.value1() != null && p.value1() > 0) return p.value1();
        return cfg.integer("consumption_alert_days", 7);
    }

    private void upsertProfile(Long itemId, Map<String, Object> fc, int alertDays) {
        BigDecimal totalConsumed = (BigDecimal) fc.getOrDefault("totalConsumed", BigDecimal.ZERO);
        Integer sampleCount = (Integer) fc.get("sampleCount");
        Integer windowDays = (Integer) fc.get("windowDays");
        BigDecimal dailyRate = (BigDecimal) fc.getOrDefault("dailyRate", BigDecimal.ZERO);
        Integer daysLeft = (Integer) fc.get("daysLeft");
        String predictedEmptyDate = (String) fc.get("predictedEmptyDate");
        LocalDate emptyDate = predictedEmptyDate == null ? null : LocalDate.parse(predictedEmptyDate);
        String status = (String) fc.get("status");
        String reason = (String) fc.get("reason");
        LocalDateTime now = LocalDateTime.now();
        int sample = sampleCount == null ? 0 : sampleCount;
        int win = windowDays == null ? 0 : windowDays;
        String st = status == null ? "idle" : status;

        boolean exists = dsl.fetchCount(CONSUMPTION_PROFILE,
                CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)) > 0;
        if (exists) {
            dsl.update(CONSUMPTION_PROFILE)
                    .set(CONSUMPTION_PROFILE.SAMPLE_COUNT, sample)
                    .set(CONSUMPTION_PROFILE.TOTAL_CONSUMED, totalConsumed)
                    .set(CONSUMPTION_PROFILE.WINDOW_DAYS, win)
                    .set(CONSUMPTION_PROFILE.DAILY_RATE, dailyRate)
                    .set(CONSUMPTION_PROFILE.DAYS_LEFT, daysLeft)
                    .set(CONSUMPTION_PROFILE.PREDICTED_EMPTY_DATE, emptyDate)
                    .set(CONSUMPTION_PROFILE.ALERT_DAYS, alertDays)
                    .set(CONSUMPTION_PROFILE.STATUS, st)
                    .set(CONSUMPTION_PROFILE.REASON, reason)
                    .set(CONSUMPTION_PROFILE.COMPUTED_AT, now)
                    .where(CONSUMPTION_PROFILE.ITEM_ID.eq(itemId))
                    .execute();
        } else {
            dsl.insertInto(CONSUMPTION_PROFILE)
                    .set(CONSUMPTION_PROFILE.ITEM_ID, itemId)
                    .set(CONSUMPTION_PROFILE.SAMPLE_COUNT, sample)
                    .set(CONSUMPTION_PROFILE.TOTAL_CONSUMED, totalConsumed)
                    .set(CONSUMPTION_PROFILE.WINDOW_DAYS, win)
                    .set(CONSUMPTION_PROFILE.DAILY_RATE, dailyRate)
                    .set(CONSUMPTION_PROFILE.DAYS_LEFT, daysLeft)
                    .set(CONSUMPTION_PROFILE.PREDICTED_EMPTY_DATE, emptyDate)
                    .set(CONSUMPTION_PROFILE.ALERT_DAYS, alertDays)
                    .set(CONSUMPTION_PROFILE.STATUS, st)
                    .set(CONSUMPTION_PROFILE.REASON, reason)
                    .set(CONSUMPTION_PROFILE.COMPUTED_AT, now)
                    .execute();
        }
        // 每日预测快照（业务日期维度），保留预测历史
        temporal.saveConsumptionSnapshot(itemId, fc, alertDays);
    }

    private void createPredictedReminderIfAbsent(Long itemId, Map<String, Object> fc) {
        LocalDate today = LocalDate.now();
        // 同一自然日同一 itemId 仅 1 条 predicted_restock 提醒
        var existing = dsl.selectFrom(REMINDER)
                .where(REMINDER.ITEM_ID.eq(itemId))
                .and(REMINDER.TYPE.eq("predicted_restock"))
                .and(REMINDER.STATUS.eq("pending"))
                .fetchStream()
                .filter(r -> r.getCreatedAt() != null && r.getCreatedAt().toLocalDate().equals(today))
                .findAny();
        if (existing.isPresent()) return;
        String emptyDate = (String) fc.get("predictedEmptyDate");
        dsl.insertInto(REMINDER)
                .set(REMINDER.ITEM_ID, itemId)
                .set(REMINDER.TYPE, "predicted_restock")
                .set(REMINDER.LEVEL, "warn")
                .set(REMINDER.DUE_DATE, emptyDate == null ? null : LocalDate.parse(emptyDate))
                .set(REMINDER.STATUS, "pending")
                .execute();
    }

    private void markReminderHandled(Long itemId, String type) {
        dsl.update(REMINDER)
                .set(REMINDER.STATUS, "handled")
                .set(REMINDER.HANDLED_AT, LocalDateTime.now())
                .where(REMINDER.ITEM_ID.eq(itemId))
                .and(REMINDER.TYPE.eq(type))
                .and(REMINDER.STATUS.eq("pending"))
                .execute();
    }
}
