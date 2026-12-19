package com.aigw.gateway.auth;

import com.aigw.gateway.core.config.PasswordPolicy;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.port.PasswordHasher;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 平台用户管理：改密、创建管理员、查询列表、启停（详细设计 §11.1）。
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

    /** 修改自己的密码：先校验原密码，再校验新密码强度，最后写入新哈希。 */
    public void changePassword(long userId, String oldPassword, String newPassword) {
        PlatformUser user = users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.ADMIN_USER_NOT_FOUND));
        if (!hasher.matches(oldPassword, user.passwordHash())) {
            throw new ApiException(ErrorCode.ADMIN_OLD_PASSWORD_WRONG);
        }
        if (!PasswordPolicy.isValid(newPassword, user.username())) {
            throw new ApiException(ErrorCode.BAD_REQUEST,
                    "新密码至少 " + PasswordPolicy.MIN_LENGTH + " 位且不能与用户名相同");
        }
        users.updatePasswordHash(userId, hasher.hash(newPassword));
    }

    /** 创建管理员：用户名唯一、密码强度校验，返回新用户 id。 */
    public long createUser(String username, String rawPassword) {
        String name = username == null ? "" : username.trim();
        if (name.isEmpty() || !PasswordPolicy.isValid(rawPassword, name)) {
            throw new ApiException(ErrorCode.BAD_REQUEST,
                    "用户名不能为空，密码至少 " + PasswordPolicy.MIN_LENGTH
                            + " 位且不能与用户名相同");
        }
        if (users.existsByUsername(name)) {
            throw new ApiException(ErrorCode.ADMIN_USER_EXISTS);
        }
        return users.insert(name, hasher.hash(rawPassword));
    }

    public List<PlatformUser> listUsers() {
        return users.findAll();
    }

    /** 启用/禁用用户：禁止禁用当前登录账号和最后一个启用的管理员。 */
    public void setStatus(long operatorId, long targetId, String status) {
        if (!PlatformUser.STATUS_ENABLED.equals(status) && !"DISABLED".equals(status)) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "status 必须为 ENABLED 或 DISABLED");
        }
        PlatformUser target = users.findById(targetId)
                .orElseThrow(() -> new ApiException(ErrorCode.ADMIN_USER_NOT_FOUND));
        if ("DISABLED".equals(status)) {
            if (targetId == operatorId) {
                throw new ApiException(ErrorCode.BAD_REQUEST, "不能禁用当前登录账号");
            }
            if (target.enabled()) {
                if (!users.disableUnlessLastEnabled(targetId)) {
                    throw new ApiException(ErrorCode.ADMIN_LAST_ENABLED);
                }
                return;
            }
        }
        users.updateStatus(targetId, status);
    }
}
