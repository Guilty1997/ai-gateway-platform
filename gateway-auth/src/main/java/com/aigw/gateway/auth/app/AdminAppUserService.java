package com.aigw.gateway.auth.app;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.model.AppUserUpsert;
import com.aigw.gateway.core.port.TxRunner;
import com.aigw.gateway.core.port.out.AppUserRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/** 管理端业务用户服务：列表、幂等 upsert 与批量导入。 */
@Service
public final class AdminAppUserService {

    /** 分页查询结果。 */
    public record AppUserPage(List<AppUser> items, long total) {
    }

    private final AdminAppService appService;
    private final AppUserRepository users;
    private final TxRunner txRunner;

    public AdminAppUserService(AdminAppService appService, AppUserRepository users, TxRunner txRunner) {
        this.appService = appService;
        this.users = users;
        this.txRunner = txRunner;
    }

    /**
     * 按 app 分页查询业务用户。
     *
     * @param appId 应用标识
     * @param statusValue 可选状态过滤
     * @param keywordValue 可选 openId/displayName 关键词
     * @param page 从 0 开始的页码
     * @param size 每页数量
     * @return 当前页数据与总数
     */
    public AppUserPage list(String appId, String statusValue, String keywordValue, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "page 必须 >= 0 且 size 范围 1..100");
        }
        appService.requireApp(appId);
        String status = AppUserValidation.normalizeStatusFilter(statusValue);
        String keyword = AppUserValidation.normalizeKeyword(keywordValue);
        long offset = (long) page * size;
        long total = users.countByApp(appId, status, keyword);
        List<AppUser> items = offset >= total
                ? List.of()
                : users.findByApp(appId, status, keyword, Math.toIntExact(offset), size);
        return new AppUserPage(items, total);
    }

    public Optional<AppUser> find(String appId, String openId) {
        appService.requireApp(appId);
        return users.findByAppIdAndOpenId(appId, AppUserValidation.validateOpenId(openId));
    }

    /**
     * 管理端单用户幂等 upsert。
     *
     * @return 写入后的 app_user
     */
    public AppUser upsert(String appId, String openId, String displayName, String status) {
        appService.requireApp(appId);
        AppUserUpsert input = AppUserValidation.normalize(
                new AppUserUpsert(openId, displayName, status));
        return users.upsert(appId, input);
    }

    /**
     * 管理端批量 upsert；单次最多 500 条，整批在一个短事务内完成。
     *
     * @return 成功写入条数
     */
    public int importUsers(String appId, List<AppUserUpsert> inputs) {
        appService.requireApp(appId);
        List<AppUserUpsert> normalized = AppUserValidation.normalizeBatch(inputs);
        return txRunner.inTx(() -> {
            users.upsertAll(appId, normalized);
            return normalized.size();
        });
    }
}
