package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import io.github.ricewines.inventory.jooq.tables.records.*;

/**
 * jOOQ Record → 领域实体 POJO 的集中映射器。
 *
 * Repository 层是唯一接触 jOOQ Record 的地方，映射后立即转为 Entities 中的 record，
 * 上层 Service 只看到纯 POJO，彻底隔离数据库访问细节。
 *
 * @author 池老师
 */
public final class RecordMapper {
    private RecordMapper() {}

    /** 物品行 → 物品实体。 */
    public static Entities.Item item(ItemRecord r) {
        // 每行字段逐一映射，null 值原样保留，由上层决定兜底口径
        return new Entities.Item(
                r.getId(), r.getName(), r.getCategoryId(), r.getBrand(), r.getModel(),
                r.getQty(), r.getUnit(), r.getLocationCode(), r.getPrice(),
                r.getPurchaseDate(), r.getExpiryDate(), r.getWarrantyDate(), r.getUseYears(),
                r.getLowStock(), r.getTargetStock(), r.getBarcode(), r.getPhotoPath(),
                r.getNote(), r.getStatus(), r.getCreatedAt(), r.getUpdatedAt());
    }

    /** 位置行 → 位置实体。 */
    public static Entities.Location location(LocationRecord r) {
        return new Entities.Location(
                r.getId(), r.getCode(), r.getName(), r.getLevel(),
                r.getParentId(), r.getSortOrder(), r.getCreatedAt());
    }

    /** 分类行 → 分类实体。 */
    public static Entities.Category category(CategoryRecord r) {
        return new Entities.Category(r.getId(), r.getName(), r.getDefaultYears(), r.getIcon());
    }

    /** 流水行 → 流水实体。 */
    public static Entities.StockTxn stockTxn(StockTxnRecord r) {
        return new Entities.StockTxn(
                r.getId(), r.getItemId(), r.getTxnType(), r.getQtyDelta(), r.getQtyAfter(),
                r.getBizDate(), r.getNote(), r.getCreatedAt());
    }

    /** 提醒行 → 提醒实体。 */
    public static Entities.Reminder reminder(ReminderRecord r) {
        return new Entities.Reminder(
                r.getId(), r.getItemId(), r.getType(), r.getLevel(), r.getDueDate(),
                r.getStatus(), r.getCreatedAt(), r.getHandledAt());
    }

    /** 反馈行 → 反馈实体。 */
    public static Entities.Feedback feedback(UserFeedbackRecord r) {
        return new Entities.Feedback(
                r.getId(), r.getUserId(), r.getCategory(), r.getContent(),
                r.getContact(), r.getStatus(), r.getCreatedAt());
    }

    /** 用户行 → 用户实体。 */
    public static Entities.AppUser appUser(AppUserRecord r) {
        return new Entities.AppUser(
                r.getId(), r.getUsername(), r.getDisplayName(), r.getPasswordHash(),
                r.getRole(), r.getStatus(), r.getCreatedAt());
    }

    /** 可信设备行 → 设备实体。 */
    public static Entities.TrustedDevice trustedDevice(TrustedDeviceRecord r) {
        return new Entities.TrustedDevice(
                r.getDeviceId(), r.getUserId(), r.getDeviceName(),
                r.getLastLoginAt(), r.getCreatedAt());
    }

    /** 消耗画像行 → 画像实体。 */
    public static Entities.ConsumptionProfile consumptionProfile(ConsumptionProfileRecord r) {
        return new Entities.ConsumptionProfile(
                r.getItemId(), r.getSampleCount(), r.getTotalConsumed(), r.getWindowDays(),
                r.getDailyRate(), r.getDaysLeft(), r.getPredictedEmptyDate(), r.getAlertDays(),
                r.getStatus(), r.getReason(), r.getComputedAt());
    }

    /** 物品历史行 → 历史实体。 */
    public static Entities.ItemHistory itemHistory(ItemHistoryRecord r) {
        return new Entities.ItemHistory(
                r.getHistoryId(), r.getItemId(), r.getName(), r.getCategoryId(), r.getBrand(),
                r.getModel(), r.getQty(), r.getUnit(), r.getLocationCode(), r.getPrice(),
                r.getPurchaseDate(), r.getExpiryDate(), r.getWarrantyDate(), r.getUseYears(),
                r.getLowStock(), r.getTargetStock(), r.getBarcode(), r.getPhotoPath(), r.getNote(),
                r.getStatus(), r.getValidFrom(), r.getValidTo(), r.getChangeType(), r.getChangedBy());
    }

    /** 位置历史行 → 历史实体。 */
    public static Entities.LocationHistory locationHistory(LocationHistoryRecord r) {
        return new Entities.LocationHistory(
                r.getHistoryId(), r.getLocationId(), r.getCode(), r.getName(), r.getLevel(),
                r.getParentId(), r.getSortOrder(), r.getValidFrom(), r.getValidTo(),
                r.getChangeType(), r.getChangedBy());
    }

    /** 配置历史行 → 历史实体。 */
    public static Entities.ConfigHistory configHistory(AppConfigHistoryRecord r) {
        return new Entities.ConfigHistory(
                r.getHistoryId(), r.getConfigKey(), r.getValue(), r.getDescription(),
                r.getValidFrom(), r.getValidTo(), r.getChangeType(), r.getChangedBy());
    }

    /** 预测快照行 → 快照实体。 */
    public static Entities.ConsumptionSnapshot consumptionSnapshot(ConsumptionSnapshotRecord r) {
        return new Entities.ConsumptionSnapshot(
                r.getId(), r.getItemId(), r.getSnapshotDate(), r.getSampleCount(),
                r.getTotalConsumed(), r.getWindowDays(), r.getDailyRate(), r.getDaysLeft(),
                r.getPredictedEmptyDate(), r.getAlertDays(), r.getStatus(), r.getReason(),
                r.getComputedAt());
    }

    /** 应用配置行 → 配置实体。 */
    public static Entities.AppConfig appConfig(AppConfigRecord r) {
        return new Entities.AppConfig(r.getKey(), r.getValue(), r.getDescription());
    }
}
