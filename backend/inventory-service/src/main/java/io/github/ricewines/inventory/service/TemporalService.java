package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.util.CurrentUser;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static io.github.ricewines.inventory.jooq.tables.AppConfigHistory.APP_CONFIG_HISTORY;
import static io.github.ricewines.inventory.jooq.tables.ConsumptionSnapshot.CONSUMPTION_SNAPSHOT;
import static io.github.ricewines.inventory.jooq.tables.ItemHistory.ITEM_HISTORY;
import static io.github.ricewines.inventory.jooq.tables.LocationHistory.LOCATION_HISTORY;
import static io.github.ricewines.inventory.jooq.tables.StockTxn.STOCK_TXN;
import static org.jooq.impl.DSL.coalesce;
import static org.jooq.impl.DSL.sum;

/**
 * 时态服务：
 * <ul>
 *   <li>系统时间维度：写入 item / location / app_config 的历史版本，区间为 [valid_from, valid_to)；</li>
 *   <li>业务时间维度：按 biz_date 汇总流水，回答“某业务日结束时库存是多少”；</li>
 *   <li>预测快照：按 (item_id, snapshot_date) 保留每日预测结果。</li>
 * </ul>
 * 所有写方法均要求调用方处于事务中（默认 REQUIRED，可加入既有事务），保证“业务写入 + 历史写入”原子。
 */
@Service
public class TemporalService {
    private final DSLContext dsl;
    /** 单调递增时间戳，避免同一事务内多次写入出现 valid_to == valid_from 或顺序倒挂。 */
    private final AtomicReference<LocalDateTime> lastTs = new AtomicReference<>(LocalDateTime.MIN);

    public TemporalService(DSLContext dsl) {
        this.dsl = dsl;
    }

    public synchronized LocalDateTime nextTs() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime last = lastTs.get();
        if (!now.isAfter(last)) {
            now = last.plusNanos(1_000);
        }
        lastTs.set(now);
        return now;
    }

    // ==================== 历史写入 ====================

    @Transactional
    public void recordItem(io.github.ricewines.inventory.jooq.tables.records.ItemRecord rec, String changeType) {
        if (rec == null || rec.getId() == null) return;
        LocalDateTime ts = nextTs();
        dsl.update(ITEM_HISTORY)
                .set(ITEM_HISTORY.VALID_TO, ts)
                .where(ITEM_HISTORY.ITEM_ID.eq(rec.getId()))
                .and(ITEM_HISTORY.VALID_TO.isNull())
                .execute();
        dsl.insertInto(ITEM_HISTORY)
                .set(ITEM_HISTORY.ITEM_ID, rec.getId())
                .set(ITEM_HISTORY.NAME, rec.getName())
                .set(ITEM_HISTORY.CATEGORY_ID, rec.getCategoryId())
                .set(ITEM_HISTORY.BRAND, rec.getBrand())
                .set(ITEM_HISTORY.MODEL, rec.getModel())
                .set(ITEM_HISTORY.QTY, rec.getQty())
                .set(ITEM_HISTORY.UNIT, rec.getUnit())
                .set(ITEM_HISTORY.LOCATION_CODE, rec.getLocationCode())
                .set(ITEM_HISTORY.PRICE, rec.getPrice())
                .set(ITEM_HISTORY.PURCHASE_DATE, rec.getPurchaseDate())
                .set(ITEM_HISTORY.EXPIRY_DATE, rec.getExpiryDate())
                .set(ITEM_HISTORY.WARRANTY_DATE, rec.getWarrantyDate())
                .set(ITEM_HISTORY.USE_YEARS, rec.getUseYears())
                .set(ITEM_HISTORY.LOW_STOCK, rec.getLowStock())
                .set(ITEM_HISTORY.TARGET_STOCK, rec.getTargetStock())
                .set(ITEM_HISTORY.BARCODE, rec.getBarcode())
                .set(ITEM_HISTORY.PHOTO_PATH, rec.getPhotoPath())
                .set(ITEM_HISTORY.NOTE, rec.getNote())
                .set(ITEM_HISTORY.STATUS, rec.getStatus())
                .set(ITEM_HISTORY.VALID_FROM, ts)
                .set(ITEM_HISTORY.VALID_TO, (LocalDateTime) null)
                .set(ITEM_HISTORY.CHANGE_TYPE, changeType)
                .set(ITEM_HISTORY.CHANGED_BY, CurrentUser.name())
                .execute();
    }

    @Transactional
    public void recordLocation(io.github.ricewines.inventory.jooq.tables.records.LocationRecord rec, String changeType) {
        if (rec == null || rec.getId() == null) return;
        LocalDateTime ts = nextTs();
        dsl.update(LOCATION_HISTORY)
                .set(LOCATION_HISTORY.VALID_TO, ts)
                .where(LOCATION_HISTORY.LOCATION_ID.eq(rec.getId()))
                .and(LOCATION_HISTORY.VALID_TO.isNull())
                .execute();
        dsl.insertInto(LOCATION_HISTORY)
                .set(LOCATION_HISTORY.LOCATION_ID, rec.getId())
                .set(LOCATION_HISTORY.CODE, rec.getCode())
                .set(LOCATION_HISTORY.NAME, rec.getName())
                .set(LOCATION_HISTORY.LEVEL, rec.getLevel())
                .set(LOCATION_HISTORY.PARENT_ID, rec.getParentId())
                .set(LOCATION_HISTORY.SORT_ORDER, rec.getSortOrder())
                .set(LOCATION_HISTORY.VALID_FROM, ts)
                .set(LOCATION_HISTORY.VALID_TO, (LocalDateTime) null)
                .set(LOCATION_HISTORY.CHANGE_TYPE, changeType)
                .set(LOCATION_HISTORY.CHANGED_BY, CurrentUser.name())
                .execute();
    }

    @Transactional
    public void recordConfig(String key, String value, String description, String changeType) {
        if (key == null) return;
        LocalDateTime ts = nextTs();
        dsl.update(APP_CONFIG_HISTORY)
                .set(APP_CONFIG_HISTORY.VALID_TO, ts)
                .where(APP_CONFIG_HISTORY.CONFIG_KEY.eq(key))
                .and(APP_CONFIG_HISTORY.VALID_TO.isNull())
                .execute();
        dsl.insertInto(APP_CONFIG_HISTORY)
                .set(APP_CONFIG_HISTORY.CONFIG_KEY, key)
                .set(APP_CONFIG_HISTORY.VALUE, value == null ? "" : value)
                .set(APP_CONFIG_HISTORY.DESCRIPTION, description)
                .set(APP_CONFIG_HISTORY.VALID_FROM, ts)
                .set(APP_CONFIG_HISTORY.VALID_TO, (LocalDateTime) null)
                .set(APP_CONFIG_HISTORY.CHANGE_TYPE, changeType)
                .set(APP_CONFIG_HISTORY.CHANGED_BY, CurrentUser.name())
                .execute();
    }

    /** 每日预测快照：同一物品同一业务日仅保留一条最新结果。 */
    @Transactional
    public void saveConsumptionSnapshot(Long itemId, Map<String, Object> fc, int alertDays) {
        LocalDate today = LocalDate.now();
        int sampleCount = intOf(fc.get("sampleCount"));
        BigDecimal totalConsumed = decOf(fc.get("totalConsumed"));
        int windowDays = intOf(fc.get("windowDays"));
        BigDecimal dailyRate = decOf(fc.get("dailyRate"));
        Integer daysLeft = fc.get("daysLeft") == null ? null : intOf(fc.get("daysLeft"));
        LocalDate emptyDate = dateOf(fc.get("predictedEmptyDate"));
        String status = fc.get("status") == null ? "idle" : fc.get("status").toString();
        String reason = fc.get("reason") == null ? null : fc.get("reason").toString();
        LocalDateTime now = LocalDateTime.now();

        boolean exists = dsl.fetchCount(CONSUMPTION_SNAPSHOT,
                CONSUMPTION_SNAPSHOT.ITEM_ID.eq(itemId)
                        .and(CONSUMPTION_SNAPSHOT.SNAPSHOT_DATE.eq(today))) > 0;
        if (exists) {
            dsl.update(CONSUMPTION_SNAPSHOT)
                    .set(CONSUMPTION_SNAPSHOT.SAMPLE_COUNT, sampleCount)
                    .set(CONSUMPTION_SNAPSHOT.TOTAL_CONSUMED, totalConsumed)
                    .set(CONSUMPTION_SNAPSHOT.WINDOW_DAYS, windowDays)
                    .set(CONSUMPTION_SNAPSHOT.DAILY_RATE, dailyRate)
                    .set(CONSUMPTION_SNAPSHOT.DAYS_LEFT, daysLeft)
                    .set(CONSUMPTION_SNAPSHOT.PREDICTED_EMPTY_DATE, emptyDate)
                    .set(CONSUMPTION_SNAPSHOT.ALERT_DAYS, alertDays)
                    .set(CONSUMPTION_SNAPSHOT.STATUS, status)
                    .set(CONSUMPTION_SNAPSHOT.REASON, reason)
                    .set(CONSUMPTION_SNAPSHOT.COMPUTED_AT, now)
                    .where(CONSUMPTION_SNAPSHOT.ITEM_ID.eq(itemId))
                    .and(CONSUMPTION_SNAPSHOT.SNAPSHOT_DATE.eq(today))
                    .execute();
        } else {
            dsl.insertInto(CONSUMPTION_SNAPSHOT)
                    .set(CONSUMPTION_SNAPSHOT.ITEM_ID, itemId)
                    .set(CONSUMPTION_SNAPSHOT.SNAPSHOT_DATE, today)
                    .set(CONSUMPTION_SNAPSHOT.SAMPLE_COUNT, sampleCount)
                    .set(CONSUMPTION_SNAPSHOT.TOTAL_CONSUMED, totalConsumed)
                    .set(CONSUMPTION_SNAPSHOT.WINDOW_DAYS, windowDays)
                    .set(CONSUMPTION_SNAPSHOT.DAILY_RATE, dailyRate)
                    .set(CONSUMPTION_SNAPSHOT.DAYS_LEFT, daysLeft)
                    .set(CONSUMPTION_SNAPSHOT.PREDICTED_EMPTY_DATE, emptyDate)
                    .set(CONSUMPTION_SNAPSHOT.ALERT_DAYS, alertDays)
                    .set(CONSUMPTION_SNAPSHOT.STATUS, status)
                    .set(CONSUMPTION_SNAPSHOT.REASON, reason)
                    .set(CONSUMPTION_SNAPSHOT.COMPUTED_AT, now)
                    .execute();
        }
    }

    // ==================== 历史查询 ====================

    public List<Map<String, Object>> itemHistory(Long itemId) {
        return dsl.selectFrom(ITEM_HISTORY)
                .where(ITEM_HISTORY.ITEM_ID.eq(itemId))
                .orderBy(ITEM_HISTORY.VALID_FROM.asc(), ITEM_HISTORY.HISTORY_ID.asc())
                .fetch().stream().map(this::itemHistoryRow).toList();
    }

    /** 物品在某业务日结束时的版本与库存（库存按 biz_date <= asOf 的流水汇总）。 */
    public Map<String, Object> itemAsOf(Long itemId, LocalDate asOf) {
        LocalDateTime ts = endOfDay(asOf);
        var rec = dsl.selectFrom(ITEM_HISTORY)
                .where(ITEM_HISTORY.ITEM_ID.eq(itemId))
                .and(ITEM_HISTORY.VALID_FROM.le(ts))
                .and(ITEM_HISTORY.VALID_TO.isNull().or(ITEM_HISTORY.VALID_TO.gt(ts)))
                .and(ITEM_HISTORY.CHANGE_TYPE.ne("DELETE"))
                .orderBy(ITEM_HISTORY.VALID_FROM.desc())
                .limit(1).fetchOne();
        if (rec == null) {
            throw AppError.of("E2000", "物品在该时点不存在或尚未建档: " + itemId + " @ " + asOf);
        }
        Map<String, Object> out = itemHistoryRow(rec);
        out.put("asOf", asOf.toString());
        out.put("qtyAsOf", qtyAsOf(itemId, asOf));
        return out;
    }

    /** 某业务日结束时的全部在册物品及其当日库存。 */
    public List<Map<String, Object>> itemsAsOf(LocalDate asOf) {
        LocalDateTime ts = endOfDay(asOf);
        var rows = dsl.selectFrom(ITEM_HISTORY)
                .where(ITEM_HISTORY.VALID_FROM.le(ts))
                .and(ITEM_HISTORY.VALID_TO.isNull().or(ITEM_HISTORY.VALID_TO.gt(ts)))
                .and(ITEM_HISTORY.CHANGE_TYPE.ne("DELETE"))
                .orderBy(ITEM_HISTORY.ITEM_ID.asc())
                .fetch();
        Map<Long, BigDecimal> sums = qtySumsAsOf(asOf);
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : rows) {
            Map<String, Object> m = itemHistoryRow(r);
            m.put("asOf", asOf.toString());
            m.put("qtyAsOf", sums.getOrDefault(r.getItemId(), BigDecimal.ZERO));
            out.add(m);
        }
        return out;
    }

    public BigDecimal qtyAsOf(Long itemId, LocalDate asOf) {
        BigDecimal sum = dsl.select(coalesce(sum(STOCK_TXN.QTY_DELTA), BigDecimal.ZERO))
                .from(STOCK_TXN)
                .where(STOCK_TXN.ITEM_ID.eq(itemId))
                .and(STOCK_TXN.BIZ_DATE.le(asOf))
                .fetchOne(0, BigDecimal.class);
        return sum == null ? BigDecimal.ZERO : sum;
    }

    private Map<Long, BigDecimal> qtySumsAsOf(LocalDate asOf) {
        Map<Long, BigDecimal> sums = new LinkedHashMap<>();
        dsl.select(STOCK_TXN.ITEM_ID, sum(STOCK_TXN.QTY_DELTA))
                .from(STOCK_TXN)
                .where(STOCK_TXN.BIZ_DATE.le(asOf))
                .groupBy(STOCK_TXN.ITEM_ID)
                .fetch()
                .forEach(r -> sums.put(r.value1(), r.value2() == null ? BigDecimal.ZERO : r.value2()));
        return sums;
    }

    public List<Map<String, Object>> locationTreeAsOf(LocalDate asOf) {
        LocalDateTime ts = endOfDay(asOf);
        var rows = dsl.selectFrom(LOCATION_HISTORY)
                .where(LOCATION_HISTORY.VALID_FROM.le(ts))
                .and(LOCATION_HISTORY.VALID_TO.isNull().or(LOCATION_HISTORY.VALID_TO.gt(ts)))
                .and(LOCATION_HISTORY.CHANGE_TYPE.ne("DELETE"))
                .orderBy(LOCATION_HISTORY.CODE.asc())
                .fetch();
        Map<String, List<Map<String, Object>>> children = new LinkedHashMap<>();
        for (var r : rows) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("id", r.getLocationId());
            node.put("code", r.getCode());
            node.put("name", r.getName());
            node.put("level", r.getLevel());
            node.put("parentId", r.getParentId());
            node.put("sortOrder", r.getSortOrder());
            children.computeIfAbsent(parentCodeOf(r.getCode()), k -> new ArrayList<>()).add(node);
        }
        return buildTree("", children);
    }

    public Map<String, String> configAsOf(LocalDate asOf) {
        LocalDateTime ts = endOfDay(asOf);
        Map<String, String> out = new LinkedHashMap<>();
        dsl.selectFrom(APP_CONFIG_HISTORY)
                .where(APP_CONFIG_HISTORY.VALID_FROM.le(ts))
                .and(APP_CONFIG_HISTORY.VALID_TO.isNull().or(APP_CONFIG_HISTORY.VALID_TO.gt(ts)))
                .and(APP_CONFIG_HISTORY.CHANGE_TYPE.ne("DELETE"))
                .orderBy(APP_CONFIG_HISTORY.CONFIG_KEY.asc())
                .fetch()
                .forEach(r -> out.put(r.getConfigKey(), r.getValue()));
        return out;
    }

    public List<Map<String, Object>> configHistory(String key) {
        List<Map<String, Object>> out = new ArrayList<>();
        dsl.selectFrom(APP_CONFIG_HISTORY)
                .where(APP_CONFIG_HISTORY.CONFIG_KEY.eq(key))
                .orderBy(APP_CONFIG_HISTORY.VALID_FROM.asc(), APP_CONFIG_HISTORY.HISTORY_ID.asc())
                .fetch()
                .forEach(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("historyId", r.getHistoryId());
                    m.put("key", r.getConfigKey());
                    m.put("value", r.getValue());
                    m.put("description", r.getDescription());
                    m.put("changeType", r.getChangeType());
                    m.put("changedBy", r.getChangedBy());
                    m.put("validFrom", str(r.getValidFrom()));
                    m.put("validTo", str(r.getValidTo()));
                    out.add(m);
                });
        return out;
    }

    public List<Map<String, Object>> consumptionSnapshots(Long itemId, LocalDate from, LocalDate to) {
        var q = dsl.selectFrom(CONSUMPTION_SNAPSHOT).where(CONSUMPTION_SNAPSHOT.ITEM_ID.eq(itemId));
        if (from != null) q = q.and(CONSUMPTION_SNAPSHOT.SNAPSHOT_DATE.ge(from));
        if (to != null) q = q.and(CONSUMPTION_SNAPSHOT.SNAPSHOT_DATE.le(to));
        List<Map<String, Object>> out = new ArrayList<>();
        q.orderBy(CONSUMPTION_SNAPSHOT.SNAPSHOT_DATE.asc()).fetch().forEach(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("itemId", r.getItemId());
            m.put("snapshotDate", r.getSnapshotDate() == null ? null : r.getSnapshotDate().toString());
            m.put("sampleCount", r.getSampleCount());
            m.put("totalConsumed", r.getTotalConsumed());
            m.put("windowDays", r.getWindowDays());
            m.put("dailyRate", r.getDailyRate());
            m.put("daysLeft", r.getDaysLeft());
            m.put("predictedEmptyDate", r.getPredictedEmptyDate() == null ? null : r.getPredictedEmptyDate().toString());
            m.put("alertDays", r.getAlertDays());
            m.put("status", r.getStatus());
            m.put("reason", r.getReason());
            m.put("computedAt", str(r.getComputedAt()));
            out.add(m);
        });
        return out;
    }

    // ==================== 内部工具 ====================

    private Map<String, Object> itemHistoryRow(io.github.ricewines.inventory.jooq.tables.records.ItemHistoryRecord r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("historyId", r.getHistoryId());
        m.put("itemId", r.getItemId());
        m.put("changeType", r.getChangeType());
        m.put("changedBy", r.getChangedBy());
        m.put("validFrom", str(r.getValidFrom()));
        m.put("validTo", str(r.getValidTo()));
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("name", r.getName());
        snap.put("categoryId", r.getCategoryId());
        snap.put("brand", r.getBrand());
        snap.put("model", r.getModel());
        snap.put("qty", r.getQty());
        snap.put("unit", r.getUnit());
        snap.put("locationCode", r.getLocationCode());
        snap.put("price", r.getPrice());
        snap.put("purchaseDate", r.getPurchaseDate() == null ? null : r.getPurchaseDate().toString());
        snap.put("expiryDate", r.getExpiryDate() == null ? null : r.getExpiryDate().toString());
        snap.put("warrantyDate", r.getWarrantyDate() == null ? null : r.getWarrantyDate().toString());
        snap.put("useYears", r.getUseYears());
        snap.put("lowStock", r.getLowStock());
        snap.put("targetStock", r.getTargetStock());
        snap.put("barcode", r.getBarcode());
        snap.put("note", r.getNote());
        snap.put("status", r.getStatus());
        m.put("snapshot", snap);
        return m;
    }

    private static LocalDateTime endOfDay(LocalDate date) {
        if (date == null) throw AppError.of("E1000", "时点日期不能为空");
        return date.atTime(23, 59, 59, 999_999_000);
    }

    private static String parentCodeOf(String code) {
        int idx = code.lastIndexOf('.');
        return idx < 0 ? "" : code.substring(0, idx);
    }

    private static List<Map<String, Object>> buildTree(String parentCode, Map<String, List<Map<String, Object>>> children) {
        List<Map<String, Object>> nodes = children.getOrDefault(parentCode, List.of());
        for (var n : nodes) {
            String code = (String) n.get("code");
            n.put("children", buildTree(code, children));
        }
        return nodes;
    }

    private static int intOf(Object o) {
        if (o == null) return 0;
        if (o instanceof Number n) return n.intValue();
        return Integer.parseInt(o.toString());
    }

    private static BigDecimal decOf(Object o) {
        if (o == null) return BigDecimal.ZERO;
        if (o instanceof BigDecimal b) return b;
        return new BigDecimal(o.toString());
    }

    private static LocalDate dateOf(Object o) {
        if (o == null) return null;
        String s = o.toString();
        return s.isBlank() ? null : LocalDate.parse(s);
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }
}
