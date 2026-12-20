package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;

import static io.github.ricewines.inventory.jooq.tables.StockTxn.STOCK_TXN;

/**
 * 库存流水数据访问层：封装 stock_txn 表查询与追加写（只读流水，无 update/delete 业务入口）。
 *
 * @author 池老师
 */
@Repository
public class TxnRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public TxnRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 查询流水：itemId 为 null 时取全局最近 limit 条，否则取该物品最近 limit 条。 */
    public java.util.List<Entities.StockTxn> findRecent(Long itemId, int limit) {
        var q = dsl.selectFrom(STOCK_TXN);
        var rows = (itemId == null
                ? q.orderBy(STOCK_TXN.CREATED_AT.desc(), STOCK_TXN.ID.desc())
                : q.where(STOCK_TXN.ITEM_ID.eq(itemId))
                        .orderBy(STOCK_TXN.CREATED_AT.desc(), STOCK_TXN.ID.desc()))
                .limit(Math.min(500, Math.max(1, limit))).fetch();
        return rows.map(RecordMapper::stockTxn);
    }

    /** 追加一条库存流水。 */
    public void append(Long itemId, String type, BigDecimal delta, BigDecimal qtyAfter,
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
}
