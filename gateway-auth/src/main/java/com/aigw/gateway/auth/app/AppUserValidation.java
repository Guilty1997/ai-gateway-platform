package com.aigw.gateway.auth.app;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.model.AppUserUpsert;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** app_user 管理端与同步接口共用的字段校验。 */
final class AppUserValidation {

    static final int MAX_BATCH_SIZE = 500;
    static final int MAX_DISPLAY_NAME = 128;
    private static final int MAX_KEYWORD = 128;
    private static final Pattern OPEN_ID = Pattern.compile("^[A-Za-z0-9_.:@-]{1,128}$");

    private AppUserValidation() {
    }

    static List<AppUserUpsert> normalizeBatch(List<AppUserUpsert> inputs) {
        if (inputs == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "users 不能为空");
        }
        if (inputs.size() > MAX_BATCH_SIZE) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "users 单次最多 " + MAX_BATCH_SIZE + " 条");
        }
        List<AppUserUpsert> normalized = new ArrayList<>(inputs.size());
        for (AppUserUpsert input : inputs) {
            normalized.add(normalize(input));
        }
        return List.copyOf(normalized);
    }

    static AppUserUpsert normalize(AppUserUpsert input) {
        if (input == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "用户项不能为空");
        }
        String openId = validateOpenId(input.openId());
        String displayName = trimToNull(input.displayName());
        if (displayName != null && displayName.length() > MAX_DISPLAY_NAME) {
            throw new ApiException(ErrorCode.BAD_REQUEST,
                    "displayName 长度不能超过 " + MAX_DISPLAY_NAME);
        }
        validateStatus(input.status());
        return new AppUserUpsert(openId, displayName, input.status());
    }

    static String validateOpenId(String openId) {
        if (openId == null || !OPEN_ID.matcher(openId).matches()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "openId 格式非法");
        }
        return openId;
    }

    static String validateStatus(String status) {
        if (!AppUser.STATUS_ENABLED.equals(status) && !AppUser.STATUS_DISABLED.equals(status)) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "status 必须为 ENABLED 或 DISABLED");
        }
        return status;
    }

    static String normalizeStatusFilter(String statusValue) {
        String status = trimToNull(statusValue);
        if (status != null) {
            validateStatus(status);
        }
        return status;
    }

    static String normalizeKeyword(String keywordValue) {
        String keyword = trimToNull(keywordValue);
        if (keyword != null && keyword.length() > MAX_KEYWORD) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "keyword 长度不能超过 " + MAX_KEYWORD);
        }
        return keyword;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
