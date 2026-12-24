package com.aigw.gateway.auth;

import com.aigw.gateway.core.config.PasswordPolicy;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.PasswordHasher;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * 平台账号管理：改密、创建 ADMIN/USER、过滤查询、启停、改角色与重置密码。
 *
 * <p>只依赖 core 端口，不感知 Web/Servlet；密码始终经 {@link PasswordHasher} 哈希后落库，
 * 服务层不返回 passwordHash。禁用操作禁止针对当前登录账号或最后一个启用账号。
 */
@Service
public class AdminUserService {

    private final PlatformUserRepository users;
    private final PasswordHasher hasher;

    public AdminUserService(PlatformUserRepository users, PasswordHasher hasher) {
        this.users = users;
        this.hasher = hasher;
    }

    /** 修改自己的密码：校验原密码与新密码强度，并写入新的密码变更时间。 */
    public PlatformUser changePassword(long userId, String oldPassword, String newPassword) {
        PlatformUser user = users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.ADMIN_USER_NOT_FOUND));
        if (!hasher.matches(oldPassword, user.passwordHash())) {
            throw new ApiException(ErrorCode.ADMIN_OLD_PASSWORD_WRONG);
        }
        if (!PasswordPolicy.isValid(newPassword, user.username())) {
            throw new ApiException(ErrorCode.BAD_REQUEST,
                    "新密码至少 " + PasswordPolicy.MIN_LENGTH + " 位且不能与用户名相同");
        }
        users.updatePasswordHash(userId, hasher.hash(newPassword), Instant.now());
        return getUser(userId);
    }

    /** 兼容旧调用：创建 ADMIN，返回新用户 id。 */
    public long createUser(String username, String rawPassword) {
        return createUser(username, rawPassword, PlatformUser.ROLE_ADMIN).id();
    }

    /** 创建 ADMIN/USER：角色必填、用户名唯一、密码强度校验。 */
    public PlatformUser createUser(String username, String rawPassword, String roleValue) {
        PlatformUserRole role = parseRole(roleValue);
        String name = username == null ? "" : username.trim();
        if (name.isEmpty() || !PasswordPolicy.isValid(rawPassword, name)) {
            throw new ApiException(ErrorCode.BAD_REQUEST,
                    "用户名不能为空，密码至少 " + PasswordPolicy.MIN_LENGTH
                            + " 位且不能与用户名相同");
        }
        if (users.existsByUsername(name)) {
            throw new ApiException(ErrorCode.ADMIN_USER_EXISTS);
        }
        long id = users.insert(name, hasher.hash(rawPassword), role);
        return getUser(id);
    }

    public List<PlatformUser> listUsers() {
        return users.findAll();
    }

    /** 按角色/状态/用户名字符串过滤平台账号；空字符串视为未提供过滤条件。 */
    public List<PlatformUser> listUsers(String roleValue, String statusValue, String keywordValue) {
        String role = trimToNull(roleValue);
        String status = trimToNull(statusValue);
        String keyword = trimToNull(keywordValue);
        if (role != null && !PlatformUserRole.isValid(role)) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "role 仅允许 ADMIN 或 USER");
        }
        if (status != null) {
            validateStatus(status);
        }
        if (keyword != null && keyword.length() > 128) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "keyword 长度不能超过 128");
        }
        String needle = keyword == null ? null : keyword.toLowerCase(Locale.ROOT);
        return users.findAll().stream()
                .filter(user -> role == null || user.role().name().equals(role))
                .filter(user -> status == null || user.status().equals(status))
                .filter(user -> needle == null
                        || user.username().toLowerCase(Locale.ROOT).contains(needle))
                .toList();
    }

    public PlatformUser getUser(long id) {
        return users.findById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.ADMIN_USER_NOT_FOUND));
    }

    /** 启用/禁用用户：禁止禁用当前登录账号和最后一个启用的管理员。 */
    public void setStatus(long operatorId, long targetId, String status) {
        updateUser(operatorId, targetId, status, null);
    }

    /**
     * 更新平台账号状态与角色；两者至少提供一个。
     *
     * <p>禁用或降级启用 ADMIN 时使用数据库原子保护，并发下仍保证至少保留一个启用 ADMIN。
     */
    public PlatformUser updateUser(long operatorId, long targetId, String statusValue, String roleValue) {
        String status = trimToNull(statusValue);
        String role = trimToNull(roleValue);
        if (status == null && role == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "status 与 role 至少提供一个");
        }
        if (status != null) {
            validateStatus(status);
        }
        PlatformUserRole newRole = role == null ? null : parseRole(role);
        PlatformUser target = users.findById(targetId)
                .orElseThrow(() -> new ApiException(ErrorCode.ADMIN_USER_NOT_FOUND));
        String nextStatus = status == null ? target.status() : status;
        PlatformUserRole nextRole = newRole == null ? target.role() : newRole;

        if (PlatformUser.STATUS_DISABLED.equals(nextStatus) && targetId == operatorId) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "不能禁用当前登录账号");
        }
        if (target.status().equals(nextStatus) && target.role() == nextRole) {
            return target;
        }
        if (newRole == null && PlatformUser.STATUS_DISABLED.equals(nextStatus)) {
            if (!users.disableUnlessLastEnabled(targetId)) {
                throw new ApiException(ErrorCode.ADMIN_LAST_ENABLED);
            }
            return getUser(targetId);
        }
        if (!users.updateRoleAndStatusUnlessLastEnabledAdmin(targetId, nextRole, nextStatus)) {
            throw new ApiException(ErrorCode.ADMIN_LAST_ENABLED);
        }
        return getUser(targetId);
    }

    /** 管理员重置目标密码并刷新 password_changed_at，使目标旧会话立即失效。 */
    public PlatformUser resetPassword(long targetId, String newPassword) {
        PlatformUser target = getUser(targetId);
        if (!PasswordPolicy.isValid(newPassword, target.username())) {
            throw new ApiException(ErrorCode.BAD_REQUEST,
                    "新密码至少 " + PasswordPolicy.MIN_LENGTH + " 位且不能与用户名相同");
        }
        users.updatePasswordHash(targetId, hasher.hash(newPassword), Instant.now());
        return getUser(targetId);
    }

    private static PlatformUserRole parseRole(String value) {
        if (!PlatformUserRole.isValid(value)) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "role 仅允许 ADMIN 或 USER");
        }
        return PlatformUserRole.from(value);
    }

    private static void validateStatus(String status) {
        if (!PlatformUser.STATUS_ENABLED.equals(status) && !PlatformUser.STATUS_DISABLED.equals(status)) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "status 必须为 ENABLED 或 DISABLED");
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
