package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.ricewines.inventory.jooq.tables.AppConfig.APP_CONFIG;

/**
 * 系统配置数据访问层：封装 app_config 表读写。
 *
 * @author 池老师
 */
@Repository
public class ConfigRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public ConfigRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 读取单个配置值。 */
    public String get(String key) {
        return dsl.select(APP_CONFIG.VALUE).from(APP_CONFIG)
                .where(APP_CONFIG.KEY.eq(key)).fetchOne(APP_CONFIG.VALUE);
    }

    /** 读取全部配置为「键 → 值」字典（保持查询顺序）。 */
    public Map<String, String> all() {
        Map<String, String> out = new LinkedHashMap<>();
        dsl.select(APP_CONFIG.KEY, APP_CONFIG.VALUE).from(APP_CONFIG).fetch()
                .forEach(r -> out.put(r.value1(), r.value2()));
        return out;
    }

    /** 写入配置：存在则更新返回 UPDATE，否则插入返回 INSERT。 */
    public String upsert(String key, String value) {
        int updated = dsl.update(APP_CONFIG).set(APP_CONFIG.VALUE, value)
                .where(APP_CONFIG.KEY.eq(key)).execute();
        if (updated == 0) {
            dsl.insertInto(APP_CONFIG)
                    .set(APP_CONFIG.KEY, key).set(APP_CONFIG.VALUE, value).execute();
            return "INSERT";
        }
        return "UPDATE";
    }

    /** 读取配置实体（含描述），供历史记录使用。 */
    public Entities.AppConfig findEntity(String key) {
        var r = dsl.selectFrom(APP_CONFIG).where(APP_CONFIG.KEY.eq(key)).fetchOne();
        return r == null ? null : RecordMapper.appConfig(r);
    }
}
