package io.github.ricewines.inventory.service;

import io.github.ricewines.inventory.common.AppError;
import io.github.ricewines.inventory.domain.Dtos;
import io.github.ricewines.inventory.domain.Entities;
import io.github.ricewines.inventory.domain.Views;
import io.github.ricewines.inventory.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 认证服务：签发内存 Token、校验、可信设备免登录。
 * 家庭本地场景，Token 存内存即可；重启后需重新登录（可信设备仍可免密）。
 * jOOQ 访问由 UserRepository 承担，本类只做认证编排，返回 SessionView POJO。
 *
 * @author 池老师
 */
@Service
public class AuthService {
    private final UserRepository users;       // 用户与设备数据访问
    private final PasswordEncoder encoder;    // 密码编码器
    private final long ttlHours;              // Token 有效期（小时）

    /** token -> username */
    private final Map<String, String> tokens = new ConcurrentHashMap<>();
    /** token -> 过期时间(epoch milli) */
    private final Map<String, Long> expiries = new ConcurrentHashMap<>();

    public AuthService(UserRepository users,
                       PasswordEncoder encoder,
                       @Value("${inventory.auth.token-ttl-hours:168}") long ttlHours) {
        this.users = users;
        this.encoder = encoder;
        this.ttlHours = ttlHours;
    }

    /** 账号密码登录；成功后如携带 deviceId 且该设备尚未登记，自动绑定为可信设备。 */
    public Views.SessionView login(Dtos.LoginInput in) {
        var rec = users.findByUsername(in.username())
                .orElseThrow(() -> AppError.of("E2003", "账号不存在或已禁用"));
        if (!"active".equals(rec.status())) {
            throw AppError.of("E2003", "账号不存在或已禁用");
        }
        String stored = rec.passwordHash();
        // 兼容两种存储：BCrypt 哈希，或种子明文（首次登录自动升级为 BCrypt）
        boolean ok;
        if (stored != null && stored.startsWith("$2")) {
            ok = encoder.matches(in.password(), stored);
        } else {
            ok = stored != null && stored.equals(in.password());
            if (ok) {
                users.updatePasswordHash(rec.id(), encoder.encode(in.password()));
            }
        }
        if (!ok) {
            throw AppError.of("E2003", "密码错误");
        }
        String token = issue(rec.username());
        if (in.deviceId() != null && !in.deviceId().isBlank()) {
            bindTrustedDevice(rec.id(), in.deviceId(), null);
        }
        return session(rec, token);
    }

    /** 可信设备免登录：凭 deviceId 找到绑定账号直接签发 Token。 */
    public Views.SessionView deviceLogin(Dtos.DeviceLoginInput in) {
        var dev = users.findDevice(in.deviceId())
                .orElseThrow(() -> AppError.of("E2004", "当前设备未绑定账号，请先账号登录"));
        var user = users.findById(dev.userId())
                .orElseThrow(() -> AppError.of("E2004", "绑定账号已禁用"));
        if (!"active".equals(user.status())) {
            throw AppError.of("E2004", "绑定账号已禁用");
        }
        users.touchDevice(in.deviceId(), LocalDateTime.now());
        return session(user, issue(user.username()));
    }

    /** 注册新账号（member 角色）。 */
    public Views.SessionView register(Dtos.RegisterInput in) {
        if (in.username() == null || in.username().isBlank()
                || in.password() == null || in.password().length() < 4) {
            throw AppError.of("E1001", "账号不能为空且密码至少 4 位");
        }
        if (users.countByUsername(in.username()) > 0) {
            throw AppError.of("E2002", "账号已存在");
        }
        var user = users.insert(in.username(),
                in.displayName() == null ? in.username() : in.displayName(),
                encoder.encode(in.password()), "member", "active");
        return session(user, issue(user.username()));
    }

    /** 将当前设备登记为可信设备（需已登录）。 */
    public void trustDevice(String username, Dtos.TrustDeviceInput in) {
        var user = users.findByUsername(username)
                .orElseThrow(() -> AppError.of("E2003", "账号不存在"));
        bindTrustedDevice(user.id(), in.deviceId(), in.deviceName());
    }

    /** 取消可信设备。 */
    public void untrustDevice(String deviceId) {
        users.untrustDevice(deviceId);
    }

    /** 绑定或更新可信设备（存在则更新，否则插入）。 */
    private void bindTrustedDevice(Long userId, String deviceId, String name) {
        users.bindDevice(userId, deviceId, name, LocalDateTime.now());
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

    /** 登出：清除 Token。 */
    public void logout(String token) {
        tokens.remove(token);
        expiries.remove(token);
    }

    /** 判断设备是否可信。 */
    public boolean isTrusted(String deviceId) {
        return users.isTrusted(deviceId);
    }

    /** 签发 Token 并记录过期时间。 */
    private String issue(String username) {
        String token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
        tokens.put(token, username);
        expiries.put(token, System.currentTimeMillis() + ttlHours * 3600_000L);
        return token;
    }

    /** 用户实体 + Token → 会话视图。 */
    private Views.SessionView session(Entities.AppUser user, String token) {
        return new Views.SessionView(token, user.username(), user.displayName(), user.role(), ttlHours);
    }
}
