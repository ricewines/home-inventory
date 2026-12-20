package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.domain.Entities;
import io.github.ricewines.inventory.domain.ExpiryPolicy;
import io.github.ricewines.inventory.domain.LocationCodes;
import io.github.ricewines.inventory.domain.ValuationCalculator;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.repository.*;
import io.github.ricewines.inventory.util.DateSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 核心业务服务：物品台账、库存流水、五级位置、临期、补货、资产与检索。
 *
 * 分层约定：所有 jOOQ 查询由 Repository 层完成并返回领域实体 POJO，
 * 本类只做业务校验与口径计算，最终组装 Views 输出视图，不直接触碰 DSLContext。
 *
 * @author 池老师
 */
@Service
public class InventoryService {
    /** 日志：记录库存分级等关键判定，便于定位"设置了目标库存后显示报错"类反馈。 */
    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final ItemRepository items;           // 物品数据访问
    private final LocationRepository locations;   // 位置数据访问
    private final CategoryRepository categories;  // 分类数据访问
    private final TxnRepository txns;             // 流水数据访问
    private final ConfigService cfg;              // 业务口径配置
    private final TemporalService temporal;       // 时态版本记录

    public InventoryService(ItemRepository items, LocationRepository locations,
                            CategoryRepository categories, TxnRepository txns,
                            ConfigService cfg, TemporalService temporal) {
        this.items = items;
        this.locations = locations;
        this.categories = categories;
        this.txns = txns;
        this.cfg = cfg;
        this.temporal = temporal;
    }

    // ==================== 物品 ====================

    /** 新增物品：校验 → 落库 → 初始流水 → 时态记录 → 返回快照。 */
    @Transactional
    public Views.ItemView addItem(Dtos.ItemCreate in) {
        // 1. 业务校验：名称、分类、单位、位置、日期口径
        validateItem(in.name(), in.categoryId(), in.qty(), in.unit(), in.locationCode(),
                in.purchaseDate(), in.expiryDate());
        // 2. 分类必须存在
        if (in.categoryId() != null && !categories.exists(in.categoryId())) {
            throw AppError.of("E2000", "分类不存在");
        }
        // 3. 位置编码必须存在
        if (in.locationCode() != null && locations.findByCode(in.locationCode()).isEmpty()) {
            throw AppError.of("E2000", "位置编码不存在: " + in.locationCode());
        }
        // 4. 登记单位：自定义单位录入成功后自动加入 unit_options 供下次选择
        cfg.registerUnit(in.unit());
        // 5. 组装实体并写入，取回主键
        Long id = items.insert(new Entities.Item(
                null, in.name(), in.categoryId(), in.brand(), in.model(),
                nz(in.qty()), in.unit(), in.locationCode(), in.price(),
                date(in.purchaseDate()), date(in.expiryDate()), date(in.warrantyDate()),
                in.useYears(), in.lowStock(), in.targetStock(), in.barcode(), null,
                in.note(), "active", null, null));
        // 6. 初始入库流水：数量为 0 也记录一条便于追溯
        txns.append(id, "in", nz(in.qty()), nz(in.qty()), "初始入库", LocalDate.now());
        // 7. 记录系统时间版本
        var created = items.findById(id).orElseThrow();
        temporal.recordItem(created, "INSERT");
        // 8. 返回输出视图
        return toView(created);
    }

    /** 编辑物品：按非空字段更新，数量变化写流水，记录时态版本。 */
    @Transactional
    public Views.ItemView editItem(Long id, Dtos.ItemPatch p) {
        // 1. 读取旧值用于校验合并与数量差额计算
        var old = requireItem(id);
        // 2. 用旧值兜底合并后做业务校验
        validateItem(p.name() == null ? old.name() : p.name(),
                p.categoryId() == null ? old.categoryId() : p.categoryId(),
                p.qty() == null ? old.qty() : p.qty(),
                p.unit() == null ? old.unit() : p.unit(),
                p.locationCode() == null ? old.locationCode() : p.locationCode(),
                p.purchaseDate() == null ? str(old.purchaseDate()) : p.purchaseDate(),
                p.expiryDate() == null ? str(old.expiryDate()) : p.expiryDate());
        // 3. 数量变化时按差额写一条调整流水
        if (p.qty() != null && p.qty().compareTo(old.qty()) != 0) {
            BigDecimal delta = p.qty().subtract(old.qty());
            txns.append(id, delta.signum() >= 0 ? "in" : "out", delta, p.qty(),
                    "手工修数", LocalDate.now());
        }
        // 4. 登记编辑后的单位（若为自定义则追加到可选项）
        if (p.unit() != null) cfg.registerUnit(p.unit());
        // 5. 动态更新物品字段（jOOQ 细节在 Repository 内）
        items.patch(id, p, LocalDateTime.now());
        // 6. 记录时态版本并返回新视图
        var updated = requireItem(id);
        temporal.recordItem(updated, "UPDATE");
        return toView(updated);
    }

    /** 归档物品：改状态为 archived 并记录时态版本。 */
    @Transactional
    public void archiveItem(Long id) {
        requireItem(id); // 存在性校验
        items.archive(id, LocalDateTime.now());
        temporal.recordItem(requireItem(id), "UPDATE");
    }

    /** 库存调整：支持差额模式与盘点倒推模式，校验库存不足后写流水。 */
    @Transactional
    public void adjustStock(Long id, Dtos.StockInput in) {
        // 1. 读取当前物品
        var item = requireItem(id);
        BigDecimal delta = nz(in.delta());
        BigDecimal qtyAfter;
        // 2. 盘点倒推：按实际剩余数量反推差额；否则按差额累加
        if (in.qtyAfter() != null) {
            qtyAfter = in.qtyAfter();
            delta = qtyAfter.subtract(item.qty());
        } else {
            qtyAfter = item.qty().add(delta);
        }
        // 3. 库存不足校验
        if (qtyAfter.signum() < 0) {
            throw AppError.of("E1003", "库存不足，当前仅剩 " + item.qty() + " " + item.unit());
        }
        // 4. 推导流水类型（缺省按差额正负）
        String type = in.txnType() == null || in.txnType().isBlank()
                ? (delta.signum() >= 0 ? "in" : "out") : in.txnType();
        LocalDate bizDate = DateSupport.parseBizDate(in.bizDate());
        // 5. 更新数量、写流水、记录时态版本
        items.updateQty(id, qtyAfter, LocalDateTime.now());
        txns.append(id, type, delta, qtyAfter, in.note(), bizDate);
        temporal.recordItem(requireItem(id), "UPDATE");
    }

    /** 分页查询物品列表。 */
    public Views.ItemPageView listItems(String keyword, Long categoryId, String locationCode,
                                        String status, int page, int size) {
        // 1. 规范化分页参数：页码至少 1，每页最多 200
        int p = Math.max(1, page);
        int s = Math.min(200, Math.max(1, size));
        // 2. 业务层只组装查询 POJO，SQL 条件翻译交给 Repository
        var query = new Dtos.ItemQuery(keyword, categoryId, locationCode, status);
        // 3. 走 Repository 查询并组装分页视图
        int total = items.count(query);
        var list = items.search(query, s, (p - 1) * s).stream().map(this::toView).toList();
        return new Views.ItemPageView(list, total, p, s);
    }

    /** 单品快照。 */
    public Views.ItemView snapshot(Long id) {
        return toView(requireItem(id));
    }

    // ==================== 位置 ====================

    /** 构建五级位置树。 */
    public List<Views.LocationNodeView> locationTree() {
        // 1. 读取全部位置，按「父编码」分组
        var children = new LinkedHashMap<String, List<Views.LocationNodeView>>();
        for (var r : locations.findAll()) {
            String parent = parentCodeOf(r.code());
            children.computeIfAbsent(parent == null ? "" : parent, k -> new ArrayList<>())
                    .add(new Views.LocationNodeView(r.id(), r.code(), r.name(), r.level(),
                            r.parentId(), r.sortOrder(), List.of(), null));
        }
        // 2. 递归组装树
        return buildTree("", children);
    }

    /** 新增位置：校验父级与层级，生成不回收的编码，记录时态版本。 */
    @Transactional
    public Views.LocationNodeView createLocation(Dtos.LocationCreate in) {
        // 1. 名称与父级校验
        if (in.name() == null || in.name().isBlank()) throw AppError.of("E1001", "位置名称不能为空");
        String parentCode = in.parentCode();
        if (parentCode == null || parentCode.isBlank()) {
            throw AppError.of("E1001", "必须指定父位置（房屋级由系统初始化）");
        }
        var parent = locations.findByCode(parentCode)
                .orElseThrow(() -> AppError.of("E2000", "父位置不存在"));
        // 2. 推导下一层级
        String level = LocationCodes.nextLevel(parent.level());
        if (level == null) throw AppError.of("E1001", "五级位置已到最末级，无法继续添加");
        // 3. 收集同级已用编码（含历史墓碑），保证删除后编号不回收
        var siblings = new LinkedHashSet<String>();
        siblings.addAll(locations.codesLike(parentCode + "%"));
        siblings.addAll(temporal.locationHistoryCodesLike(parentCode + "%"));
        String code = LocationCodes.childCode(parentCode, level, new ArrayList<>(siblings));
        // 4. 落库、记录时态版本、返回节点
        var rec = locations.insert(code, in.name(), level, parent.id());
        temporal.recordLocation(rec, "INSERT");
        return new Views.LocationNodeView(rec.id(), rec.code(), rec.name(), rec.level(),
                rec.parentId(), rec.sortOrder(), List.of(), List.of());
    }

    /** 重命名位置。 */
    @Transactional
    public void renameLocation(String code, String name) {
        if (name == null || name.isBlank()) throw AppError.of("E1001", "名称不能为空");
        if (locations.rename(code, name) == 0) throw AppError.of("E2000", "位置不存在");
        temporal.recordLocation(locations.findByCode(code).orElseThrow(), "UPDATE");
    }

    /** 删除位置：房屋级/有子级/有物品均不可删，删后写墓碑版本。 */
    @Transactional
    public void removeLocation(String code) {
        // 1. 房屋级不可删
        if (code == null || code.length() <= 3) {
            throw AppError.of("E1001", "房屋级位置不可删除");
        }
        // 2. 有子位置不可删
        if (locations.countChildren(code) > 0) throw AppError.of("E1001", "请先删除子位置");
        // 3. 有物品不可删
        long itemCount = items.countByLocation(code);
        if (itemCount > 0) throw AppError.of("E1001", "该位置下仍有 " + itemCount + " 件物品，无法删除");
        // 4. 墓碑版本：保留历史可追溯，当前时点查询自动排除 DELETE
        var rec = locations.findByCode(code).orElseThrow(() -> AppError.of("E2000", "位置不存在"));
        locations.delete(code);
        temporal.recordLocation(rec, "DELETE");
    }

    /** 按位置（含子级）查询在库物品。 */
    public List<Views.ItemView> locationItems(String code) {
        return items.findByLocationPrefix(code).stream().map(this::toView).toList();
    }

    // ==================== 库存流水 ====================

    /** 查询流水（全部或单品）。 */
    public List<Views.TxnView> txns(Long itemId, int limit) {
        return txns.findRecent(itemId, limit).stream().map(this::toTxnView).toList();
    }

    // ==================== 临期看板 ====================

    /** 临期看板：过期/紧急/预警分级，未登记效期单独计数。 */
    public Views.ExpiryBoardView expiryBoard() {
        // 1. 读取在库物品并逐条转为视图
        var views = items.findActive().stream().map(this::toView).toList();
        // 2. 按临期状态分组
        List<Views.ItemView> expired = views.stream().filter(v -> "expired".equals(v.expiryStatus())).toList();
        List<Views.ItemView> urgent = views.stream().filter(v -> "urgent".equals(v.expiryStatus())).toList();
        List<Views.ItemView> warn = views.stream().filter(v -> "warn".equals(v.expiryStatus())).toList();
        long untracked = views.stream().filter(v -> "untracked".equals(v.expiryStatus())).count();
        // 3. 组装看板视图
        return new Views.ExpiryBoardView(expired, urgent, warn, (int) untracked, views.size());
    }

    // ==================== 补货与资产 ====================

    /** 阈值补货清单：低库存物品（仅阈值口径）。 */
    public List<Views.ItemView> restockList() {
        return items.findActive().stream()
                .filter(r -> r.lowStock() != null && r.qty().compareTo(r.lowStock()) <= 0)
                .map(this::toView).toList();
    }

    /**
     * 资产汇总：按分类统计当前估值、原始购价与件数。
     * 修复说明（线上 1.0.1 NPE）：currentValue 在缺价格/购买日期时返回 null，
     * 原实现直接 add(null) 触发空指针；现用 nz() 归一化为 ZERO 后再流式聚合。
     */
    public Views.AssetSummaryView assetSummary() {
        // 1. 取在库物品与分类字典
        var rows = items.findActive();
        final Map<Long, String> catNames = categories.idToNameMap();
        // 2. 定义局部 record 承载单件资产的估值/原价/分类名
        record AssetLine(BigDecimal value, BigDecimal price, String category) {}
        // 3. 逐条映射为资产行，null 金额在此一次性归零
        var assets = rows.stream()
                .map(r -> new AssetLine(
                        nz(currentValue(r)),                            // 估值：null → ZERO
                        nz(r.price()),                                  // 原价：null → ZERO
                        r.categoryId() == null ? "未分类"                // 无分类 → 未分类
                                : catNames.getOrDefault(r.categoryId(), "未分类")))
                .toList();
        // 4. 总估值与原始购价分别求和，以 ZERO 为初值兜底空集合
        BigDecimal total = assets.stream().map(AssetLine::value)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal original = assets.stream().map(AssetLine::price)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        // 5. 按分类分组，为每类生成估值小计与件数
        List<Views.CategoryAssetView> byCat = assets.stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        AssetLine::category, LinkedHashMap::new, java.util.stream.Collectors.toList()))
                .entrySet().stream()
                .map(e -> new Views.CategoryAssetView(
                        e.getKey(),
                        e.getValue().stream().map(AssetLine::value)
                                .reduce(BigDecimal.ZERO, BigDecimal::add),
                        e.getValue().size()))
                .toList();
        // 6. 组装资产汇总视图，金额统一 2 位小数
        return new Views.AssetSummaryView(
                total.setScale(2, RoundingMode.HALF_UP),
                original.setScale(2, RoundingMode.HALF_UP),
                rows.size(), byCat);
    }

    // ==================== 检索 ====================

    /** 关键字检索在库物品。 */
    public List<Views.ItemView> search(String keyword) {
        if (keyword == null || keyword.isBlank()) return List.of();
        return items.keywordSearch("%" + keyword.trim() + "%").stream().map(this::toView).toList();
    }

    // ==================== 内部工具 ====================

    /** 存在性校验：排除已删除物品。 */
    private Entities.Item requireItem(Long id) {
        var r = items.findById(id)
                .orElseThrow(() -> AppError.of("E2000", "物品不存在: " + id));
        if ("deleted".equals(r.status())) throw AppError.of("E2000", "物品已删除: " + id);
        return r;
    }

    /** 物品实体 → 输出视图：格式化日期并计算所有派生字段。 */
    private Views.ItemView toView(Entities.Item r) {
        return new Views.ItemView(
                r.id(), r.name(), r.categoryId(), r.brand(), r.model(), r.qty(), r.unit(),
                r.locationCode(), r.price(), str(r.purchaseDate()), str(r.expiryDate()),
                str(r.warrantyDate()), r.useYears(), r.lowStock(), r.targetStock(), r.barcode(),
                r.note(), r.status(), str(r.createdAt()), str(r.updatedAt()),
                daysLeft(r.expiryDate()), expiryStatus(r.expiryDate()),
                stockStatus(r.qty(), r.lowStock()),
                r.lowStock() == null ? null : suggestedQty(r.qty(), r.lowStock(), r.targetStock()),
                currentValue(r), warrantyStatus(r.warrantyDate()));
    }

    /** 流水实体 → 输出视图。 */
    private Views.TxnView toTxnView(Entities.StockTxn r) {
        return new Views.TxnView(r.id(), r.itemId(), r.txnType(), r.qtyDelta(), r.qtyAfter(),
                str(r.bizDate()), r.note(), str(r.createdAt()));
    }

    /** 递归构建位置树。 */
    private List<Views.LocationNodeView> buildTree(
            String parentCode, Map<String, List<Views.LocationNodeView>> children) {
        // 取当前父节点的子节点；对每个子节点递归挂载其 children
        var nodes = children.getOrDefault(parentCode, List.of());
        var result = new ArrayList<Views.LocationNodeView>();
        for (var n : nodes) {
            var sub = buildTree(n.code(), children);
            result.add(new Views.LocationNodeView(n.id(), n.code(), n.name(), n.level(),
                    n.parentId(), n.sortOrder(), sub, null));
        }
        return result;
    }

    /** 取编码的父级前缀（末级去掉最后一段）。 */
    private String parentCodeOf(String code) {
        int idx = code.lastIndexOf('.');
        return idx < 0 ? null : code.substring(0, idx);
    }

    /** 建议补货量 = max(0, target - qty)，target 缺省为 low × 2。 */
    private BigDecimal suggestedQty(BigDecimal qty, BigDecimal low, BigDecimal target) {
        BigDecimal t = target == null ? low.multiply(BigDecimal.valueOf(2)) : target;
        return t.subtract(qty).max(BigDecimal.ZERO);
    }

    /** 当前估值：缺价格或购买日期返回 null（资产汇总处归零），否则按残值折旧口径计算。 */
    private BigDecimal currentValue(Entities.Item r) {
        if (r.price() == null || r.purchaseDate() == null) return null;
        BigDecimal rate = cfg.decimal("residual_rate", new BigDecimal("0.05"));
        Integer useYears = r.useYears();
        if (useYears == null && r.categoryId() != null) {
            useYears = categories.findDefaultYears(r.categoryId());
        }
        return ValuationCalculator.currentValue(
                r.price(), r.purchaseDate(), useYears, rate, LocalDate.now());
    }

    /** 临期分级。 */
    private String expiryStatus(LocalDate d) {
        return ExpiryPolicy.expiryStatus(d, cfg.integer("expiry_urgent_days", 7),
                cfg.integer("expiry_warn_days", 30), LocalDate.now());
    }

    /**
     * 库存状态分级（口径：数量 < 安全库存才算"低于安全库存"；数量恰好等于安全库存视为正常）。
     * 重要：本判定只依据"安全库存 lowStock"，与目标库存 targetStock 无关；
     * 目标库存仅用于计算建议补货量，不参与分级，避免用户误以为"设置目标库存导致报错"。
     * 分级结果 low 是正常的业务提示（需要补货），并非系统报错。
     */
    private String stockStatus(BigDecimal qty, BigDecimal low) {
        // 1. 未设置安全库存：不做库存预警，返回 untracked
        if (low == null) {
            log.debug("库存分级：未设置安全库存，判定 untracked（不预警）");
            return "untracked";
        }
        // 2. 数量 < 安全库存才命中"低于安全库存"；等于安全库存仍算正常；nz 归一化防止数量为 null
        boolean below = nz(qty).compareTo(low) < 0;
        // 3. 打印判定依据，便于核对"设置了目标库存后显示报错"之类反馈（实为正常提示）
        log.info("库存分级判定：数量={} 安全库存={} → {}（口径：数量<安全库存才算低于安全库存，等于安全库存为正常；属正常补货提示非报错；目标库存不参与本判定）",
                qty, low, below ? "low(低于安全库存)" : "normal(正常)");
        return below ? "low" : "normal";
    }

    /** 保修状态。 */
    private String warrantyStatus(LocalDate d) {
        return ExpiryPolicy.warrantyStatus(d, cfg.integer("warranty_alert_days", 30), LocalDate.now());
    }

    /** 距到期天数。 */
    private Long daysLeft(LocalDate expiry) {
        return ExpiryPolicy.daysLeft(expiry, LocalDate.now());
    }

    /** 新增校验：名称/分类/单位/位置必填，数量非负，到期不早于购买。 */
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

    /** null 金额归一化为 ZERO。 */
    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** 日期字符串解析。 */
    private static LocalDate date(String s) { return DateSupport.parseDate(s); }

    /** 对象转字符串（null 返回 null）。 */
    private static String str(Object o) { return o == null ? null : o.toString(); }
}
