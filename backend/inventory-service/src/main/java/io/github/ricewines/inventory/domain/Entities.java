package io.github.ricewines.inventory.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 领域实体 POJO 集合（Repository 层返回，替代向上层泄漏 jOOQ Record）。
 *
 * 这些实体只承载数据库行数据，不含业务逻辑；业务计算在 Service 层基于实体完成。
 * 日期时间保留 Java 原生类型，序列化口径由 Service 转成 Views 时统一处理。
 *
 * @author 池老师
 */
public final class Entities {
    private Entities() {}

    /** 物品实体：映射 item 表整行。 */
    public record Item(
            Long id,                    // 主键
            String name,                // 名称
            Long categoryId,            // 分类主键
            String brand,               // 品牌
            String model,               // 型号
            BigDecimal qty,             // 数量
            String unit,                // 单位
            String locationCode,        // 位置编码
            BigDecimal price,           // 单价
            LocalDate purchaseDate,     // 购买日期
            LocalDate expiryDate,       // 到期日期
            LocalDate warrantyDate,     // 保修到期日
            Integer useYears,           // 已用年限
            BigDecimal lowStock,        // 低库存阈值
            BigDecimal targetStock,     // 目标库存
            String barcode,             // 条码
            String photoPath,           // 照片路径
            String note,                // 备注
            String status,              // 状态
            LocalDateTime createdAt,    // 创建时间
            LocalDateTime updatedAt     // 更新时间
    ) {}

    /** 位置实体：映射 location 表整行。 */
    public record Location(
            Long id,            // 主键
            String code,        // 编码
            String name,        // 名称
            String level,       // 层级
            Long parentId,      // 父主键
            Integer sortOrder,  // 排序
            LocalDateTime createdAt // 创建时间
    ) {}

    /** 分类实体：映射 category 表整行。 */
    public record Category(
            Long id,            // 主键
            String name,        // 名称
            Integer defaultYears, // 默认折旧年限
            String icon         // 图标
    ) {}

    /** 库存流水实体：映射 stock_txn 表整行。 */
    public record StockTxn(
            Long id,                // 主键
            Long itemId,            // 物品主键
            String txnType,         // 流水类型
            BigDecimal qtyDelta,    // 数量变动
            BigDecimal qtyAfter,    // 变动后数量
            LocalDate bizDate,      // 业务日期
            String note,            // 备注
            LocalDateTime createdAt // 写入时间
    ) {}

    /** 提醒实体：映射 reminder 表整行。 */
    public record Reminder(
            Long id,                // 主键
            Long itemId,            // 物品主键
            String type,            // 类型
            String level,           // 级别
            LocalDate dueDate,      // 到期日
            String status,          // 状态
            LocalDateTime createdAt,// 创建时间
            LocalDateTime handledAt // 处理时间
    ) {}

    /** 反馈实体：映射 user_feedback 表整行。 */
    public record Feedback(
            Long id,                // 主键
            Long userId,            // 用户主键
            String category,        // 分类
            String content,         // 内容
            String contact,         // 联系方式
            String status,          // 状态
            LocalDateTime createdAt // 创建时间
    ) {}

    /** 用户实体：映射 app_user 表整行。 */
    public record AppUser(
            Long id,                // 主键
            String username,        // 账号
            String displayName,     // 显示名
            String passwordHash,    // 密码哈希
            String role,            // 角色
            String status,          // 状态
            LocalDateTime createdAt // 创建时间
    ) {}

    /** 可信设备实体：映射 trusted_device 表整行。 */
    public record TrustedDevice(
            String deviceId,            // 设备标识
            Long userId,                // 绑定用户主键
            String deviceName,          // 设备名称
            LocalDateTime lastLoginAt,  // 最近登录时间
            LocalDateTime createdAt     // 创建时间
    ) {}

    /** 消耗画像实体：映射 consumption_profile 表整行。 */
    public record ConsumptionProfile(
            Long itemId,                // 物品主键
            Integer sampleCount,        // 样本数
            BigDecimal totalConsumed,   // 出库总量
            Integer windowDays,         // 窗口天数
            BigDecimal dailyRate,       // 日速率
            Integer daysLeft,           // 剩余天数
            LocalDate predictedEmptyDate, // 预计耗尽日
            Integer alertDays,          // 提醒提前量
            String status,              // 状态
            String reason,              // 原因
            LocalDateTime computedAt    // 计算时间
    ) {}

    /** 历史版本实体：映射 item_history 表整行。 */
    public record ItemHistory(
            Long historyId,             // 历史主键
            Long itemId,                // 物品主键
            String name,                // 名称
            Long categoryId,            // 分类主键
            String brand,               // 品牌
            String model,               // 型号
            BigDecimal qty,             // 数量
            String unit,                // 单位
            String locationCode,        // 位置编码
            BigDecimal price,           // 单价
            LocalDate purchaseDate,     // 购买日期
            LocalDate expiryDate,       // 到期日期
            LocalDate warrantyDate,     // 保修到期日
            Integer useYears,           // 已用年限
            BigDecimal lowStock,        // 低库存阈值
            BigDecimal targetStock,     // 目标库存
            String barcode,             // 条码
            String photoPath,           // 照片路径
            String note,                // 备注
            String status,              // 状态
            LocalDateTime validFrom,    // 系统时间区间起
            LocalDateTime validTo,      // 系统时间区间止
            String changeType,          // 变更类型
            String changedBy            // 操作人
    ) {}

    /** 位置历史实体：映射 location_history 表整行。 */
    public record LocationHistory(
            Long historyId,             // 历史主键
            Long locationId,            // 位置主键
            String code,                // 编码
            String name,                // 名称
            String level,               // 层级
            Long parentId,              // 父主键
            Integer sortOrder,          // 排序
            LocalDateTime validFrom,    // 系统时间区间起
            LocalDateTime validTo,      // 系统时间区间止
            String changeType,          // 变更类型
            String changedBy            // 操作人
    ) {}

    /** 配置历史实体：映射 app_config_history 表整行。 */
    public record ConfigHistory(
            Long historyId,             // 历史主键
            String configKey,           // 配置键
            String value,               // 配置值
            String description,         // 描述
            LocalDateTime validFrom,    // 系统时间区间起
            LocalDateTime validTo,      // 系统时间区间止
            String changeType,          // 变更类型
            String changedBy            // 操作人
    ) {}

    /** 预测快照实体：映射 consumption_snapshot 表整行。 */
    public record ConsumptionSnapshot(
            Long id,                    // 主键
            Long itemId,                // 物品主键
            LocalDate snapshotDate,     // 快照业务日
            Integer sampleCount,        // 样本数
            BigDecimal totalConsumed,   // 出库总量
            Integer windowDays,         // 窗口天数
            BigDecimal dailyRate,       // 日速率
            Integer daysLeft,           // 剩余天数
            LocalDate predictedEmptyDate, // 预计耗尽日
            Integer alertDays,          // 提醒提前量
            String status,              // 状态
            String reason,              // 原因
            LocalDateTime computedAt    // 计算时间
    ) {}

    /** 应用配置实体：映射 app_config 表整行。 */
    public record AppConfig(
            String key,         // 配置键
            String value,       // 配置值
            String description  // 描述
    ) {}
}
