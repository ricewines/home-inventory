package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.util.DateSupport;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.ricewines.inventory.jooq.tables.AppUser.APP_USER;
import static io.github.ricewines.inventory.jooq.tables.Category.CATEGORY;
import static io.github.ricewines.inventory.jooq.tables.ConsumptionProfile.CONSUMPTION_PROFILE;
import static io.github.ricewines.inventory.jooq.tables.Item.ITEM;
import static io.github.ricewines.inventory.jooq.tables.Location.LOCATION;
import static io.github.ricewines.inventory.jooq.tables.Reminder.REMINDER;
import static io.github.ricewines.inventory.jooq.tables.StockTxn.STOCK_TXN;
import static io.github.ricewines.inventory.jooq.tables.UserFeedback.USER_FEEDBACK;

/**
 * 操作类业务：采购入库、临期处理、提醒、反馈、备份导入导出。
 * 采购入库按“实际采购量”入库（可多于或少于建议量），并写 in 流水。
 */
@Service
public class OperationService {
    private final DSLContext dsl;
    private final ConsumptionService consumption;
    private final TemporalService temporal;

    public OperationService(DSLContext dsl, ConsumptionService consumption, TemporalService temporal) {
        this.dsl = dsl;
        this.consumption = consumption;
        this.temporal = temporal;
    }

    /** 采购入库：按实际采购量增加库存，可同时更新单价。 */
    @Transactional
    public Map<String, Object> purchase(Long itemId, Dtos.PurchaseInput in) {
        var item = dsl.selectFrom(ITEM).where(ITEM.ID.eq(itemId)).fetchOne();
        if (item == null) throw AppError.of("E2000", "物品不存在: " + itemId);
        BigDecimal add = in.qty() == null ? BigDecimal.ZERO : in.qty();
        if (add.signum() <= 0) throw AppError.of("E1003", "采购数量必须大于 0");
        BigDecimal after = item.getQty().add(add);
        var upd = dsl.update(ITEM).set(ITEM.QTY, after)
                .set(ITEM.UPDATED_AT, LocalDateTime.now());
        BigDecimal unitPrice = in.unitPrice();
        if (unitPrice != null && unitPrice.signum() > 0) {
            upd = upd.set(ITEM.PRICE, unitPrice.setScale(2, RoundingMode.HALF_UP));
        }
        upd.where(ITEM.ID.eq(itemId)).execute();
        LocalDate bizDate = DateSupport.parseBizDate(in.bizDate());
        String note = in.note() == null || in.note().isBlank() ? "采购入库" : "采购入库: " + in.note();
        dsl.insertInto(STOCK_TXN)
                .set(STOCK_TXN.ITEM_ID, itemId)
                .set(STOCK_TXN.TXN_TYPE, "in")
                .set(STOCK_TXN.QTY_DELTA, add)
                .set(STOCK_TXN.QTY_AFTER, after)
                .set(STOCK_TXN.BIZ_DATE, bizDate)
                .set(STOCK_TXN.NOTE, note)
                .execute();
        var updated = dsl.selectFrom(ITEM).where(ITEM.ID.eq(itemId)).fetchOne();
        temporal.recordItem(updated, "UPDATE");
        // 采购入库后重置消耗画像缓存
        consumption.handle(itemId, "purchased");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("itemId", itemId);
        out.put("qtyBefore", item.getQty());
        out.put("qtyAdded", add);
        out.put("qtyAfter", after);
        out.put("unitPrice", unitPrice);
        return out;
    }

    /** 临期处理：used 已用出库 / discarded 丢弃报废 / deferred 延期。 */
    @Transactional
    public Map<String, Object> handleExpiry(Long itemId, String action, BigDecimal qty, String bizDateInput) {
        var item = dsl.selectFrom(ITEM).where(ITEM.ID.eq(itemId)).fetchOne();
        if (item == null) throw AppError.of("E2000", "物品不存在: " + itemId);
        if (action == null) throw AppError.of("E1000", "缺少处理动作");
        String type = switch (action) {
            case "used" -> "out";
            case "discarded" -> "scrap";
            case "deferred" -> null;
            default -> throw AppError.of("E1000", "未知处理动作: " + action);
        };
        if (type == null) {
            return Map.of("itemId", itemId, "action", action);
        }
        BigDecimal delta = qty == null || qty.signum() <= 0 ? item.getQty() : qty.min(item.getQty());
        BigDecimal after = item.getQty().subtract(delta).max(BigDecimal.ZERO);
        LocalDate bizDate = DateSupport.parseBizDate(bizDateInput);
        dsl.update(ITEM).set(ITEM.QTY, after)
                .set(ITEM.UPDATED_AT, LocalDateTime.now())
                .where(ITEM.ID.eq(itemId)).execute();
        dsl.insertInto(STOCK_TXN)
                .set(STOCK_TXN.ITEM_ID, itemId)
                .set(STOCK_TXN.TXN_TYPE, type)
                .set(STOCK_TXN.QTY_DELTA, delta.negate())
                .set(STOCK_TXN.QTY_AFTER, after)
                .set(STOCK_TXN.BIZ_DATE, bizDate)
                .set(STOCK_TXN.NOTE, "discarded".equals(action) ? "丢弃报废" : "临期已用")
                .execute();
        temporal.recordItem(dsl.selectFrom(ITEM).where(ITEM.ID.eq(itemId)).fetchOne(), "UPDATE");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("itemId", itemId);
        out.put("action", action);
        out.put("qtyAfter", after);
        return out;
    }

    public List<Map<String, Object>> pendingReminders() {
        var rows = dsl.selectFrom(REMINDER)
                .where(REMINDER.STATUS.eq("pending"))
                .orderBy(REMINDER.CREATED_AT.desc()).fetch();
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("itemId", r.getItemId());
            m.put("type", r.getType());
            m.put("level", r.getLevel());
            m.put("dueDate", r.getDueDate() == null ? null : r.getDueDate().toString());
            m.put("status", r.getStatus());
            m.put("createdAt", r.getCreatedAt() == null ? null : r.getCreatedAt().toString());
            out.add(m);
        }
        return out;
    }

    public List<Map<String, Object>> categories() {
        List<Map<String, Object>> out = new ArrayList<>();
        dsl.selectFrom(CATEGORY).orderBy(CATEGORY.ID.asc()).fetch().forEach(c -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.getId());
            m.put("name", c.getName());
            m.put("defaultYears", c.getDefaultYears());
            m.put("icon", c.getIcon());
            out.add(m);
        });
        return out;
    }

    @Transactional
    public Map<String, Object> addFeedback(String username, Dtos.FeedbackInput in) {
        if (in.content() == null || in.content().isBlank()) throw AppError.of("E1001", "反馈内容不能为空");
        String category = in.category() == null || in.category().isBlank() ? "other" : in.category();
        Long userId = null;
        if (username != null) {
            var u = dsl.selectFrom(APP_USER).where(APP_USER.USERNAME.eq(username)).fetchOne();
            if (u != null) userId = u.getId();
        }
        dsl.insertInto(USER_FEEDBACK)
                .set(USER_FEEDBACK.USER_ID, userId)
                .set(USER_FEEDBACK.CATEGORY, category)
                .set(USER_FEEDBACK.CONTENT, in.content())
                .set(USER_FEEDBACK.CONTACT, in.contact())
                .set(USER_FEEDBACK.STATUS, "open")
                .execute();
        Long id = dsl.select(org.jooq.impl.DSL.max(USER_FEEDBACK.ID)).from(USER_FEEDBACK).fetchOne(0, Long.class);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("category", category);
        out.put("status", "open");
        return out;
    }

    public List<Map<String, Object>> feedbackList() {
        var rows = dsl.selectFrom(USER_FEEDBACK).orderBy(USER_FEEDBACK.CREATED_AT.desc()).limit(200).fetch();
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("userId", r.getUserId());
            m.put("category", r.getCategory());
            m.put("content", r.getContent());
            m.put("contact", r.getContact());
            m.put("status", r.getStatus());
            m.put("createdAt", r.getCreatedAt() == null ? null : r.getCreatedAt().toString());
            out.add(m);
        }
        return out;
    }

    /** 全量导出：返回结构化 JSON（前端可另存为文件）。 */
    public Map<String, Object> exportAll() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schemaVersion", 1);
        out.put("exportedAt", Instant.now().toString());
        out.put("locations", dsl.selectFrom(LOCATION).orderBy(LOCATION.CODE.asc()).fetch()
                .map(r -> Map.of("code", r.getCode(), "name", r.getName(), "level", r.getLevel(),
                        "parentId", r.getParentId() == null ? "" : r.getParentId(), "sortOrder", r.getSortOrder())));
        out.put("items", dsl.selectFrom(ITEM).fetch().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId()); m.put("name", r.getName()); m.put("categoryId", r.getCategoryId());
            m.put("qty", r.getQty()); m.put("unit", r.getUnit()); m.put("locationCode", r.getLocationCode());
            m.put("price", r.getPrice()); m.put("status", r.getStatus());
            return m;
        }));
        out.put("stockTxns", dsl.selectFrom(STOCK_TXN).orderBy(STOCK_TXN.ID.asc()).fetch()
                .map(r -> Map.of("itemId", r.getItemId(), "txnType", r.getTxnType(),
                        "qtyDelta", r.getQtyDelta(), "qtyAfter", r.getQtyAfter(),
                        "note", r.getNote() == null ? "" : r.getNote())));
        return out;
    }

    /** 合并导入：仅导入 locations 与 items，已存在编码/名称跳过，逐行校验。 */
    @Transactional
    @SuppressWarnings("unchecked")
    public Map<String, Object> importData(Map<String, Object> payload) {
        if (payload == null) throw AppError.of("E4000", "导入内容为空");
        int importedLocations = 0, importedItems = 0, failed = 0;
        Object locs = payload.get("locations");
        if (locs instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m)) { failed++; continue; }
                String code = m.get("code") == null ? null : m.get("code").toString();
                String name = m.get("name") == null ? null : m.get("name").toString();
                String level = m.get("level") == null ? null : m.get("level").toString();
                if (code == null || name == null || level == null) { failed++; continue; }
                if (dsl.fetchCount(LOCATION, LOCATION.CODE.eq(code)) > 0) continue;
                dsl.insertInto(LOCATION)
                        .set(LOCATION.CODE, code).set(LOCATION.NAME, name).set(LOCATION.LEVEL, level)
                        .execute();
                temporal.recordLocation(dsl.selectFrom(LOCATION).where(LOCATION.CODE.eq(code)).fetchOne(), "INSERT");
                importedLocations++;
            }
        }
        Object items = payload.get("items");
        if (items instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m)) { failed++; continue; }
                try {
                    String name = String.valueOf(m.get("name"));
                    Long categoryId = m.get("categoryId") == null ? null : Long.valueOf(m.get("categoryId").toString());
                    Object qv = m.get("qty");
                    BigDecimal qty = new BigDecimal(qv == null ? "0" : qv.toString());
                    String unit = String.valueOf(m.get("unit"));
                    String locationCode = String.valueOf(m.get("locationCode"));
                    if (dsl.fetchCount(LOCATION, LOCATION.CODE.eq(locationCode)) == 0) { failed++; continue; }
                    dsl.insertInto(ITEM)
                            .set(ITEM.NAME, name).set(ITEM.CATEGORY_ID, categoryId)
                            .set(ITEM.QTY, qty).set(ITEM.UNIT, unit)
                            .set(ITEM.LOCATION_CODE, locationCode)
                            .set(ITEM.STATUS, "active").execute();
                    Long newId = dsl.select(org.jooq.impl.DSL.max(ITEM.ID)).from(ITEM).fetchOne(0, Long.class);
                    if (newId != null) {
                        temporal.recordItem(dsl.selectFrom(ITEM).where(ITEM.ID.eq(newId)).fetchOne(), "INSERT");
                    }
                    importedItems++;
                } catch (Exception e) {
                    failed++;
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("importedLocations", importedLocations);
        out.put("importedItems", importedItems);
        out.put("failed", failed);
        return out;
    }
}
