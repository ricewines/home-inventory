package io.github.ricewines.inventory.repository;

import io.github.ricewines.inventory.domain.Entities;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

import static io.github.ricewines.inventory.jooq.tables.AppUser.APP_USER;
import static io.github.ricewines.inventory.jooq.tables.TrustedDevice.TRUSTED_DEVICE;

/**
 * 用户与可信设备数据访问层：封装 app_user / trusted_device 读写。
 *
 * @author 池老师
 */
@Repository
public class UserRepository {
    private final DSLContext dsl; // jOOQ 执行上下文

    public UserRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** 按账号查询用户。 */
    public Optional<Entities.AppUser> findByUsername(String username) {
        return Optional.ofNullable(dsl.selectFrom(APP_USER).where(APP_USER.USERNAME.eq(username)).fetchOne())
                .map(RecordMapper::appUser);
    }

    /** 按主键查询用户。 */
    public Optional<Entities.AppUser> findById(Long id) {
        return Optional.ofNullable(dsl.selectFrom(APP_USER).where(APP_USER.ID.eq(id)).fetchOne())
                .map(RecordMapper::appUser);
    }

    /** 统计账号是否已存在。 */
    public int countByUsername(String username) {
        return dsl.fetchCount(APP_USER, APP_USER.USERNAME.eq(username));
    }

    /** 升级明文密码为 BCrypt 哈希。 */
    public void updatePasswordHash(Long id, String hash) {
        dsl.update(APP_USER).set(APP_USER.PASSWORD_HASH, hash)
                .where(APP_USER.ID.eq(id)).execute();
    }

    /** 注册新用户，返回新用户实体。 */
    public Entities.AppUser insert(String username, String displayName, String passwordHash,
                                   String role, String status) {
        dsl.insertInto(APP_USER)
                .set(APP_USER.USERNAME, username)
                .set(APP_USER.DISPLAY_NAME, displayName)
                .set(APP_USER.PASSWORD_HASH, passwordHash)
                .set(APP_USER.ROLE, role)
                .set(APP_USER.STATUS, status)
                .execute();
        return findByUsername(username).orElseThrow();
    }

    /** 按设备标识查询可信设备。 */
    public Optional<Entities.TrustedDevice> findDevice(String deviceId) {
        return Optional.ofNullable(dsl.selectFrom(TRUSTED_DEVICE)
                .where(TRUSTED_DEVICE.DEVICE_ID.eq(deviceId)).fetchOne())
                .map(RecordMapper::trustedDevice);
    }

    /** 判断设备是否可信。 */
    public boolean isTrusted(String deviceId) {
        return deviceId != null && dsl.fetchCount(TRUSTED_DEVICE,
                TRUSTED_DEVICE.DEVICE_ID.eq(deviceId)) > 0;
    }

    /** 绑定或更新可信设备（存在则更新，否则插入）。 */
    public void bindDevice(Long userId, String deviceId, String name, LocalDateTime now) {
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

    /** 更新设备最近登录时间。 */
    public void touchDevice(String deviceId, LocalDateTime now) {
        dsl.update(TRUSTED_DEVICE).set(TRUSTED_DEVICE.LAST_LOGIN_AT, now)
                .where(TRUSTED_DEVICE.DEVICE_ID.eq(deviceId)).execute();
    }

    /** 取消可信设备。 */
    public void untrustDevice(String deviceId) {
        dsl.deleteFrom(TRUSTED_DEVICE).where(TRUSTED_DEVICE.DEVICE_ID.eq(deviceId)).execute();
    }
}
