package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static io.github.ricewines.inventory.jooq.tables.Category.CATEGORY;

/**
 * 分类数据访问层：封装 category 表查询。
 *
 * @author 池老师
 */
@Repository
public class CategoryRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public CategoryRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 查询全部分类，按主键升序。 */
    public List<Entities.Category> findAll() {
        return dsl.selectFrom(CATEGORY).orderBy(CATEGORY.ID.asc())
                .fetch().map(RecordMapper::category);
    }

    /** 构建「分类ID → 分类名称」字典（资产汇总按分类归集用）。 */
    public Map<Long, String> idToNameMap() {
        // 流式收集为 LinkedHashMap，value 合并保留先出现者，保持字典顺序
        return findAll().stream().collect(Collectors.toMap(
                Entities.Category::id,       // 键：分类主键
                Entities.Category::name,     // 值：分类名称
                (a, b) -> a,                 // 重复键取第一个
                java.util.LinkedHashMap::new));
    }

    /** 判断分类是否存在。 */
    public boolean exists(Long id) {
        return dsl.fetchCount(CATEGORY, CATEGORY.ID.eq(id)) > 0;
    }

    /** 读取分类默认折旧年限（估值口径需要）。 */
    public Integer findDefaultYears(Long id) {
        return dsl.select(CATEGORY.DEFAULT_YEARS).from(CATEGORY)
                .where(CATEGORY.ID.eq(id)).fetchOne(CATEGORY.DEFAULT_YEARS);
    }
}
