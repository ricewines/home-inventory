package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import io.github.ricewines.inventory.domain.Views;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static io.github.ricewines.inventory.jooq.tables.ConsumptionProfile.CONSUMPTION_PROFILE;
import static io.github.ricewines.inventory.jooq.tables.StockTxn.STOCK_TXN;

/**
 * 消耗预测数据访问层：封装 consumption_profile 与窗口出库流水查询。
 * 接收 ForecastView POJO 作为写入参数（替代原 Map），彻底摆脱 Map 计算中间结果。
 *
 * @author 池老师
 */
@Repository
public class ConsumptionRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public ConsumptionRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 查询某物品的提醒提前量 L（画像覆盖值），无有效值时返回 null。 */
    public Integer findAlertDays(Long itemId) {
        var p = dsl.select(CONSUMPTION_PROFILE.ALERT_DAYS).from(CONSUMPTION_PROFILE)
                .where(CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)).fetchOne();
        if (p != null && p.value1() != null && p.value1() > 0) return p.value1();
        return null;
    }

    /** 查询窗口内某物品的出库流水（业务时间口径），按业务日+写入时间升序。 */
    public java.util.List<Entities.StockTxn> findOutTxnsSince(Long itemId, LocalDate since) {
        return dsl.selectFrom(STOCK_TXN)
                .where(STOCK_TXN.ITEM_ID.eq(itemId))
                .and(STOCK_TXN.TXN_TYPE.eq("out"))
                .and(STOCK_TXN.BIZ_DATE.ge(since))
                .orderBy(STOCK_TXN.BIZ_DATE.asc(), STOCK_TXN.CREATED_AT.asc())
                .fetch().map(RecordMapper::stockTxn);
    }

    /** 写入或更新消耗画像（以 ForecastView 为数据源）。 */
    public void upsertProfile(Long itemId, Views.ForecastView fc, int alertDays, LocalDateTime now) {
        // 从 POJO 提取各字段，null 数值按 0 兜底
        int sample = fc.sampleCount();                       // 样本数
        java.math.BigDecimal total = fc.totalConsumed();     // 出库总量
        int window = fc.windowDays();                        // 窗口天数
        java.math.BigDecimal rate = fc.dailyRate();          // 日速率
        Integer daysLeft = fc.daysLeft();                    // 剩余天数
        LocalDate emptyDate = fc.predictedEmptyDate() == null ? null
                : LocalDate.parse(fc.predictedEmptyDate());  // 预计耗尽日
        String status = fc.status() == null ? "idle" : fc.status(); // 状态兜底
        String reason = fc.reason();                         // 原因

        boolean exists = dsl.fetchCount(CONSUMPTION_PROFILE,
                CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)) > 0;
        if (exists) {
            // 更新既有画像
            dsl.update(CONSUMPTION_PROFILE)
                    .set(CONSUMPTION_PROFILE.SAMPLE_COUNT, sample)
                    .set(CONSUMPTION_PROFILE.TOTAL_CONSUMED, total)
                    .set(CONSUMPTION_PROFILE.WINDOW_DAYS, window)
                    .set(CONSUMPTION_PROFILE.DAILY_RATE, rate)
                    .set(CONSUMPTION_PROFILE.DAYS_LEFT, daysLeft)
                    .set(CONSUMPTION_PROFILE.PREDICTED_EMPTY_DATE, emptyDate)
                    .set(CONSUMPTION_PROFILE.ALERT_DAYS, alertDays)
                    .set(CONSUMPTION_PROFILE.STATUS, status)
                    .set(CONSUMPTION_PROFILE.REASON, reason)
                    .set(CONSUMPTION_PROFILE.COMPUTED_AT, now)
                    .where(CONSUMPTION_PROFILE.ITEM_ID.eq(itemId))
                    .execute();
        } else {
            // 插入新画像
            dsl.insertInto(CONSUMPTION_PROFILE)
                    .set(CONSUMPTION_PROFILE.ITEM_ID, itemId)
                    .set(CONSUMPTION_PROFILE.SAMPLE_COUNT, sample)
                    .set(CONSUMPTION_PROFILE.TOTAL_CONSUMED, total)
                    .set(CONSUMPTION_PROFILE.WINDOW_DAYS, window)
                    .set(CONSUMPTION_PROFILE.DAILY_RATE, rate)
                    .set(CONSUMPTION_PROFILE.DAYS_LEFT, daysLeft)
                    .set(CONSUMPTION_PROFILE.PREDICTED_EMPTY_DATE, emptyDate)
                    .set(CONSUMPTION_PROFILE.ALERT_DAYS, alertDays)
                    .set(CONSUMPTION_PROFILE.STATUS, status)
                    .set(CONSUMPTION_PROFILE.REASON, reason)
                    .set(CONSUMPTION_PROFILE.COMPUTED_AT, now)
                    .execute();
        }
    }

    /** 采购入库后重置画像缓存（删除该物品画像）。 */
    public void deleteProfile(Long itemId) {
        dsl.deleteFrom(CONSUMPTION_PROFILE)
                .where(CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)).execute();
    }

    /** 设置单品提醒提前量：无画像记录则插入占位行，有则更新。 */
    public void setAlertDays(Long itemId, int days) {
        boolean exists = dsl.fetchCount(CONSUMPTION_PROFILE,
                CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)) > 0;
        if (exists) {
            dsl.update(CONSUMPTION_PROFILE)
                    .set(CONSUMPTION_PROFILE.ALERT_DAYS, days)
                    .where(CONSUMPTION_PROFILE.ITEM_ID.eq(itemId)).execute();
        } else {
            dsl.insertInto(CONSUMPTION_PROFILE)
                    .set(CONSUMPTION_PROFILE.ITEM_ID, itemId)
                    .set(CONSUMPTION_PROFILE.ALERT_DAYS, days)
                    .execute();
        }
    }
}
