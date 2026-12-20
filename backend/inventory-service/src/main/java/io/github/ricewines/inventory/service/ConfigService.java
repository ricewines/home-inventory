package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.repository.ConfigRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 系统配置读写：所有口径参数集中在 app_config 表，运行时读取数据库值，缺省回退默认值。
 * jOOQ 访问由 ConfigRepository 承担，本类只做类型转换与口径校验。
 *
 * @author 池老师
 */
@Service
public class ConfigService {
    private final ConfigRepository repo;      // 配置数据访问
    private final TemporalService temporal;   // 配置历史记录

    public ConfigService(ConfigRepository repo, TemporalService temporal) {
        this.repo = repo;
        this.temporal = temporal;
    }

    /** 读取单个配置值。 */
    public String get(String key) {
        return repo.get(key);
    }

    /** 读取整型配置，解析失败回退默认值。 */
    public int integer(String key, int def) {
        String v = get(key);
        if (v == null || v.isBlank()) return def;
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** 读取小数配置，解析失败回退默认值。 */
    public BigDecimal decimal(String key, BigDecimal def) {
        String v = get(key);
        if (v == null || v.isBlank()) return def;
        try {
            return new BigDecimal(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** 写入配置：先落库（返回 INSERT/UPDATE），再校验巡检约束，最后记录历史。 */
    @Transactional
    public void set(String key, String value) {
        // 1. 键非空校验
        if (key == null || key.isBlank()) throw AppError.of("E1000", "配置键不能为空");
        String v = value == null ? "" : value;
        // 2. 落库并拿到变更类型
        String changeType = repo.upsert(key, v);
        // 3. 校验巡检周期约束：T_scan <= L / 2（失败抛异常，事务回滚写入）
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
        // 4. 读取配置实体（含描述）并记录历史版本
        var rec = repo.findEntity(key);
        temporal.recordConfig(key, v, rec == null ? null : rec.description(), changeType);
    }

    /** 读取全部配置为字典。 */
    public Map<String, String> all() {
        return repo.all();
    }

    /**
     * 登记自定义单位：若该单位不在 unit_options 中则追加，使其录入后自动成为可选项。
     * 采用 Java8 Stream 去重合并，保持"默认在前、自定义在后"的顺序，幂等不重复。
     */
    public void registerUnit(String unit) {
        // 1. 空单位忽略（正常已被物品校验拦截，这里再兜底）
        if (unit == null || unit.isBlank()) return;
        String u = unit.trim();
        // 2. 读取现有选项，按逗号拆分为列表
        String raw = repo.get("unit_options");
        var options = new java.util.ArrayList<String>();
        if (raw != null && !raw.isBlank()) {
            // 逐个去空格后过滤空项
            options.addAll(java.util.Arrays.stream(raw.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList());
        }
        // 3. 已存在则不重复追加，直接返回（幂等）
        if (options.contains(u)) return;
        // 4. 追加自定义单位并用逗号拼接写回配置
        options.add(u);
        String joined = String.join(",", options);
        String changeType = repo.upsert("unit_options", joined);
        // 5. 记录配置变更历史，保持时态可追溯
        var rec = repo.findEntity("unit_options");
        temporal.recordConfig("unit_options", joined, rec == null ? null : rec.description(), changeType);
    }
}
