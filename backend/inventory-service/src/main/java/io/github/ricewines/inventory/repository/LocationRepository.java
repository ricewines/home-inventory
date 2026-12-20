package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

import static io.github.ricewines.inventory.jooq.tables.Location.LOCATION;

/**
 * 位置数据访问层：封装 location 表查询与写入。
 *
 * @author 池老师
 */
@Repository
public class LocationRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public LocationRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 查询全部位置，按编码升序（构建位置树的数据源）。 */
    public List<Entities.Location> findAll() {
        return dsl.selectFrom(LOCATION).orderBy(LOCATION.CODE.asc())
                .fetch().map(RecordMapper::location);
    }

    /** 按编码查询位置。 */
    public Optional<Entities.Location> findByCode(String code) {
        return Optional.ofNullable(dsl.selectFrom(LOCATION).where(LOCATION.CODE.eq(code)).fetchOne())
                .map(RecordMapper::location);
    }

    /** 统计某前缀下的子位置数（删除校验）。 */
    public long countChildren(String code) {
        return dsl.fetchCount(LOCATION, LOCATION.CODE.like(code + ".%"));
    }

    /** 新增位置，返回新记录实体。 */
    public Entities.Location insert(String code, String name, String level, Long parentId) {
        dsl.insertInto(LOCATION)
                .set(LOCATION.CODE, code)
                .set(LOCATION.NAME, name)
                .set(LOCATION.LEVEL, level)
                .set(LOCATION.PARENT_ID, parentId)
                .execute();
        return findByCode(code).orElseThrow();
    }

    /** 重命名位置，返回受影响行数。 */
    public int rename(String code, String name) {
        return dsl.update(LOCATION).set(LOCATION.NAME, name)
                .where(LOCATION.CODE.eq(code)).execute();
    }

    /** 删除位置。 */
    public void delete(String code) {
        dsl.deleteFrom(LOCATION).where(LOCATION.CODE.eq(code)).execute();
    }

    /** 取当前位置编码集合（含子级前缀），供编号生成使用。 */
    public List<String> codesLike(String prefix) {
        return dsl.select(LOCATION.CODE).from(LOCATION)
                .where(LOCATION.CODE.like(prefix)).fetch(LOCATION.CODE);
    }
}
