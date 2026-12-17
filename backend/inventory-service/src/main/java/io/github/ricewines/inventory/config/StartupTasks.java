package io.github.ricewines.inventory.config;

import io.github.ricewines.inventory.service.AuthService;
import io.github.ricewines.inventory.service.ConfigService;
import io.github.ricewines.inventory.service.ConsumptionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

import static io.github.ricewines.inventory.jooq.tables.AppUser.APP_USER;

/**
 * 启动任务与定时巡检：
 * 1) 种子账号明文密码自动升级 BCrypt；
 * 2) 启动补算：若 last_scan_date 非今日则重算全部消耗画像；
 * 3) 每日 08:00 定时全量巡检（对齐 scan_time 配置，按 last_scan_date 幂等）。
 */
@Component
public class StartupTasks implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(StartupTasks.class);

    private final org.jooq.DSLContext dsl;
    private final PasswordEncoder encoder;
    private final ConsumptionService consumption;
    private final ConfigService cfg;
    private final boolean scanEnabled;

    public StartupTasks(org.jooq.DSLContext dsl, PasswordEncoder encoder,
                        ConsumptionService consumption, ConfigService cfg,
                        @org.springframework.beans.factory.annotation.Value("${inventory.scan.enabled:true}") boolean scanEnabled) {
        this.dsl = dsl;
        this.encoder = encoder;
        this.consumption = consumption;
        this.cfg = cfg;
        this.scanEnabled = scanEnabled;
    }

    @Override
    public void run(String... args) {
        upgradePlaintextPasswords();
        try {
            String last = cfg.get("last_scan_date");
            if (!LocalDate.now().toString().equals(last)) {
                var r = consumption.recalcAll("startup");
                log.info("启动补算完成: {}", r);
            }
        } catch (Exception e) {
            log.warn("启动补算失败（不影响启动）: {}", e.getMessage());
        }
    }

    private void upgradePlaintextPasswords() {
        dsl.selectFrom(APP_USER).fetch().forEach(u -> {
            String hash = u.getPasswordHash();
            if (hash != null && !hash.startsWith("$2")) {
                dsl.update(APP_USER)
                        .set(APP_USER.PASSWORD_HASH, encoder.encode(hash))
                        .where(APP_USER.ID.eq(u.getId()))
                        .execute();
                log.info("已将账号 {} 的密码升级为 BCrypt", u.getUsername());
            }
        });
    }

    /** 每日定时巡检；cron 默认 08:00，可用 inventory.scan.cron 覆盖。 */
    @Scheduled(cron = "${inventory.scan.cron:0 0 8 * * *}")
    public void scheduledScan() {
        if (!scanEnabled) return;
        try {
            var r = consumption.recalcAll("scheduled");
            log.info("定时巡检完成: {}", r);
        } catch (Exception e) {
            log.error("定时巡检失败", e);
        }
    }
}
