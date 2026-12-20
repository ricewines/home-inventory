package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static io.github.ricewines.inventory.jooq.tables.Reminder.REMINDER;

/**
 * 提醒数据访问层：封装 reminder 表查询与状态更新。
 *
 * @author 池老师
 */
@Repository
public class ReminderRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public ReminderRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 查询所有待处理提醒，按创建时间倒序。 */
    public List<Entities.Reminder> findPending() {
        return dsl.selectFrom(REMINDER)
                .where(REMINDER.STATUS.eq("pending"))
                .orderBy(REMINDER.CREATED_AT.desc())
                .fetch().map(RecordMapper::reminder);
    }

    /** 判断某物品当日是否已有指定类型的待处理提醒（预测提醒同日去重）。 */
    public boolean hasPendingOnDate(Long itemId, String type, LocalDate date) {
        // 流式过滤：把创建时间落在目标日的待处理记录找出任意一条
        return dsl.selectFrom(REMINDER)
                .where(REMINDER.ITEM_ID.eq(itemId))
                .and(REMINDER.TYPE.eq(type))
                .and(REMINDER.STATUS.eq("pending"))
                .fetchStream()
                .anyMatch(r -> r.getCreatedAt() != null
                        && r.getCreatedAt().toLocalDate().equals(date));
    }

    /** 新增预测提醒。 */
    public void insertPredicted(Long itemId, String level, LocalDate dueDate) {
        dsl.insertInto(REMINDER)
                .set(REMINDER.ITEM_ID, itemId)
                .set(REMINDER.TYPE, "predicted_restock")
                .set(REMINDER.LEVEL, level)
                .set(REMINDER.DUE_DATE, dueDate)
                .set(REMINDER.STATUS, "pending")
                .execute();
    }

    /** 将某物品某类型的待处理提醒标记为 handled。 */
    public void markHandled(Long itemId, String type, LocalDateTime now) {
        dsl.update(REMINDER)
                .set(REMINDER.STATUS, "handled")
                .set(REMINDER.HANDLED_AT, now)
                .where(REMINDER.ITEM_ID.eq(itemId))
                .and(REMINDER.TYPE.eq(type))
                .and(REMINDER.STATUS.eq("pending"))
                .execute();
    }
}
