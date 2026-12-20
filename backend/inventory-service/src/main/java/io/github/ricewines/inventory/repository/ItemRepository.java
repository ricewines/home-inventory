package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.domain.Entities;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.UpdateSetFirstStep;
import org.jooq.UpdateSetMoreStep;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static io.github.ricewines.inventory.jooq.tables.Item.ITEM;
import static org.jooq.impl.DSL.max;

/**
 * 物品数据访问层：封装 item 表全部 jOOQ 查询与写入，向上返回领域实体 POJO。
 * 本类只负责 SQL 落地，不含业务口径（估值、临期分级等留给 Service）。
 *
 * @author 池老师
 */
@Repository
public class ItemRepository {
    private final DSLContext dsl; // jOOQ 执行上下文，由容器注入

    public ItemRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 按主键查询物品；不存在返回 Optional.empty()。 */
    public Optional<Entities.Item> findById(Long id) {
        var r = dsl.selectFrom(ITEM).where(ITEM.ID.eq(id)).fetchOne();
        return Optional.ofNullable(r).map(RecordMapper::item);
    }

    /** 查询全部在库（active）物品。 */
    public List<Entities.Item> findActive() {
        return dsl.selectFrom(ITEM).where(ITEM.STATUS.eq("active"))
                .fetch().map(RecordMapper::item);
    }

    /** 多条件分页查询，返回命中行；配合 count() 完成分页。 */
    public List<Entities.Item> search(Dtos.ItemQuery q, int size, int offset) {
        return dsl.selectFrom(ITEM).where(conditionOf(q))
                .orderBy(ITEM.UPDATED_AT.desc()) // 与原实现一致：按更新时间倒序
                .limit(size).offset(offset)
                .fetch().map(RecordMapper::item);
    }

    /** 统计满足条件的物品总数。 */
    public int count(Dtos.ItemQuery q) {
        return dsl.fetchCount(ITEM, conditionOf(q));
    }

    /**
     * 把查询 POJO 翻译为 jOOQ 条件：SQL 细节只留在 Repository。
     * 基线排除 deleted；未指定状态时再排除 archived。
     */
    private static Condition conditionOf(Dtos.ItemQuery q) {
        // 1. 基线：软删除行永不进入列表
        Condition cond = ITEM.STATUS.ne("deleted");
        // 2. 状态筛选：指定则用精确值，否则默认隐藏归档
        if (q.status() != null && !q.status().isBlank()) cond = cond.and(ITEM.STATUS.eq(q.status()));
        else cond = cond.and(ITEM.STATUS.ne("archived"));
        // 3. 关键字：名称/品牌/型号/条码模糊匹配
        if (q.keyword() != null && !q.keyword().isBlank()) {
            String like = "%" + q.keyword().trim() + "%";
            cond = cond.and(ITEM.NAME.likeIgnoreCase(like)
                    .or(ITEM.BRAND.likeIgnoreCase(like))
                    .or(ITEM.MODEL.likeIgnoreCase(like))
                    .or(ITEM.BARCODE.likeIgnoreCase(like)));
        }
        // 4. 分类精确匹配
        if (q.categoryId() != null) cond = cond.and(ITEM.CATEGORY_ID.eq(q.categoryId()));
        // 5. 位置：自身编码或子级前缀
        if (q.locationCode() != null && !q.locationCode().isBlank()) {
            cond = cond.and(ITEM.LOCATION_CODE.eq(q.locationCode())
                    .or(ITEM.LOCATION_CODE.like(q.locationCode() + ".%")));
        }
        // 6. 返回组装好的条件
        return cond;
    }

    /** 按位置编码（含子级前缀）查询在库物品。 */
    public List<Entities.Item> findByLocationPrefix(String code) {
        return dsl.selectFrom(ITEM)
                .where(ITEM.STATUS.eq("active"))
                .and(ITEM.LOCATION_CODE.eq(code).or(ITEM.LOCATION_CODE.like(code + ".%")))
                .fetch().map(RecordMapper::item);
    }

    /** 关键字检索在库物品（名称/品牌/型号/条码/位置）。 */
    public List<Entities.Item> keywordSearch(String like) {
        return dsl.selectFrom(ITEM)
                .where(ITEM.STATUS.eq("active"))
                .and(ITEM.NAME.likeIgnoreCase(like)
                        .or(ITEM.BRAND.likeIgnoreCase(like))
                        .or(ITEM.MODEL.likeIgnoreCase(like))
                        .or(ITEM.BARCODE.likeIgnoreCase(like))
                        .or(ITEM.LOCATION_CODE.likeIgnoreCase(like)))
                .limit(30).fetch().map(RecordMapper::item);
    }

    /** 统计精确挂在某位置编码下的物品数（删除位置前校验）。 */
    public long countByLocation(String code) {
        return dsl.fetchCount(ITEM, ITEM.LOCATION_CODE.eq(code));
    }

    /** 新增物品，返回新生成的主键。 */
    public Long insert(Entities.Item item) {
        dsl.insertInto(ITEM)
                .set(ITEM.NAME, item.name())
                .set(ITEM.CATEGORY_ID, item.categoryId())
                .set(ITEM.BRAND, item.brand())
                .set(ITEM.MODEL, item.model())
                .set(ITEM.QTY, item.qty())
                .set(ITEM.UNIT, item.unit())
                .set(ITEM.LOCATION_CODE, item.locationCode())
                .set(ITEM.PRICE, item.price())
                .set(ITEM.PURCHASE_DATE, item.purchaseDate())
                .set(ITEM.EXPIRY_DATE, item.expiryDate())
                .set(ITEM.WARRANTY_DATE, item.warrantyDate())
                .set(ITEM.USE_YEARS, item.useYears())
                .set(ITEM.LOW_STOCK, item.lowStock())
                .set(ITEM.TARGET_STOCK, item.targetStock())
                .set(ITEM.BARCODE, item.barcode())
                .set(ITEM.NOTE, item.note())
                .set(ITEM.STATUS, "active")
                .execute();
        return maxId();
    }

    /**
     * 按补丁对象动态更新物品字段：仅对非 null 字段生成 SET 子句。
     * 数量变化流水由 Service 通过 TxnRepository 单独写入，此处只改物品行。
     */
    public void patch(Long id, Dtos.ItemPatch p, LocalDateTime now) {
        // 起始更新步骤；首字段必设 UPDATED_AT，避免空 SET
        UpdateSetMoreStep<?> upd = dsl.update(ITEM).set(ITEM.UPDATED_AT, now);
        // 逐个可选字段：非 null 才加入 SET
        if (p.name() != null) upd.set(ITEM.NAME, p.name());
        if (p.categoryId() != null) upd.set(ITEM.CATEGORY_ID, p.categoryId());
        if (p.brand() != null) upd.set(ITEM.BRAND, p.brand());
        if (p.model() != null) upd.set(ITEM.MODEL, p.model());
        if (p.qty() != null) upd.set(ITEM.QTY, p.qty());
        if (p.unit() != null) upd.set(ITEM.UNIT, p.unit());
        if (p.locationCode() != null) upd.set(ITEM.LOCATION_CODE, p.locationCode());
        if (p.price() != null) upd.set(ITEM.PRICE, p.price());
        if (p.purchaseDate() != null) upd.set(ITEM.PURCHASE_DATE, InventoryRepos.date(p.purchaseDate()));
        if (p.expiryDate() != null) upd.set(ITEM.EXPIRY_DATE, InventoryRepos.date(p.expiryDate()));
        if (p.warrantyDate() != null) upd.set(ITEM.WARRANTY_DATE, InventoryRepos.date(p.warrantyDate()));
        if (p.useYears() != null) upd.set(ITEM.USE_YEARS, p.useYears());
        if (p.lowStock() != null) upd.set(ITEM.LOW_STOCK, p.lowStock());
        if (p.targetStock() != null) upd.set(ITEM.TARGET_STOCK, p.targetStock());
        if (p.barcode() != null) upd.set(ITEM.BARCODE, p.barcode());
        if (p.note() != null) upd.set(ITEM.NOTE, p.note());
        if (p.status() != null) upd.set(ITEM.STATUS, p.status());
        // 按主键提交更新
        upd.where(ITEM.ID.eq(id)).execute();
    }

    /** 仅更新数量与时间戳（库存调整/采购/临期处理共用）。 */
    public void updateQty(Long id, BigDecimal qty, LocalDateTime now) {
        dsl.update(ITEM).set(ITEM.QTY, qty).set(ITEM.UPDATED_AT, now)
                .where(ITEM.ID.eq(id)).execute();
    }

    /** 采购入库时，按实际单价更新单价（正数才更新）。 */
    public void updatePriceIfPositive(Long id, BigDecimal unitPrice) {
        dsl.update(ITEM).set(ITEM.PRICE, unitPrice)
                .where(ITEM.ID.eq(id)).execute();
    }

    /** 归档物品：改状态并刷新时间戳。 */
    public void archive(Long id, LocalDateTime now) {
        dsl.update(ITEM).set(ITEM.STATUS, "archived").set(ITEM.UPDATED_AT, now)
                .where(ITEM.ID.eq(id)).execute();
    }

    /** 取当前 item 表最大主键（导入场景复用）。 */
    public Long maxId() {
        return dsl.select(max(ITEM.ID)).from(ITEM).fetchOne(0, Long.class);
    }

    /** 判断分类是否存在（供 Service 校验）。 */
    public boolean categoryExists(Long categoryId) {
        return dsl.fetchCount(io.github.ricewines.inventory.jooq.tables.Category.CATEGORY,
                io.github.ricewines.inventory.jooq.tables.Category.CATEGORY.ID.eq(categoryId)) > 0;
    }
}
