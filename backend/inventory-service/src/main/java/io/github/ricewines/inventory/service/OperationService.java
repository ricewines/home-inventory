package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.repository.*;
import io.github.ricewines.inventory.util.DateSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 操作类业务：采购入库、临期处理、提醒、反馈、备份导入导出。
 * 采购入库按“实际采购量”入库（可多于或少于建议量），并写 in 流水。
 * jOOQ 访问由各 Repository 承担，本类只做业务编排并返回 Views POJO。
 *
 * @author 池老师
 */
@Service
public class OperationService {
    private final ItemRepository items;           // 物品数据访问
    private final TxnRepository txns;             // 流水数据访问
    private final CategoryRepository categories;  // 分类数据访问
    private final ReminderRepository reminders;   // 提醒数据访问
    private final FeedbackRepository feedbacks;   // 反馈数据访问
    private final UserRepository users;           // 用户数据访问
    private final BackupRepository backup;        // 备份数据访问
    private final ConsumptionService consumption; // 消耗预测服务
    private final TemporalService temporal;       // 时态版本记录

    public OperationService(ItemRepository items, TxnRepository txns,
                            CategoryRepository categories, ReminderRepository reminders,
                            FeedbackRepository feedbacks, UserRepository users,
                            BackupRepository backup, ConsumptionService consumption,
                            TemporalService temporal) {
        this.items = items;
        this.txns = txns;
        this.categories = categories;
        this.reminders = reminders;
        this.feedbacks = feedbacks;
        this.users = users;
        this.backup = backup;
        this.consumption = consumption;
        this.temporal = temporal;
    }

    /** 采购入库：按实际采购量增加库存，可同时更新单价。 */
    @Transactional
    public Views.PurchaseResultView purchase(Long itemId, Dtos.PurchaseInput in) {
        // 1. 读取物品并校验数量
        var item = items.findById(itemId)
                .orElseThrow(() -> AppError.of("E2000", "物品不存在: " + itemId));
        BigDecimal add = in.qty() == null ? BigDecimal.ZERO : in.qty();
        if (add.signum() <= 0) throw AppError.of("E1003", "采购数量必须大于 0");
        BigDecimal after = item.qty().add(add);
        // 2. 更新数量与单价（单价为正才更新，保留 2 位小数）
        BigDecimal unitPrice = in.unitPrice();
        items.updateQty(itemId, after, java.time.LocalDateTime.now());
        if (unitPrice != null && unitPrice.signum() > 0) {
            items.updatePriceIfPositive(itemId, unitPrice.setScale(2, RoundingMode.HALF_UP));
        }
        // 3. 写采购入库流水
        LocalDate bizDate = DateSupport.parseBizDate(in.bizDate());
        String note = in.note() == null || in.note().isBlank() ? "采购入库" : "采购入库: " + in.note();
        txns.append(itemId, "in", add, after, note, bizDate);
        // 4. 记录时态版本并重置消耗画像缓存
        temporal.recordItem(items.findById(itemId).orElseThrow(), "UPDATE");
        consumption.handle(itemId, "purchased");
        // 5. 组装采购结果视图
        return new Views.PurchaseResultView(itemId, item.qty(), add, after, unitPrice);
    }

    /** 临期处理：used 已用出库 / discarded 丢弃报废 / deferred 延期。 */
    @Transactional
    public Views.ExpiryHandleResultView handleExpiry(Long itemId, String action,
                                                     BigDecimal qty, String bizDateInput) {
        // 1. 读取物品并校验动作
        var item = items.findById(itemId)
                .orElseThrow(() -> AppError.of("E2000", "物品不存在: " + itemId));
        if (action == null) throw AppError.of("E1000", "缺少处理动作");
        String type = switch (action) {
            case "used" -> "out";
            case "discarded" -> "scrap";
            case "deferred" -> null;
            default -> throw AppError.of("E1000", "未知处理动作: " + action);
        };
        // 2. deferred 延期：只回动作，不改库存
        if (type == null) {
            return new Views.ExpiryHandleResultView(itemId, action, null);
        }
        // 3. 计算处理数量与处理后库存
        BigDecimal delta = qty == null || qty.signum() <= 0 ? item.qty() : qty.min(item.qty());
        BigDecimal after = item.qty().subtract(delta).max(BigDecimal.ZERO);
        LocalDate bizDate = DateSupport.parseBizDate(bizDateInput);
        // 4. 更新库存、写流水、记录时态版本
        items.updateQty(itemId, after, java.time.LocalDateTime.now());
        txns.append(itemId, type, delta.negate(), after,
                "discarded".equals(action) ? "丢弃报废" : "临期已用", bizDate);
        temporal.recordItem(items.findById(itemId).orElseThrow(), "UPDATE");
        return new Views.ExpiryHandleResultView(itemId, action, after);
    }

    /** 查询待处理提醒。 */
    public List<Views.ReminderView> pendingReminders() {
        return reminders.findPending().stream()
                .map(r -> new Views.ReminderView(
                        r.id(), r.itemId(), r.type(), r.level(),
                        str(r.dueDate()), r.status(), str(r.createdAt())))
                .toList();
    }

    /** 查询分类字典。 */
    public List<Views.CategoryView> categories() {
        return categories.findAll().stream()
                .map(c -> new Views.CategoryView(c.id(), c.name(), c.defaultYears(), c.icon()))
                .toList();
    }

    /** 新增反馈（匿名可用）。 */
    @Transactional
    public Views.FeedbackCreateView addFeedback(String username, Dtos.FeedbackInput in) {
        if (in.content() == null || in.content().isBlank()) throw AppError.of("E1001", "反馈内容不能为空");
        String category = in.category() == null || in.category().isBlank() ? "other" : in.category();
        // 已登录用户关联 userId，匿名则为 null
        Long userId = null;
        if (username != null) {
            userId = users.findByUsername(username).map(u -> u.id()).orElse(null);
        }
        Long id = feedbacks.insert(userId, category, in.content(), in.contact());
        return new Views.FeedbackCreateView(id, category, "open");
    }

    /** 查询反馈列表。 */
    public List<Views.FeedbackView> feedbackList() {
        return feedbacks.findRecent().stream()
                .map(r -> new Views.FeedbackView(
                        r.id(), r.userId(), r.category(), r.content(), r.contact(),
                        r.status(), str(r.createdAt())))
                .toList();
    }

    /** 全量导出：组装备份视图（前端可另存为文件）。 */
    public Views.BackupExportView exportAll() {
        return new Views.BackupExportView(
                1,                          // 结构版本
                Instant.now().toString(),   // 导出时间戳
                backup.exportLocations(),   // 位置清单
                backup.exportItems(),       // 物品清单
                backup.exportTxns());       // 流水清单
    }

    /** 合并导入：仅导入 locations 与 items，已存在编码跳过，逐行校验。 */
    @Transactional
    @SuppressWarnings("unchecked")
    public Views.ImportResultView importData(Map<String, Object> payload) {
        if (payload == null) throw AppError.of("E4000", "导入内容为空");
        int importedLocations = 0;
        int importedItems = 0;
        int failed = 0;
        // 1. 导入位置
        Object locs = payload.get("locations");
        if (locs instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m)) { failed++; continue; }
                String code = m.get("code") == null ? null : m.get("code").toString();
                String name = m.get("name") == null ? null : m.get("name").toString();
                String level = m.get("level") == null ? null : m.get("level").toString();
                if (code == null || name == null || level == null) { failed++; continue; }
                if (backup.locationExists(code)) continue;
                backup.insertLocation(code, name, level);
                temporal.recordLocation(backup.findLocation(code), "INSERT");
                importedLocations++;
            }
        }
        // 2. 导入物品
        Object itemsPayload = payload.get("items");
        if (itemsPayload instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m)) { failed++; continue; }
                try {
                    String name = String.valueOf(m.get("name"));
                    Long categoryId = m.get("categoryId") == null ? null
                            : Long.valueOf(m.get("categoryId").toString());
                    Object qv = m.get("qty");
                    BigDecimal qty = new BigDecimal(qv == null ? "0" : qv.toString());
                    String unit = String.valueOf(m.get("unit"));
                    String locationCode = String.valueOf(m.get("locationCode"));
                    if (!backup.locationExists(locationCode)) { failed++; continue; }
                    Long newId = backup.insertItem(name, categoryId, qty, unit, locationCode);
                    if (newId != null) {
                        temporal.recordItem(backup.findItem(newId), "INSERT");
                    }
                    importedItems++;
                } catch (Exception e) {
                    failed++;
                }
            }
        }
        return new Views.ImportResultView(importedLocations, importedItems, failed);
    }

    /** 对象转字符串（null 返回 null）。 */
    private static String str(Object o) {
        return o == null ? null : o.toString();
    }
}
