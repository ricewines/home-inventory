package io.github.ricewines.inventory.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * 输出视图 POJO 集合（Controller 直接返回，替代原 Map<String,Object>）。
 *
 * 字段声明顺序与原 LinkedHashMap 的 put 顺序一一对应，Jackson 按声明顺序序列化，
 * 保证对外 JSON 结构零变化；日期字段统一用 String（沿用原 str() 的 toString 口径）。
 * 配合全局 default-property-inclusion=non_null，null 字段自动省略，与原 Map 行为一致。
 *
 * @author 池老师
 */
public final class Views {
    private Views() {}

    // ---------------- 物品台账 ----------------

    /** 物品快照视图：台账单品、列表、检索、临期看板、补货清单共用。 */
    public record ItemView(
            Long id,                    // 物品主键
            String name,                // 物品名称
            Long categoryId,            // 分类主键
            String brand,               // 品牌
            String model,               // 型号
            BigDecimal qty,             // 当前数量
            String unit,                // 单位
            String locationCode,        // 五级位置编码
            BigDecimal price,           // 购买单价
            String purchaseDate,        // 购买日期 yyyy-MM-dd
            String expiryDate,          // 到期日期 yyyy-MM-dd
            String warrantyDate,        // 保修到期日 yyyy-MM-dd
            Integer useYears,           // 已用年限
            BigDecimal lowStock,        // 低库存阈值
            BigDecimal targetStock,     // 目标库存
            String barcode,             // 条码
            String note,                // 备注
            String status,              // 状态 active/archived/deleted
            String createdAt,           // 创建时间戳
            String updatedAt,           // 更新时间戳
            Long daysLeft,              // 距到期天数
            String expiryStatus,        // 临期分级 untracked/expired/urgent/warn/normal
            String stockStatus,         // 库存分级 untracked/low/normal
            BigDecimal suggestedQty,    // 建议补货量
            BigDecimal currentValue,    // 当前估值
            String warrantyStatus       // 保修状态 untracked/due/normal
    ) {}

    /** 分页物品列表视图。 */
    public record ItemPageView(
            List<ItemView> items,       // 当前页物品
            int total,                  // 命中总数
            int page,                   // 当前页码
            int size                    // 每页大小
    ) {}

    /** 五级位置树节点（children 递归，items 仅供新增位置接口返回空列表）。 */
    public record LocationNodeView(
            Long id,                        // 位置主键
            String code,                    // 位置编码
            String name,                    // 位置名称
            String level,                   // 层级 H/R/Z/C/S
            Long parentId,                  // 父节点主键
            Integer sortOrder,              // 同级排序
            List<LocationNodeView> children,// 子节点列表
            List<?> items                   // 新增位置的物品列表（树节点为 null，序列化时省略）
    ) {}

    /** 库存流水视图。 */
    public record TxnView(
            Long id,                // 流水主键
            Long itemId,            // 物品主键
            String txnType,         // 流水类型 in/out/scrap/return/loan_out
            BigDecimal qtyDelta,    // 数量变动
            BigDecimal qtyAfter,    // 变动后数量
            String bizDate,         // 业务日期 yyyy-MM-dd
            String note,            // 备注
            String createdAt        // 写入时间戳
    ) {}

    // ---------------- 临期 / 资产 ----------------

    /** 临期看板视图。 */
    public record ExpiryBoardView(
            List<ItemView> expired,     // 已过期物品
            List<ItemView> urgent,      // 紧急物品
            List<ItemView> warn,        // 预警物品
            int untrackedCount,         // 未登记效期数量
            int totalActive             // 在库总数
    ) {}

    /** 资产汇总中的单分类明细。 */
    public record CategoryAssetView(
            String category,        // 分类名称（含兜底「未分类」）
            BigDecimal value,       // 该分类当前估值小计
            int count               // 该分类物品件数
    ) {}

    /** 资产汇总视图。 */
    public record AssetSummaryView(
            BigDecimal totalValue,          // 当前总估值（2 位小数）
            BigDecimal originalValue,       // 原始购价总额（2 位小数）
            int itemCount,                  // 在库件数
            List<CategoryAssetView> byCategory // 分类明细
    ) {}

    // ---------------- 操作类 ----------------

    /** 采购入库结果。 */
    public record PurchaseResultView(
            Long itemId,            // 物品主键
            BigDecimal qtyBefore,   // 采购前数量
            BigDecimal qtyAdded,    // 本次入库数量
            BigDecimal qtyAfter,    // 采购后数量
            BigDecimal unitPrice    // 本次单价
    ) {}

    /** 临期处理结果（deferred 分支 qtyAfter 为 null，序列化时省略）。 */
    public record ExpiryHandleResultView(
            Long itemId,            // 物品主键
            String action,          // 处理动作 used/discarded/deferred
            BigDecimal qtyAfter     // 处理后数量
    ) {}

    /** 提醒记录视图。 */
    public record ReminderView(
            Long id,            // 提醒主键
            Long itemId,        // 物品主键
            String type,        // 提醒类型
            String level,       // 级别 urgent/warn/info
            String dueDate,     // 到期日 yyyy-MM-dd
            String status,      // 状态 pending/handled/ignored
            String createdAt    // 创建时间戳
    ) {}

    /** 分类字典视图。 */
    public record CategoryView(
            Long id,            // 分类主键
            String name,        // 分类名称
            Integer defaultYears, // 默认折旧年限
            String icon         // 图标标识
    ) {}

    /** 反馈提交结果。 */
    public record FeedbackCreateView(
            Long id,        // 反馈主键
            String category,// 反馈分类
            String status   // 状态 open
    ) {}

    /** 反馈列表条目。 */
    public record FeedbackView(
            Long id,            // 反馈主键
            Long userId,        // 提交用户主键（匿名时为 null）
            String category,    // 反馈分类
            String content,     // 反馈内容
            String contact,     // 联系方式
            String status,      // 处理状态
            String createdAt    // 创建时间戳
    ) {}

    /** 备份导出的位置条目。 */
    public record LocationBackupView(
            String code,        // 位置编码
            String name,        // 位置名称
            String level,       // 层级
            Object parentId,    // 父主键（原逻辑：null 时为空字符串）
            Integer sortOrder   // 排序
    ) {}

    /** 备份导出的物品条目。 */
    public record ItemBackupView(
            Long id,            // 物品主键
            String name,        // 物品名称
            Long categoryId,    // 分类主键
            BigDecimal qty,     // 数量
            String unit,        // 单位
            String locationCode,// 位置编码
            BigDecimal price,   // 单价
            String status       // 状态
    ) {}

    /** 备份导出的流水条目。 */
    public record TxnBackupView(
            Long itemId,        // 物品主键
            String txnType,     // 流水类型
            BigDecimal qtyDelta,// 数量变动
            BigDecimal qtyAfter,// 变动后数量
            String note         // 备注（原逻辑：null 时为空字符串）
    ) {}

    /** 备份全量导出视图。 */
    public record BackupExportView(
            int schemaVersion,                  // 结构版本
            String exportedAt,                  // 导出时间戳（ISO）
            List<LocationBackupView> locations, // 位置清单
            List<ItemBackupView> items,         // 物品清单
            List<TxnBackupView> stockTxns       // 流水清单
    ) {}

    /** 备份导入结果。 */
    public record ImportResultView(
            int importedLocations,  // 成功导入位置数
            int importedItems,      // 成功导入物品数
            int failed              // 失败行数
    ) {}

    // ---------------- 消耗预测 ----------------

    /** 预测视图：单品预测、预测看板、重算结果共用（计算中间结果亦用此 POJO）。 */
    public record ForecastView(
            Long itemId,                // 物品主键
            String name,                // 物品名称
            BigDecimal qty,             // 当前数量
            String unit,                // 单位
            String locationCode,        // 位置编码
            int sampleCount,            // 窗口内出库样本数
            BigDecimal totalConsumed,   // 窗口内出库总量
            int windowDays,             // 统计窗口天数
            BigDecimal dailyRate,       // 日消耗速率
            Integer daysLeft,           // 预计剩余天数
            String predictedEmptyDate,  // 预计耗尽日 yyyy-MM-dd
            BigDecimal suggestedQty,    // 建议补货量
            int alertDays,              // 提醒提前量
            String status,              // 预测状态
            String reason               // 状态原因
    ) {}

    /** 合并补货清单条目：阈值路径 + 预测路径去重后的结果。 */
    public record RestockView(
            Long itemId,                // 物品主键
            String name,                // 物品名称
            BigDecimal qty,             // 当前数量
            String unit,                // 单位
            String locationCode,        // 位置编码
            Integer daysLeft,           // 预计剩余天数（阈值路径为 null）
            String predictedEmptyDate,  // 预计耗尽日（阈值路径为 null）
            BigDecimal dailyRate,       // 日消耗速率（阈值路径为 null）
            List<String> sources,       // 命中来源 threshold/predicted
            BigDecimal suggestedQty     // 建议补货量（缺省归零）
    ) {}

    /** 全量重算结果。 */
    public record RecalcResultView(
            int updated,        // 重算物品数
            int predicted,      // 命中预测数
            int skippedDedup,   // 幂等跳过标记
            String scanDate     // 巡检日期
    ) {}

    // ---------------- 认证 ----------------

    /** 登录/注册/设备免登录返回的会话视图。 */
    public record SessionView(
            String token,           // 会话令牌
            String username,        // 登录账号
            String displayName,     // 显示名
            String role,            // 角色 admin/member
            long expiresInHours     // 有效期（小时）
    ) {}

    /** 当前会话用户名视图（/api/auth/me）。 */
    public record MeView(String username) {}

    // ---------------- 时态 ----------------

    /** 物品历史快照（item_history.snapshot 子对象）。 */
    public record ItemSnapshotView(
            String name,                // 名称
            Long categoryId,            // 分类主键
            String brand,               // 品牌
            String model,               // 型号
            BigDecimal qty,             // 数量
            String unit,                // 单位
            String locationCode,        // 位置编码
            BigDecimal price,           // 单价
            String purchaseDate,        // 购买日期
            String expiryDate,          // 到期日期
            String warrantyDate,        // 保修到期日
            Integer useYears,           // 已用年限
            BigDecimal lowStock,        // 低库存阈值
            BigDecimal targetStock,     // 目标库存
            String barcode,             // 条码
            String note,                // 备注
            String status               // 状态
    ) {}

    /** 物品历史版本视图。 */
    public record ItemHistoryView(
            Long historyId,             // 历史主键
            Long itemId,                // 物品主键
            String changeType,          // 变更类型
            String changedBy,           // 操作人
            String validFrom,           // 系统时间区间起
            String validTo,             // 系统时间区间止
            ItemSnapshotView snapshot   // 当时的字段快照
    ) {}

    /** 某业务时点的物品视图（历史版本 + 时点库存）。 */
    public record ItemAsOfView(
            Long historyId,             // 历史主键
            Long itemId,                // 物品主键
            String changeType,          // 变更类型
            String changedBy,           // 操作人
            String validFrom,           // 系统时间区间起
            String validTo,             // 系统时间区间止
            ItemSnapshotView snapshot,  // 字段快照
            String asOf,                // 查询时点 yyyy-MM-dd
            BigDecimal qtyAsOf          // 该时点库存
    ) {}

    /** 配置历史版本视图。 */
    public record ConfigHistoryView(
            Long historyId,     // 历史主键
            String key,         // 配置键
            String value,       // 配置值
            String description, // 描述
            String changeType,  // 变更类型
            String changedBy,   // 操作人
            String validFrom,   // 系统时间区间起
            String validTo      // 系统时间区间止
    ) {}

    /** 每日预测快照视图。 */
    public record ConsumptionSnapshotView(
            Long id,                    // 快照主键
            Long itemId,                // 物品主键
            String snapshotDate,        // 快照业务日
            Integer sampleCount,        // 样本数
            BigDecimal totalConsumed,   // 出库总量
            Integer windowDays,         // 窗口天数
            BigDecimal dailyRate,       // 日速率
            Integer daysLeft,           // 剩余天数
            String predictedEmptyDate,  // 预计耗尽日
            Integer alertDays,          // 提醒提前量
            String status,              // 状态
            String reason,              // 原因
            String computedAt           // 计算时间戳
    ) {}
}
