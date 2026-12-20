package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import io.github.ricewines.inventory.domain.Views;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static io.github.ricewines.inventory.jooq.tables.Item.ITEM;
import static io.github.ricewines.inventory.jooq.tables.Location.LOCATION;
import static io.github.ricewines.inventory.jooq.tables.StockTxn.STOCK_TXN;
import static org.jooq.impl.DSL.max;

/**
 * 备份数据访问层：封装备份导出/导入涉及的跨表 jOOQ 查询与写入。
 * 导出组装为 Views POJO，导入接收领域实体。
 *
 * @author 池老师
 */
@Repository
public class BackupRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public BackupRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 导出位置清单（code/name/level/parentId/sortOrder）。 */
    public List<Views.LocationBackupView> exportLocations() {
        return dsl.selectFrom(LOCATION).orderBy(LOCATION.CODE.asc()).fetch()
                .map(r -> new Views.LocationBackupView(
                        r.getCode(), r.getName(), r.getLevel(),
                        r.getParentId() == null ? "" : r.getParentId(), // 原逻辑：null 父主键为空字符串
                        r.getSortOrder()));
    }

    /** 导出物品精简清单。 */
    public List<Views.ItemBackupView> exportItems() {
        return dsl.selectFrom(ITEM).fetch()
                .map(r -> new Views.ItemBackupView(
                        r.getId(), r.getName(), r.getCategoryId(), r.getQty(), r.getUnit(),
                        r.getLocationCode(), r.getPrice(), r.getStatus()));
    }

    /** 导出流水精简清单（note 为 null 时置空字符串）。 */
    public List<Views.TxnBackupView> exportTxns() {
        return dsl.selectFrom(STOCK_TXN).orderBy(STOCK_TXN.ID.asc()).fetch()
                .map(r -> new Views.TxnBackupView(
                        r.getItemId(), r.getTxnType(), r.getQtyDelta(), r.getQtyAfter(),
                        r.getNote() == null ? "" : r.getNote()));
    }

    /** 判断位置编码是否已存在。 */
    public boolean locationExists(String code) {
        return dsl.fetchCount(LOCATION, LOCATION.CODE.eq(code)) > 0;
    }

    /** 插入导入的位置（不设 parent_id，与原逻辑一致）。 */
    public void insertLocation(String code, String name, String level) {
        dsl.insertInto(LOCATION)
                .set(LOCATION.CODE, code).set(LOCATION.NAME, name).set(LOCATION.LEVEL, level)
                .execute();
    }

    /** 按编码读取位置实体（供时态记录）。 */
    public Entities.Location findLocation(String code) {
        var r = dsl.selectFrom(LOCATION).where(LOCATION.CODE.eq(code)).fetchOne();
        return r == null ? null : RecordMapper.location(r);
    }

    /** 插入导入的物品（active 状态），返回新主键。 */
    public Long insertItem(String name, Long categoryId, BigDecimal qty,
                           String unit, String locationCode) {
        dsl.insertInto(ITEM)
                .set(ITEM.NAME, name).set(ITEM.CATEGORY_ID, categoryId)
                .set(ITEM.QTY, qty).set(ITEM.UNIT, unit)
                .set(ITEM.LOCATION_CODE, locationCode)
                .set(ITEM.STATUS, "active").execute();
        return dsl.select(max(ITEM.ID)).from(ITEM).fetchOne(0, Long.class);
    }

    /** 按主键读取物品实体（供时态记录）。 */
    public Entities.Item findItem(Long id) {
        var r = dsl.selectFrom(ITEM).where(ITEM.ID.eq(id)).fetchOne();
        return r == null ? null : RecordMapper.item(r);
    }
}
