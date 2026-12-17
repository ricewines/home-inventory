package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import static io.github.ricewines.inventory.jooq.tables.AppConfig.APP_CONFIG;

/** 系统配置读写：所有口径参数集中在 app_config 表，运行时读取数据库值，缺省回退默认值。 */
@Service
public class ConfigService {
    private final DSLContext dsl;
    private final TemporalService temporal;

    public ConfigService(DSLContext dsl, TemporalService temporal) {
        this.dsl = dsl;
        this.temporal = temporal;
    }

    public String get(String key) {
        return dsl.select(APP_CONFIG.VALUE).from(APP_CONFIG)
                .where(APP_CONFIG.KEY.eq(key))
                .fetchOne(APP_CONFIG.VALUE);
    }

    public int integer(String key, int def) {
        String v = get(key);
        if (v == null || v.isBlank()) return def;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public BigDecimal decimal(String key, BigDecimal def) {
        String v = get(key);
        if (v == null || v.isBlank()) return def;
        try {
            return new BigDecimal(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    @Transactional
    public void set(String key, String value) {
        if (key == null || key.isBlank()) throw AppError.of("E1000", "配置键不能为空");
        String v = value == null ? "" : value;
        int updated = dsl.update(APP_CONFIG)
                .set(APP_CONFIG.VALUE, v)
                .where(APP_CONFIG.KEY.eq(key))
                .execute();
        String changeType = updated == 0 ? "INSERT" : "UPDATE";
        if (updated == 0) {
            dsl.insertInto(APP_CONFIG)
                    .set(APP_CONFIG.KEY, key)
                    .set(APP_CONFIG.VALUE, v)
                    .execute();
        }
        // 校验巡检周期约束：T_scan <= L / 2
        if ("scan_interval_days".equals(key)) {
            try {
                int scan = Integer.parseInt(value.trim());
                int lead = integer("consumption_alert_days", 7);
                if (scan > lead / 2.0) {
                    throw AppError.of("E1000", "巡检周期 T_scan 须 ≤ 提前量 L / 2，当前 L=" + lead);
                }
            } catch (NumberFormatException e) {
                throw AppError.of("E1000", "巡检周期必须为整数天");
            }
        }
        var rec = dsl.selectFrom(APP_CONFIG).where(APP_CONFIG.KEY.eq(key)).fetchOne();
        temporal.recordConfig(key, v, rec == null ? null : rec.getDescription(), changeType);
    }

    public Map<String, String> all() {
        Map<String, String> out = new LinkedHashMap<>();
        dsl.select(APP_CONFIG.KEY, APP_CONFIG.VALUE).from(APP_CONFIG).fetch()
                .forEach(r -> out.put(r.value1(), r.value2()));
        return out;
    }
}
