package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import io.github.ricewines.inventory.domain.Views;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

import static io.github.ricewines.inventory.jooq.tables.AppConfigHistory.APP_CONFIG_HISTORY;
import static io.github.ricewines.inventory.jooq.tables.ConsumptionSnapshot.CONSUMPTION_SNAPSHOT;
import static io.github.ricewines.inventory.jooq.tables.ItemHistory.ITEM_HISTORY;
import static io.github.ricewines.inventory.jooq.tables.LocationHistory.LOCATION_HISTORY;
import static io.github.ricewines.inventory.jooq.tables.StockTxn.STOCK_TXN;
import static org.jooq.impl.DSL.coalesce;
import static org.jooq.impl.DSL.sum;

/**
 * 时态数据访问层：封装 item/location/app_config 历史表、预测快照、业务时点流水汇总的全部 jOOQ。
 * 写入参数为领域实体 POJO，查询返回实体 POJO，业务层只见 POJO。
 *
 * @author 池老师
 */
@Repository
public class TemporalRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public TemporalRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    // ==================== 历史写入 ====================

    /** 关闭某物品当前有效历史版本（把 valid_to 置为 ts）。 */
    public void closeItemHistory(Long itemId, LocalDateTime ts) {
        dsl.update(ITEM_HISTORY).set(ITEM_HISTORY.VALID_TO, ts)
                .where(ITEM_HISTORY.ITEM_ID.eq(itemId))
                .and(ITEM_HISTORY.VALID_TO.isNull())
                .execute();
    }

    /** 插入一条物品历史版本（以 Item 实体为数据源）。 */
    public void insertItemHistory(Entities.Item item, LocalDateTime ts, String changeType, String changedBy) {
        dsl.insertInto(ITEM_HISTORY)
                .set(ITEM_HISTORY.ITEM_ID, item.id())
                .set(ITEM_HISTORY.NAME, item.name())
                .set(ITEM_HISTORY.CATEGORY_ID, item.categoryId())
                .set(ITEM_HISTORY.BRAND, item.brand())
                .set(ITEM_HISTORY.MODEL, item.model())
                .set(ITEM_HISTORY.QTY, item.qty())
                .set(ITEM_HISTORY.UNIT, item.unit())
                .set(ITEM_HISTORY.LOCATION_CODE, item.locationCode())
                .set(ITEM_HISTORY.PRICE, item.price())
                .set(ITEM_HISTORY.PURCHASE_DATE, item.purchaseDate())
                .set(ITEM_HISTORY.EXPIRY_DATE, item.expiryDate())
                .set(ITEM_HISTORY.WARRANTY_DATE, item.warrantyDate())
                .set(ITEM_HISTORY.USE_YEARS, item.useYears())
                .set(ITEM_HISTORY.LOW_STOCK, item.lowStock())
                .set(ITEM_HISTORY.TARGET_STOCK, item.targetStock())
                .set(ITEM_HISTORY.BARCODE, item.barcode())
                .set(ITEM_HISTORY.PHOTO_PATH, item.photoPath())
                .set(ITEM_HISTORY.NOTE, item.note())
                .set(ITEM_HISTORY.STATUS, item.status())
                .set(ITEM_HISTORY.VALID_FROM, ts)
                .set(ITEM_HISTORY.VALID_TO, (LocalDateTime) null)
                .set(ITEM_HISTORY.CHANGE_TYPE, changeType)
                .set(ITEM_HISTORY.CHANGED_BY, changedBy)
                .execute();
    }

    /** 关闭某位置当前有效历史版本。 */
    public void closeLocationHistory(Long locationId, LocalDateTime ts) {
        dsl.update(LOCATION_HISTORY).set(LOCATION_HISTORY.VALID_TO, ts)
                .where(LOCATION_HISTORY.LOCATION_ID.eq(locationId))
                .and(LOCATION_HISTORY.VALID_TO.isNull())
                .execute();
    }

    /** 插入一条位置历史版本。 */
    public void insertLocationHistory(Entities.Location loc, LocalDateTime ts,
                                      String changeType, String changedBy) {
        dsl.insertInto(LOCATION_HISTORY)
                .set(LOCATION_HISTORY.LOCATION_ID, loc.id())
                .set(LOCATION_HISTORY.CODE, loc.code())
                .set(LOCATION_HISTORY.NAME, loc.name())
                .set(LOCATION_HISTORY.LEVEL, loc.level())
                .set(LOCATION_HISTORY.PARENT_ID, loc.parentId())
                .set(LOCATION_HISTORY.SORT_ORDER, loc.sortOrder())
                .set(LOCATION_HISTORY.VALID_FROM, ts)
                .set(LOCATION_HISTORY.VALID_TO, (LocalDateTime) null)
                .set(LOCATION_HISTORY.CHANGE_TYPE, changeType)
                .set(LOCATION_HISTORY.CHANGED_BY, changedBy)
                .execute();
    }

    /** 关闭某配置当前有效历史版本。 */
    public void closeConfigHistory(String key, LocalDateTime ts) {
        dsl.update(APP_CONFIG_HISTORY).set(APP_CONFIG_HISTORY.VALID_TO, ts)
                .where(APP_CONFIG_HISTORY.CONFIG_KEY.eq(key))
                .and(APP_CONFIG_HISTORY.VALID_TO.isNull())
                .execute();
    }

    /** 插入一条配置历史版本。 */
    public void insertConfigHistory(String key, String value, String description,
                                    LocalDateTime ts, String changeType, String changedBy) {
        dsl.insertInto(APP_CONFIG_HISTORY)
                .set(APP_CONFIG_HISTORY.CONFIG_KEY, key)
                .set(APP_CONFIG_HISTORY.VALUE, value == null ? "" : value)
                .set(APP_CONFIG_HISTORY.DESCRIPTION, description)
                .set(APP_CONFIG_HISTORY.VALID_FROM, ts)
                .set(APP_CONFIG_HISTORY.VALID_TO, (LocalDateTime) null)
                .set(APP_CONFIG_HISTORY.CHANGE_TYPE, changeType)
                .set(APP_CONFIG_HISTORY.CHANGED_BY, changedBy)
                .execute();
    }

    /** 保存预测快照：同物品同日存在则更新，否则插入。数据源为 ForecastView POJO。 */
    public void saveSnapshot(Long itemId, LocalDate today, Views.ForecastView fc,
                             int alertDays, LocalDateTime now) {
        // 提取 POJO 字段
        Integer sampleCount = fc.sampleCount();
        BigDecimal totalConsumed = fc.totalConsumed();
        Integer windowDays = fc.windowDays();
        BigDecimal dailyRate = fc.dailyRate();
        Integer daysLeft = fc.daysLeft();
        LocalDate emptyDate = fc.predictedEmptyDate() == null ? null
                : LocalDate.parse(fc.predictedEmptyDate());
        String status = fc.status() == null ? "idle" : fc.status();
        String reason = fc.reason();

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

    /** 查询某物品全部历史版本，按系统时间升序。 */
    public List<Entities.ItemHistory> itemHistory(Long itemId) {
        return dsl.selectFrom(ITEM_HISTORY)
                .where(ITEM_HISTORY.ITEM_ID.eq(itemId))
                .orderBy(ITEM_HISTORY.VALID_FROM.asc(), ITEM_HISTORY.HISTORY_ID.asc())
                .fetch().map(RecordMapper::itemHistory);
    }

    /** 某时点该物品的有效历史版本（排除墓碑），取最新一条。 */
    public Entities.ItemHistory itemVersionAt(Long itemId, LocalDateTime ts) {
        var r = dsl.selectFrom(ITEM_HISTORY)
                .where(ITEM_HISTORY.ITEM_ID.eq(itemId))
                .and(ITEM_HISTORY.VALID_FROM.le(ts))
                .and(ITEM_HISTORY.VALID_TO.isNull().or(ITEM_HISTORY.VALID_TO.gt(ts)))
                .and(ITEM_HISTORY.CHANGE_TYPE.ne("DELETE"))
                .orderBy(ITEM_HISTORY.VALID_FROM.desc())
                .limit(1).fetchOne();
        return r == null ? null : RecordMapper.itemHistory(r);
    }

    /** 某时点全部在册物品的有效历史版本。 */
    public List<Entities.ItemHistory> itemVersionsAt(LocalDateTime ts) {
        return dsl.selectFrom(ITEM_HISTORY)
                .where(ITEM_HISTORY.VALID_FROM.le(ts))
                .and(ITEM_HISTORY.VALID_TO.isNull().or(ITEM_HISTORY.VALID_TO.gt(ts)))
                .and(ITEM_HISTORY.CHANGE_TYPE.ne("DELETE"))
                .orderBy(ITEM_HISTORY.ITEM_ID.asc())
                .fetch().map(RecordMapper::itemHistory);
    }

    /** 某物品在业务日及以前的流水变动合计（业务时点库存）。 */
    public BigDecimal qtyAsOf(Long itemId, LocalDate asOf) {
        BigDecimal sum = dsl.select(coalesce(sum(STOCK_TXN.QTY_DELTA), BigDecimal.ZERO))
                .from(STOCK_TXN)
                .where(STOCK_TXN.ITEM_ID.eq(itemId))
                .and(STOCK_TXN.BIZ_DATE.le(asOf))
                .fetchOne(0, BigDecimal.class);
        return sum == null ? BigDecimal.ZERO : sum;
    }

    /** 全部物品在业务日及以前的流水变动合计，按物品分组。 */
    public Map<Long, BigDecimal> qtySumsAsOf(LocalDate asOf) {
        Map<Long, BigDecimal> sums = new LinkedHashMap<>();
        dsl.select(STOCK_TXN.ITEM_ID, sum(STOCK_TXN.QTY_DELTA))
                .from(STOCK_TXN)
                .where(STOCK_TXN.BIZ_DATE.le(asOf))
                .groupBy(STOCK_TXN.ITEM_ID)
                .fetch()
                .forEach(r -> sums.put(r.value1(), r.value2() == null ? BigDecimal.ZERO : r.value2()));
        return sums;
    }

    /** 某时点全部有效位置历史版本，按编码升序。 */
    public List<Entities.LocationHistory> locationVersionsAt(LocalDateTime ts) {
        return dsl.selectFrom(LOCATION_HISTORY)
                .where(LOCATION_HISTORY.VALID_FROM.le(ts))
                .and(LOCATION_HISTORY.VALID_TO.isNull().or(LOCATION_HISTORY.VALID_TO.gt(ts)))
                .and(LOCATION_HISTORY.CHANGE_TYPE.ne("DELETE"))
                .orderBy(LOCATION_HISTORY.CODE.asc())
                .fetch().map(RecordMapper::locationHistory);
    }

    /** 某时点全部有效配置为「键 → 值」字典。 */
    public Map<String, String> configAsOf(LocalDateTime ts) {
        Map<String, String> out = new LinkedHashMap<>();
        dsl.selectFrom(APP_CONFIG_HISTORY)
                .where(APP_CONFIG_HISTORY.VALID_FROM.le(ts))
                .and(APP_CONFIG_HISTORY.VALID_TO.isNull().or(APP_CONFIG_HISTORY.VALID_TO.gt(ts)))
                .and(APP_CONFIG_HISTORY.CHANGE_TYPE.ne("DELETE"))
                .orderBy(APP_CONFIG_HISTORY.CONFIG_KEY.asc())
                .fetch().forEach(r -> out.put(r.getConfigKey(), r.getValue()));
        return out;
    }

    /** 查询某配置的全部历史版本，按系统时间升序。 */
    public List<Entities.ConfigHistory> configHistory(String key) {
        return dsl.selectFrom(APP_CONFIG_HISTORY)
                .where(APP_CONFIG_HISTORY.CONFIG_KEY.eq(key))
                .orderBy(APP_CONFIG_HISTORY.VALID_FROM.asc(), APP_CONFIG_HISTORY.HISTORY_ID.asc())
                .fetch().map(RecordMapper::configHistory);
    }

    /** 查询位置历史编码（含前缀），供编号生成避免回收。 */
    public List<String> locationHistoryCodesLike(String prefix) {
        return dsl.select(LOCATION_HISTORY.CODE).from(LOCATION_HISTORY)
                .where(LOCATION_HISTORY.CODE.like(prefix)).fetch(LOCATION_HISTORY.CODE);
    }

    /** 查询预测快照（按物品与可选日期区间过滤），按业务日升序。 */
    public List<Entities.ConsumptionSnapshot> snapshots(Long itemId, LocalDate from, LocalDate to) {
        var q = dsl.selectFrom(CONSUMPTION_SNAPSHOT).where(CONSUMPTION_SNAPSHOT.ITEM_ID.eq(itemId));
        if (from != null) q = q.and(CONSUMPTION_SNAPSHOT.SNAPSHOT_DATE.ge(from));
        if (to != null) q = q.and(CONSUMPTION_SNAPSHOT.SNAPSHOT_DATE.le(to));
        return q.orderBy(CONSUMPTION_SNAPSHOT.SNAPSHOT_DATE.asc())
                .fetch().map(RecordMapper::consumptionSnapshot);
    }
}
