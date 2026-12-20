package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.util.List;

import static io.github.ricewines.inventory.jooq.tables.UserFeedback.USER_FEEDBACK;
import static org.jooq.impl.DSL.max;

/**
 * 反馈数据访问层：封装 user_feedback 表读写。
 *
 * @author 池老师
 */
@Repository
public class FeedbackRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public FeedbackRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 新增反馈，返回新主键。 */
    public Long insert(Long userId, String category, String content, String contact) {
        dsl.insertInto(USER_FEEDBACK)
                .set(USER_FEEDBACK.USER_ID, userId)
                .set(USER_FEEDBACK.CATEGORY, category)
                .set(USER_FEEDBACK.CONTENT, content)
                .set(USER_FEEDBACK.CONTACT, contact)
                .set(USER_FEEDBACK.STATUS, "open")
                .execute();
        return dsl.select(max(USER_FEEDBACK.ID)).from(USER_FEEDBACK).fetchOne(0, Long.class);
    }

    /** 查询最近 200 条反馈，按创建时间倒序。 */
    public List<Entities.Feedback> findRecent() {
        return dsl.selectFrom(USER_FEEDBACK)
                .orderBy(USER_FEEDBACK.CREATED_AT.desc())
                .limit(200).fetch().map(RecordMapper::feedback);
    }
}
