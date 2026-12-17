package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.Dtos;
import org.jooq.DSLContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static io.github.ricewines.inventory.jooq.tables.AppUser.APP_USER;
import static io.github.ricewines.inventory.jooq.tables.TrustedDevice.TRUSTED_DEVICE;

/**
 * 认证服务：签发内存 Token、校验、可信设备免登录。
 * 家庭本地场景，Token 存内存即可；重启后需重新登录（可信设备仍可免密）。
 */
@Service
public class AuthService {
    private final DSLContext dsl;
    private final PasswordEncoder encoder;
    private final long ttlHours;

    /** token -> username */
    private final Map<String, String> tokens = new ConcurrentHashMap<>();
    /** token -> 过期时间(epoch milli) */
    private final Map<String, Long> expiries = new ConcurrentHashMap<>();

    public AuthService(DSLContext dsl,
                       PasswordEncoder encoder,
                       @Value("${inventory.auth.token-ttl-hours:168}") long ttlHours) {
        this.dsl = dsl;
        this.encoder = encoder;
        this.ttlHours = ttlHours;
    }

    /** 账号密码登录；成功后如携带 deviceId 且该设备尚未登记，自动绑定为可信设备。 */
    public Map<String, Object> login(Dtos.LoginInput in) {
        var rec = dsl.selectFrom(APP_USER)
                .where(APP_USER.USERNAME.eq(in.username()))
                .fetchOne();
        if (rec == null || !"active".equals(rec.getStatus())) {
            throw AppError.of("E2003", "账号不存在或已禁用");
        }
        String stored = rec.getPasswordHash();
        // 兼容两种存储：BCrypt 哈希，或种子明文（首次登录自动升级为 BCrypt）
        boolean ok;
        if (stored != null && stored.startsWith("$2")) {
            ok = encoder.matches(in.password(), stored);
        } else {
            ok = stored != null && stored.equals(in.password());
            if (ok) {
                dsl.update(APP_USER).set(APP_USER.PASSWORD_HASH, encoder.encode(in.password()))
                        .where(APP_USER.ID.eq(rec.getId())).execute();
            }
        }
        if (!ok) {
            throw AppError.of("E2003", "密码错误");
        }
        String token = issue(rec.getUsername());
        if (in.deviceId() != null && !in.deviceId().isBlank()) {
            bindTrustedDevice(rec.getId(), in.deviceId(), null);
        }
        return session(rec, token);
    }

    /** 可信设备免登录：凭 deviceId 找到绑定账号直接签发 Token。 */
    public Map<String, Object> deviceLogin(Dtos.DeviceLoginInput in) {
        var dev = dsl.selectFrom(TRUSTED_DEVICE)
                .where(TRUSTED_DEVICE.DEVICE_ID.eq(in.deviceId())).fetchOne();
        if (dev == null) {
            throw AppError.of("E2004", "当前设备未绑定账号，请先账号登录");
        }
        var user = dsl.selectFrom(APP_USER)
                .where(APP_USER.ID.eq(dev.getUserId())).fetchOne();
        if (user == null || !"active".equals(user.getStatus())) {
            throw AppError.of("E2004", "绑定账号已禁用");
        }
        dsl.update(TRUSTED_DEVICE)
                .set(TRUSTED_DEVICE.LAST_LOGIN_AT, LocalDateTime.now())
                .where(TRUSTED_DEVICE.DEVICE_ID.eq(in.deviceId())).execute();
        return session(user, issue(user.getUsername()));
    }

    /** 注册新账号（member 角色）。 */
    public Map<String, Object> register(Dtos.RegisterInput in) {
        if (in.username() == null || in.username().isBlank()
                || in.password() == null || in.password().length() < 4) {
            throw AppError.of("E1001", "账号不能为空且密码至少 4 位");
        }
        int exists = dsl.fetchCount(APP_USER, APP_USER.USERNAME.eq(in.username()));
        if (exists > 0) {
            throw AppError.of("E2002", "账号已存在");
        }
        dsl.insertInto(APP_USER)
                .set(APP_USER.USERNAME, in.username())
                .set(APP_USER.DISPLAY_NAME, in.displayName() == null ? in.username() : in.displayName())
                .set(APP_USER.PASSWORD_HASH, encoder.encode(in.password()))
                .set(APP_USER.ROLE, "member")
                .set(APP_USER.STATUS, "active")
                .execute();
        var user = dsl.selectFrom(APP_USER).where(APP_USER.USERNAME.eq(in.username())).fetchOne();
        return session(user, issue(user.getUsername()));
    }

    /** 将当前设备登记为可信设备（需已登录）。 */
    public void trustDevice(String username, Dtos.TrustDeviceInput in) {
        var user = dsl.selectFrom(APP_USER).where(APP_USER.USERNAME.eq(username)).fetchOne();
        if (user == null) throw AppError.of("E2003", "账号不存在");
        bindTrustedDevice(user.getId(), in.deviceId(), in.deviceName());
    }

    /** 取消可信设备。 */
    public void untrustDevice(String deviceId) {
        dsl.deleteFrom(TRUSTED_DEVICE).where(TRUSTED_DEVICE.DEVICE_ID.eq(deviceId)).execute();
    }

    private void bindTrustedDevice(Long userId, String deviceId, String name) {
        LocalDateTime now = LocalDateTime.now();
        int updated = dsl.update(TRUSTED_DEVICE)
                .set(TRUSTED_DEVICE.USER_ID, userId)
                .set(TRUSTED_DEVICE.DEVICE_NAME, name)
                .set(TRUSTED_DEVICE.LAST_LOGIN_AT, now)
                .where(TRUSTED_DEVICE.DEVICE_ID.eq(deviceId))
                .execute();
        if (updated == 0) {
            dsl.insertInto(TRUSTED_DEVICE)
                    .set(TRUSTED_DEVICE.DEVICE_ID, deviceId)
                    .set(TRUSTED_DEVICE.USER_ID, userId)
                    .set(TRUSTED_DEVICE.DEVICE_NAME, name)
                    .set(TRUSTED_DEVICE.LAST_LOGIN_AT, now)
                    .execute();
        }
    }

    /** 校验 Token，返回用户名；过期返回 null。 */
    public String resolve(String token) {
        if (token == null) return null;
        Long exp = expiries.get(token);
        if (exp == null) return null;
        if (System.currentTimeMillis() > exp) {
            tokens.remove(token);
            expiries.remove(token);
            return null;
        }
        return tokens.get(token);
    }

    public void logout(String token) {
        tokens.remove(token);
        expiries.remove(token);
    }

    public boolean isTrusted(String deviceId) {
        return deviceId != null && dsl.fetchCount(
                TRUSTED_DEVICE, TRUSTED_DEVICE.DEVICE_ID.eq(deviceId)) > 0;
    }

    private String issue(String username) {
        String token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
        tokens.put(token, username);
        expiries.put(token, System.currentTimeMillis() + ttlHours * 3600_000L);
        return token;
    }

    private Map<String, Object> session(io.github.ricewines.inventory.jooq.tables.records.AppUserRecord user, String token) {
        return Map.of(
                "token", token,
                "username", user.getUsername(),
                "displayName", user.getDisplayName(),
                "role", user.getRole(),
                "expiresInHours", ttlHours
        );
    }
}
