package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.Entities;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.repository.TemporalRepository;
import io.github.ricewines.inventory.util.CurrentUser;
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

/**
 * 时态服务：
 * <ul>
 *   <li>系统时间维度：写入 item / location / app_config 的历史版本，区间为 [valid_from, valid_to)；</li>
 *   <li>业务时间维度：按 biz_date 汇总流水，回答“某业务日结束时库存是多少”；</li>
 *   <li>预测快照：按 (item_id, snapshot_date) 保留每日预测结果。</li>
 * </ul>
 *
 * 分层约定：所有 jOOQ 由 TemporalRepository 承担，本类只做时点计算与 POJO 组装。
 * 所有写方法均要求调用方处于事务中，保证“业务写入 + 历史写入”原子。
 *
 * @author 池老师
 */
@Service
public class TemporalService {
    private final TemporalRepository repo; // 时态数据访问
    /** 单调递增时间戳，避免同一事务内多次写入出现 valid_to == valid_from 或顺序倒挂。 */
    private final AtomicReference<LocalDateTime> lastTs = new AtomicReference<>(LocalDateTime.MIN);

    public TemporalService(TemporalRepository repo) {
        this.repo = repo;
    }

    /** 生成单调递增的系统时间戳。 */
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

    /** 记录物品历史版本（以领域实体为数据源）。 */
    @Transactional
    public void recordItem(Entities.Item item, String changeType) {
        if (item == null || item.id() == null) return;
        LocalDateTime ts = nextTs();
        repo.closeItemHistory(item.id(), ts);
        repo.insertItemHistory(item, ts, changeType, CurrentUser.name());
    }

    /** 记录位置历史版本。 */
    @Transactional
    public void recordLocation(Entities.Location loc, String changeType) {
        if (loc == null || loc.id() == null) return;
        LocalDateTime ts = nextTs();
        repo.closeLocationHistory(loc.id(), ts);
        repo.insertLocationHistory(loc, ts, changeType, CurrentUser.name());
    }

    /** 记录配置历史版本。 */
    @Transactional
    public void recordConfig(String key, String value, String description, String changeType) {
        if (key == null) return;
        LocalDateTime ts = nextTs();
        repo.closeConfigHistory(key, ts);
        repo.insertConfigHistory(key, value, description, ts, changeType, CurrentUser.name());
    }

    /** 保存每日预测快照（数据源为 ForecastView POJO）。 */
    @Transactional
    public void saveConsumptionSnapshot(Long itemId, Views.ForecastView fc, int alertDays) {
        repo.saveSnapshot(itemId, LocalDate.now(), fc, alertDays, LocalDateTime.now());
    }

    /** 查询位置历史编码（含前缀），供编号生成避免回收。 */
    public List<String> locationHistoryCodesLike(String prefix) {
        return repo.locationHistoryCodesLike(prefix);
    }

    // ==================== 历史查询 ====================

    /** 查询某物品全部历史版本。 */
    public List<Views.ItemHistoryView> itemHistory(Long itemId) {
        return repo.itemHistory(itemId).stream().map(this::toHistoryView).toList();
    }

    /** 物品在某业务日结束时的版本与库存。 */
    public Views.ItemAsOfView itemAsOf(Long itemId, LocalDate asOf) {
        LocalDateTime ts = endOfDay(asOf);
        var rec = repo.itemVersionAt(itemId, ts);
        if (rec == null) {
            throw AppError.of("E2000", "物品在该时点不存在或尚未建档: " + itemId + " @ " + asOf);
        }
        return toAsOfView(rec, asOf, repo.qtyAsOf(itemId, asOf));
    }

    /** 某业务日结束时的全部在册物品及其当日库存。 */
    public List<Views.ItemAsOfView> itemsAsOf(LocalDate asOf) {
        LocalDateTime ts = endOfDay(asOf);
        var rows = repo.itemVersionsAt(ts);
        Map<Long, BigDecimal> sums = repo.qtySumsAsOf(asOf);
        return rows.stream()
                .map(r -> toAsOfView(r, asOf, sums.getOrDefault(r.itemId(), BigDecimal.ZERO)))
                .toList();
    }

    /** 某业务日结束时的位置树。 */
    public List<Views.LocationNodeView> locationTreeAsOf(LocalDate asOf) {
        LocalDateTime ts = endOfDay(asOf);
        var rows = repo.locationVersionsAt(ts);
        // 1. 按父编码分组
        Map<String, List<Views.LocationNodeView>> children = new LinkedHashMap<>();
        for (var r : rows) {
            var node = new Views.LocationNodeView(
                    r.locationId(), r.code(), r.name(), r.level(),
                    r.parentId(), r.sortOrder(), List.of(), null);
            children.computeIfAbsent(parentCodeOf(r.code()), k -> new ArrayList<>()).add(node);
        }
        // 2. 递归组装树
        return buildTree("", children);
    }

    /** 某业务日结束时的配置字典。 */
    public Map<String, String> configAsOf(LocalDate asOf) {
        return repo.configAsOf(endOfDay(asOf));
    }

    /** 查询某配置的全部历史版本。 */
    public List<Views.ConfigHistoryView> configHistory(String key) {
        return repo.configHistory(key).stream()
                .map(r -> new Views.ConfigHistoryView(
                        r.historyId(), r.configKey(), r.value(), r.description(),
                        r.changeType(), r.changedBy(), str(r.validFrom()), str(r.validTo())))
                .toList();
    }

    /** 查询预测快照。 */
    public List<Views.ConsumptionSnapshotView> consumptionSnapshots(
            Long itemId, LocalDate from, LocalDate to) {
        return repo.snapshots(itemId, from, to).stream()
                .map(r -> new Views.ConsumptionSnapshotView(
                        r.id(), r.itemId(), str(r.snapshotDate()), r.sampleCount(),
                        r.totalConsumed(), r.windowDays(), r.dailyRate(), r.daysLeft(),
                        str(r.predictedEmptyDate()), r.alertDays(), r.status(), r.reason(),
                        str(r.computedAt())))
                .toList();
    }

    // ==================== 内部工具 ====================

    /** 物品历史实体 → 历史视图（含快照子对象）。 */
    private Views.ItemHistoryView toHistoryView(Entities.ItemHistory r) {
        return new Views.ItemHistoryView(
                r.historyId(), r.itemId(), r.changeType(), r.changedBy(),
                str(r.validFrom()), str(r.validTo()), toSnapshot(r));
    }

    /** 物品历史实体 → 时点视图（含时点库存）。 */
    private Views.ItemAsOfView toAsOfView(Entities.ItemHistory r, LocalDate asOf, BigDecimal qtyAsOf) {
        return new Views.ItemAsOfView(
                r.historyId(), r.itemId(), r.changeType(), r.changedBy(),
                str(r.validFrom()), str(r.validTo()), toSnapshot(r), asOf.toString(), qtyAsOf);
    }

    /** 物品历史实体 → 字段快照视图。 */
    private Views.ItemSnapshotView toSnapshot(Entities.ItemHistory r) {
        return new Views.ItemSnapshotView(
                r.name(), r.categoryId(), r.brand(), r.model(), r.qty(), r.unit(),
                r.locationCode(), r.price(), str(r.purchaseDate()), str(r.expiryDate()),
                str(r.warrantyDate()), r.useYears(), r.lowStock(), r.targetStock(),
                r.barcode(), r.note(), r.status());
    }

    /** 递归构建位置树。 */
    private static List<Views.LocationNodeView> buildTree(
            String parentCode, Map<String, List<Views.LocationNodeView>> children) {
        var nodes = children.getOrDefault(parentCode, List.of());
        var result = new ArrayList<Views.LocationNodeView>();
        for (var n : nodes) {
            var sub = buildTree(n.code(), children);
            result.add(new Views.LocationNodeView(n.id(), n.code(), n.name(), n.level(),
                    n.parentId(), n.sortOrder(), sub, null));
        }
        return result;
    }

    /** 取编码父级前缀。 */
    private static String parentCodeOf(String code) {
        int idx = code.lastIndexOf('.');
        return idx < 0 ? "" : code.substring(0, idx);
    }

    /** 业务日终点时刻（当天最后一纳秒）。 */
    private static LocalDateTime endOfDay(LocalDate date) {
        if (date == null) throw AppError.of("E1000", "时点日期不能为空");
        return date.atTime(23, 59, 59, 999_999_000);
    }

    /** 对象转字符串（null 返回 null）。 */
    private static String str(Object o) {
        return o == null ? null : o.toString();
    }
}
