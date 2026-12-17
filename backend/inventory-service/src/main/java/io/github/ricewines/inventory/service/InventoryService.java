package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.domain.ExpiryPolicy;
import io.github.ricewines.inventory.domain.LocationCodes;
import io.github.ricewines.inventory.domain.ValuationCalculator;
import io.github.ricewines.inventory.util.DateSupport;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.ricewines.inventory.jooq.tables.Category.CATEGORY;
import static io.github.ricewines.inventory.jooq.tables.Item.ITEM;
import static io.github.ricewines.inventory.jooq.tables.Location.LOCATION;
import static io.github.ricewines.inventory.jooq.tables.LocationHistory.LOCATION_HISTORY;
import static io.github.ricewines.inventory.jooq.tables.StockTxn.STOCK_TXN;

/**
 * 核心业务服务：物品台账、库存流水、五级位置、临期、补货、资产与检索。
 * 计算口径集中在 Config 与静态辅助方法，返回统一 Map 视图供前端直接消费。
 */
@Service
public class InventoryService {
    private final DSLContext dsl;
    private final ConfigService cfg;
    private final TemporalService temporal;

    public InventoryService(DSLContext dsl, ConfigService cfg, TemporalService temporal) {
        this.dsl = dsl;
        this.cfg = cfg;
        this.temporal = temporal;
    }

    // ==================== 物品 ====================

    @Transactional
    public Map<String, Object> addItem(Dtos.ItemCreate in) {
        validateItem(in.name(), in.categoryId(), in.qty(), in.unit(), in.locationCode(),
                in.purchaseDate(), in.expiryDate());
        if (in.categoryId() != null && dsl.fetchCount(CATEGORY, CATEGORY.ID.eq(in.categoryId())) == 0) {
            throw AppError.of("E2000", "分类不存在");
        }
        if (in.locationCode() != null && dsl.fetchCount(LOCATION, LOCATION.CODE.eq(in.locationCode())) == 0) {
            throw AppError.of("E2000", "位置编码不存在: " + in.locationCode());
        }
        dsl.insertInto(ITEM)
                .set(ITEM.NAME, in.name())
                .set(ITEM.CATEGORY_ID, in.categoryId())
                .set(ITEM.BRAND, in.brand())
                .set(ITEM.MODEL, in.model())
                .set(ITEM.QTY, nz(in.qty()))
                .set(ITEM.UNIT, in.unit())
                .set(ITEM.LOCATION_CODE, in.locationCode())
                .set(ITEM.PRICE, in.price())
                .set(ITEM.PURCHASE_DATE, date(in.purchaseDate()))
                .set(ITEM.EXPIRY_DATE, date(in.expiryDate()))
                .set(ITEM.WARRANTY_DATE, date(in.warrantyDate()))
                .set(ITEM.USE_YEARS, in.useYears())
                .set(ITEM.LOW_STOCK, in.lowStock())
                .set(ITEM.TARGET_STOCK, in.targetStock())
                .set(ITEM.BARCODE, in.barcode())
                .set(ITEM.NOTE, in.note())
                .set(ITEM.STATUS, "active")
                .execute();
        Long id = dsl.select(org.jooq.impl.DSL.max(ITEM.ID)).from(ITEM).fetchOne(0, Long.class);
        // 初始入库流水：数量为 0 时也记录一条便于追溯
        appendTxn(id, "in", nz(in.qty()), nz(in.qty()), "初始入库", LocalDate.now());
        var created = requireItem(id);
        temporal.recordItem(created, "INSERT");
        return snapshotMap(created);
    }

    @Transactional
    public Map<String, Object> editItem(Long id, Dtos.ItemPatch p) {
        var old = requireItem(id);
        validateItem(p.name() == null ? old.get(ITEM.NAME) : p.name(),
                p.categoryId() == null ? old.get(ITEM.CATEGORY_ID) : p.categoryId(),
                p.qty() == null ? old.get(ITEM.QTY) : p.qty(),
                p.unit() == null ? old.get(ITEM.UNIT) : p.unit(),
                p.locationCode() == null ? old.get(ITEM.LOCATION_CODE) : p.locationCode(),
                p.purchaseDate() == null ? str(old.get(ITEM.PURCHASE_DATE)) : p.purchaseDate(),
                p.expiryDate() == null ? str(old.get(ITEM.EXPIRY_DATE)) : p.expiryDate());
        var upd = dsl.update(ITEM);
        if (p.name() != null) upd.set(ITEM.NAME, p.name());
        if (p.categoryId() != null) upd.set(ITEM.CATEGORY_ID, p.categoryId());
        if (p.brand() != null) upd.set(ITEM.BRAND, p.brand());
        if (p.model() != null) upd.set(ITEM.MODEL, p.model());
        if (p.qty() != null) {
            upd.set(ITEM.QTY, p.qty());
            if (p.qty().compareTo(old.get(ITEM.QTY)) != 0) {
                BigDecimal delta = p.qty().subtract(old.get(ITEM.QTY));
                appendTxn(id, delta.signum() >= 0 ? "in" : "out", delta, p.qty(), "手工修数", LocalDate.now());
            }
        }
        if (p.unit() != null) upd.set(ITEM.UNIT, p.unit());
        if (p.locationCode() != null) upd.set(ITEM.LOCATION_CODE, p.locationCode());
        if (p.price() != null) upd.set(ITEM.PRICE, p.price());
        if (p.purchaseDate() != null) upd.set(ITEM.PURCHASE_DATE, date(p.purchaseDate()));
        if (p.expiryDate() != null) upd.set(ITEM.EXPIRY_DATE, date(p.expiryDate()));
        if (p.warrantyDate() != null) upd.set(ITEM.WARRANTY_DATE, date(p.warrantyDate()));
        if (p.useYears() != null) upd.set(ITEM.USE_YEARS, p.useYears());
        if (p.lowStock() != null) upd.set(ITEM.LOW_STOCK, p.lowStock());
        if (p.targetStock() != null) upd.set(ITEM.TARGET_STOCK, p.targetStock());
        if (p.barcode() != null) upd.set(ITEM.BARCODE, p.barcode());
        if (p.note() != null) upd.set(ITEM.NOTE, p.note());
        if (p.status() != null) upd.set(ITEM.STATUS, p.status());
        upd.set(ITEM.UPDATED_AT, nowTs()).where(ITEM.ID.eq(id)).execute();
        var updated = requireItem(id);
        temporal.recordItem(updated, "UPDATE");
        return snapshotMap(updated);
    }

    @Transactional
    public void archiveItem(Long id) {
        requireItem(id);
        dsl.update(ITEM).set(ITEM.STATUS, "archived").set(ITEM.UPDATED_AT, nowTs())
                .where(ITEM.ID.eq(id)).execute();
        temporal.recordItem(requireItem(id), "UPDATE");
    }

    @Transactional
    public void adjustStock(Long id, Dtos.StockInput in) {
        var item = requireItem(id);
        BigDecimal delta = nz(in.delta());
        BigDecimal qtyAfter;
        if (in.qtyAfter() != null) {
            // 盘点倒推模式：按实际剩余数量反推差额
            qtyAfter = in.qtyAfter();
            delta = qtyAfter.subtract(item.get(ITEM.QTY));
        } else {
            qtyAfter = item.get(ITEM.QTY).add(delta);
        }
        if (qtyAfter.signum() < 0) {
            throw AppError.of("E1003", "库存不足，当前仅剩 " + item.get(ITEM.QTY) + " " + item.get(ITEM.UNIT));
        }
        String type = in.txnType() == null || in.txnType().isBlank()
                ? (delta.signum() >= 0 ? "in" : "out") : in.txnType();
        LocalDate bizDate = DateSupport.parseBizDate(in.bizDate());
        dsl.update(ITEM).set(ITEM.QTY, qtyAfter).set(ITEM.UPDATED_AT, nowTs())
                .where(ITEM.ID.eq(id)).execute();
        appendTxn(id, type, delta, qtyAfter, in.note(), bizDate);
        temporal.recordItem(requireItem(id), "UPDATE");
    }

    public Map<String, Object> listItems(String keyword, Long categoryId, String locationCode,
                                         String status, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.min(200, Math.max(1, size));
        var cond = ITEM.STATUS.ne("deleted");
        if (status != null && !status.isBlank()) cond = cond.and(ITEM.STATUS.eq(status));
        else cond = cond.and(ITEM.STATUS.ne("archived"));
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim() + "%";
            cond = cond.and(ITEM.NAME.likeIgnoreCase(like)
                    .or(ITEM.BRAND.likeIgnoreCase(like))
                    .or(ITEM.MODEL.likeIgnoreCase(like))
                    .or(ITEM.BARCODE.likeIgnoreCase(like)));
        }
        if (categoryId != null) cond = cond.and(ITEM.CATEGORY_ID.eq(categoryId));
        if (locationCode != null && !locationCode.isBlank()) {
            cond = cond.and(ITEM.LOCATION_CODE.eq(locationCode)
                    .or(ITEM.LOCATION_CODE.like(locationCode + ".%")));
        }
        int total = dsl.fetchCount(ITEM, cond);
        var rows = dsl.selectFrom(ITEM).where(cond)
                .orderBy(ITEM.UPDATED_AT.desc())
                .limit(s).offset((p - 1) * s)
                .fetch();
        List<Map<String, Object>> list = rows.stream().map(r -> snapshotMap(r)).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", list);
        out.put("total", total);
        out.put("page", p);
        out.put("size", s);
        return out;
    }

    public Map<String, Object> snapshot(Long id) {
        var item = requireItem(id);
        return snapshotMap(item);
    }

    // ==================== 位置 ====================

    public List<Map<String, Object>> locationTree() {
        var all = dsl.selectFrom(LOCATION).orderBy(LOCATION.CODE.asc()).fetch();
        Map<String, List<Map<String, Object>>> children = new LinkedHashMap<>();
        for (var r : all) {
            String parentCode = parentCodeOf(r.get(LOCATION.CODE));
            children.computeIfAbsent(parentCode == null ? "" : parentCode, k -> new ArrayList<>())
                    .add(locNode(r));
        }
        return buildTree("", children);
    }

    @Transactional
    public Map<String, Object> createLocation(Dtos.LocationCreate in) {
        if (in.name() == null || in.name().isBlank()) throw AppError.of("E1001", "位置名称不能为空");
        String parentCode = in.parentCode();
        if (parentCode == null || parentCode.isBlank()) {
            throw AppError.of("E1001", "必须指定父位置（房屋级由系统初始化）");
        }
        var parent = dsl.selectFrom(LOCATION).where(LOCATION.CODE.eq(parentCode)).fetchOne();
        if (parent == null) throw AppError.of("E2000", "父位置不存在");
        String level = LocationCodes.nextLevel(parent.get(LOCATION.LEVEL));
        if (level == null) throw AppError.of("E1001", "五级位置已到最末级，无法继续添加");
        // 取该父节点下同级别最大编号 +1；同时计入历史编码，保证删除后编号不回收
        var siblings = new java.util.LinkedHashSet<String>();
        siblings.addAll(dsl.select(LOCATION.CODE).from(LOCATION)
                .where(LOCATION.CODE.like(parentCode + "%")).fetch(LOCATION.CODE));
        siblings.addAll(dsl.select(LOCATION_HISTORY.CODE).from(LOCATION_HISTORY)
                .where(LOCATION_HISTORY.CODE.like(parentCode + "%")).fetch(LOCATION_HISTORY.CODE));
        String code = LocationCodes.childCode(parentCode, level, new ArrayList<>(siblings));
        dsl.insertInto(LOCATION)
                .set(LOCATION.CODE, code)
                .set(LOCATION.NAME, in.name())
                .set(LOCATION.LEVEL, level)
                .set(LOCATION.PARENT_ID, parent.getId())
                .execute();
        var rec = dsl.selectFrom(LOCATION).where(LOCATION.CODE.eq(code)).fetchOne();
        temporal.recordLocation(rec, "INSERT");
        Map<String, Object> out = locNode(rec);
        out.put("items", List.of());
        return out;
    }

    @Transactional
    public void renameLocation(String code, String name) {
        if (name == null || name.isBlank()) throw AppError.of("E1001", "名称不能为空");
        int n = dsl.update(LOCATION).set(LOCATION.NAME, name).where(LOCATION.CODE.eq(code)).execute();
        if (n == 0) throw AppError.of("E2000", "位置不存在");
        temporal.recordLocation(dsl.selectFrom(LOCATION).where(LOCATION.CODE.eq(code)).fetchOne(), "UPDATE");
    }

    @Transactional
    public void removeLocation(String code) {
        if (code == null || code.length() <= 3) {
            throw AppError.of("E1001", "房屋级位置不可删除");
        }
        long children = dsl.fetchCount(LOCATION, LOCATION.CODE.like(code + ".%"));
        if (children > 0) throw AppError.of("E1001", "请先删除子位置");
        long items = dsl.fetchCount(ITEM, ITEM.LOCATION_CODE.eq(code));
        if (items > 0) throw AppError.of("E1001", "该位置下仍有 " + items + " 件物品，无法删除");
        var rec = dsl.selectFrom(LOCATION).where(LOCATION.CODE.eq(code)).fetchOne();
        if (rec == null) throw AppError.of("E2000", "位置不存在");
        dsl.deleteFrom(LOCATION).where(LOCATION.CODE.eq(code)).execute();
        // 墓碑版本：保留历史可追溯，当前时点查询自动排除 DELETE
        temporal.recordLocation(rec, "DELETE");
    }

    public List<Map<String, Object>> locationItems(String code) {
        var rows = dsl.selectFrom(ITEM)
                .where(ITEM.STATUS.eq("active"))
                .and(ITEM.LOCATION_CODE.eq(code).or(ITEM.LOCATION_CODE.like(code + ".%")))
                .fetch();
        return rows.stream().map(this::snapshotMap).toList();
    }

    // ==================== 库存流水 ====================

    public List<Map<String, Object>> txns(Long itemId, int limit) {
        var q = dsl.selectFrom(STOCK_TXN);
        var rows = (itemId == null ? q.orderBy(STOCK_TXN.CREATED_AT.desc(), STOCK_TXN.ID.desc())
                : q.where(STOCK_TXN.ITEM_ID.eq(itemId))
                        .orderBy(STOCK_TXN.CREATED_AT.desc(), STOCK_TXN.ID.desc()))
                .limit(Math.min(500, Math.max(1, limit))).fetch();
        List<Map<String, Object>> list = new ArrayList<>();
        for (var r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("itemId", r.getItemId());
            m.put("txnType", r.getTxnType());
            m.put("qtyDelta", r.getQtyDelta());
            m.put("qtyAfter", r.getQtyAfter());
            m.put("bizDate", r.getBizDate() == null ? null : r.getBizDate().toString());
            m.put("note", r.getNote());
            m.put("createdAt", r.getCreatedAt().toString());
            list.add(m);
        }
        return list;
    }

    // ==================== 临期看板 ====================

    public Map<String, Object> expiryBoard() {
        var rows = dsl.selectFrom(ITEM).where(ITEM.STATUS.eq("active")).fetch();
        List<Map<String, Object>> expired = new ArrayList<>();
        List<Map<String, Object>> urgent = new ArrayList<>();
        List<Map<String, Object>> warn = new ArrayList<>();
        int untracked = 0;
        for (var r : rows) {
            var snap = snapshotMap(r);
            String st = (String) snap.get("expiryStatus");
            if ("untracked".equals(st)) { untracked++; continue; }
            if ("expired".equals(st)) expired.add(snap);
            else if ("urgent".equals(st)) urgent.add(snap);
            else if ("warn".equals(st)) warn.add(snap);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("expired", expired);
        out.put("urgent", urgent);
        out.put("warn", warn);
        out.put("untrackedCount", untracked);
        out.put("totalActive", rows.size());
        return out;
    }

    // ==================== 补货与资产 ====================

    public List<Map<String, Object>> restockList() {
        var rows = dsl.selectFrom(ITEM).where(ITEM.STATUS.eq("active")).fetch();
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : rows) {
            if (r.getLowStock() == null) continue;
            if (r.getQty().compareTo(r.getLowStock()) <= 0) {
                Map<String, Object> m = snapshotMap(r);
                out.add(m);
            }
        }
        return out;
    }

    public Map<String, Object> assetSummary() {
        var rows = dsl.selectFrom(ITEM).where(ITEM.STATUS.eq("active")).fetch();
        Map<Long, String> catNames = new LinkedHashMap<>();
        for (var c : dsl.selectFrom(CATEGORY).fetch()) {
            catNames.put(c.getId(), c.getName());
        }
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal original = BigDecimal.ZERO;
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        Map<String, Integer> countByCategory = new LinkedHashMap<>();
        for (var r : rows) {
            BigDecimal v = currentValue(r);
            BigDecimal p = r.get(ITEM.PRICE) == null ? BigDecimal.ZERO : r.get(ITEM.PRICE);
            total = total.add(v);
            original = original.add(p);
            String cat = r.getCategoryId() == null ? "未分类"
                    : catNames.getOrDefault(r.getCategoryId(), "未分类");
            byCategory.merge(cat, v, BigDecimal::add);
            countByCategory.merge(cat, 1, Integer::sum);
        }
        List<Map<String, Object>> byCat = new ArrayList<>();
        for (var e : byCategory.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("category", e.getKey());
            m.put("value", e.getValue());
            m.put("count", countByCategory.get(e.getKey()));
            byCat.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalValue", total.setScale(2, RoundingMode.HALF_UP));
        out.put("originalValue", original.setScale(2, RoundingMode.HALF_UP));
        out.put("itemCount", rows.size());
        out.put("byCategory", byCat);
        return out;
    }

    // ==================== 检索 ====================

    public List<Map<String, Object>> search(String keyword) {
        if (keyword == null || keyword.isBlank()) return List.of();
        String like = "%" + keyword.trim() + "%";
        var rows = dsl.selectFrom(ITEM)
                .where(ITEM.STATUS.eq("active"))
                .and(ITEM.NAME.likeIgnoreCase(like)
                        .or(ITEM.BRAND.likeIgnoreCase(like))
                        .or(ITEM.MODEL.likeIgnoreCase(like))
                        .or(ITEM.BARCODE.likeIgnoreCase(like))
                        .or(ITEM.LOCATION_CODE.likeIgnoreCase(like)))
                .limit(30).fetch();
        return rows.stream().map(this::snapshotMap).toList();
    }

    // ==================== 内部工具 ====================

    private io.github.ricewines.inventory.jooq.tables.records.ItemRecord requireItem(Long id) {
        var r = dsl.selectFrom(ITEM).where(ITEM.ID.eq(id)).fetchOne();
        if (r == null) throw AppError.of("E2000", "物品不存在: " + id);
        if ("deleted".equals(r.getStatus())) throw AppError.of("E2000", "物品已删除: " + id);
        return r;
    }

    private void appendTxn(Long itemId, String type, BigDecimal delta, BigDecimal qtyAfter,
                           String note, LocalDate bizDate) {
        dsl.insertInto(STOCK_TXN)
                .set(STOCK_TXN.ITEM_ID, itemId)
                .set(STOCK_TXN.TXN_TYPE, type)
                .set(STOCK_TXN.QTY_DELTA, delta)
                .set(STOCK_TXN.QTY_AFTER, qtyAfter)
                .set(STOCK_TXN.BIZ_DATE, bizDate == null ? LocalDate.now() : bizDate)
                .set(STOCK_TXN.NOTE, note)
                .execute();
    }

    public Map<String, Object> snapshotMap(io.github.ricewines.inventory.jooq.tables.records.ItemRecord r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("name", r.getName());
        m.put("categoryId", r.getCategoryId());
        m.put("brand", r.get(ITEM.BRAND));
        m.put("model", r.get(ITEM.MODEL));
        m.put("qty", r.getQty());
        m.put("unit", r.getUnit());
        m.put("locationCode", r.getLocationCode());
        m.put("price", r.get(ITEM.PRICE));
        m.put("purchaseDate", str(r.getPurchaseDate()));
        m.put("expiryDate", str(r.getExpiryDate()));
        m.put("warrantyDate", str(r.getWarrantyDate()));
        m.put("useYears", r.getUseYears());
        m.put("lowStock", r.getLowStock());
        m.put("targetStock", r.getTargetStock());
        m.put("barcode", r.get(ITEM.BARCODE));
        m.put("note", r.get(ITEM.NOTE));
        m.put("status", r.getStatus());
        m.put("createdAt", str(r.getCreatedAt()));
        m.put("updatedAt", str(r.getUpdatedAt()));
        // 计算字段
        m.put("daysLeft", daysLeft(r.getExpiryDate()));
        m.put("expiryStatus", expiryStatus(r.getExpiryDate()));
        m.put("stockStatus", stockStatus(r.getQty(), r.getLowStock()));
        m.put("suggestedQty", r.getLowStock() == null ? null
                : suggestedQty(r.getQty(), r.getLowStock(), r.getTargetStock()));
        m.put("currentValue", currentValue(r));
        m.put("warrantyStatus", warrantyStatus(r.getWarrantyDate()));
        return m;
    }

    private Map<String, Object> locNode(io.github.ricewines.inventory.jooq.tables.records.LocationRecord r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("code", r.getCode());
        m.put("name", r.getName());
        m.put("level", r.getLevel());
        m.put("parentId", r.getParentId());
        m.put("sortOrder", r.getSortOrder());
        return m;
    }

    private List<Map<String, Object>> buildTree(String parentCode, Map<String, List<Map<String, Object>>> children) {
        List<Map<String, Object>> nodes = children.getOrDefault(parentCode, List.of());
        for (var n : nodes) {
            String code = (String) n.get("code");
            n.put("children", buildTree(code, children));
        }
        return nodes;
    }

    private String parentCodeOf(String code) {
        int idx = code.lastIndexOf('.');
        return idx < 0 ? null : code.substring(0, idx);
    }

    private BigDecimal suggestedQty(BigDecimal qty, BigDecimal low, BigDecimal target) {
        BigDecimal t = target == null ? low.multiply(BigDecimal.valueOf(2)) : target;
        return t.subtract(qty).max(BigDecimal.ZERO);
    }

    private BigDecimal currentValue(io.github.ricewines.inventory.jooq.tables.records.ItemRecord r) {
        if (r.getPrice() == null || r.getPurchaseDate() == null) return null;
        BigDecimal rate = cfg.decimal("residual_rate", new BigDecimal("0.05"));
        Integer useYears = r.getUseYears();
        if (useYears == null && r.getCategoryId() != null) {
            useYears = dsl.select(CATEGORY.DEFAULT_YEARS).from(CATEGORY)
                    .where(CATEGORY.ID.eq(r.getCategoryId()))
                    .fetchOne(CATEGORY.DEFAULT_YEARS);
        }
        return ValuationCalculator.currentValue(r.getPrice(), r.getPurchaseDate(), useYears, rate, LocalDate.now());
    }

    private String expiryStatus(LocalDate d) {
        return ExpiryPolicy.expiryStatus(d, cfg.integer("expiry_urgent_days", 7),
                cfg.integer("expiry_warn_days", 30), LocalDate.now());
    }

    private String stockStatus(BigDecimal qty, BigDecimal low) {
        if (low == null) return "untracked";
        return qty.compareTo(low) <= 0 ? "low" : "normal";
    }

    private String warrantyStatus(LocalDate d) {
        return ExpiryPolicy.warrantyStatus(d, cfg.integer("warranty_alert_days", 30), LocalDate.now());
    }

    private Long daysLeft(LocalDate expiry) {
        return ExpiryPolicy.daysLeft(expiry, LocalDate.now());
    }

    private void validateItem(String name, Long categoryId, BigDecimal qty, String unit, String loc,
                              String purchaseDate, String expiryDate) {
        if (name == null || name.isBlank()) throw AppError.of("E1001", "名称不能为空");
        if (categoryId == null) throw AppError.of("E1001", "分类不能为空");
        if (qty != null && qty.signum() < 0) throw AppError.of("E1003", "数量不能为负");
        if (unit == null || unit.isBlank()) throw AppError.of("E1001", "单位不能为空");
        if (loc == null || loc.isBlank()) throw AppError.of("E1001", "位置不能为空");
        LocalDate p = date(purchaseDate);
        LocalDate e = date(expiryDate);
        if (p != null && e != null && e.isBefore(p)) throw AppError.of("E1002", "到期日不能早于购买日期");
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    public static LocalDate date(String s) {
        return DateSupport.parseDate(s);
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }
    private static LocalDateTime nowTs() { return LocalDateTime.now(); }
}
