package com.aigw.gateway.core.error;

/**
 * 对外错误码（冻结契约：只追加不修改已发布编码）。
 * {@code code} 为字符串形式，避免前端数字精度问题。
 */
public enum ErrorCode {

    BAD_REQUEST("40001", 400, "请求参数错误"),
    APP_UNAUTHORIZED("40101", 401, "应用不存在或已禁用"),
    SIGNATURE_INVALID("40102", 401, "签名错误"),
    TIMESTAMP_OUT_OF_WINDOW("40103", 401, "时间戳超出允许窗口"),
    NONCE_REPLAYED("40104", 401, "nonce 重复"),
    ADMIN_UNAUTHORIZED("40111", 401, "未登录或会话已失效"),
    ADMIN_LOGIN_FAILED("40112", 401, "用户名或密码错误"),
    ADMIN_LOGIN_LOCKED("40113", 429, "登录失败次数过多，请稍后再试"),
    ADMIN_CSRF_INVALID("40114", 403, "CSRF 校验失败"),
    ADMIN_OLD_PASSWORD_WRONG("40115", 401, "原密码错误"),
    IP_NOT_ALLOWED("40301", 403, "IP 不在白名单"),
    AGENT_FORBIDDEN("40302", 403, "无权限调用该 Agent"),
    AGENT_NOT_FOUND("40401", 404, "Agent 不存在或已禁用"),
    CONVERSATION_NOT_FOUND("40402", 404, "会话不存在或不属于当前用户"),
    ADMIN_USER_NOT_FOUND("40403", 404, "平台用户不存在"),
    STREAM_NOT_REPLAYABLE("40901", 409, "请求重复：流式请求已完成，不可重放"),
    REQUEST_IN_PROGRESS("40902", 409, "请求正在处理中"),
    IDEMPOTENCY_CONFLICT("40903", 409, "requestId 冲突：请求内容或用户与首次不一致"),
    CONVERSATION_BUSY("40904", 409, "会话正在处理中"),
    RESOURCE_IN_USE("40905", 409, "资源被引用，无法删除"),
    TOOL_INVOKED_RETRY_FORBIDDEN("40906", 409, "请求失败前已执行工具，不允许同 requestId 重试"),
    ADMIN_USER_EXISTS("40907", 409, "管理员账号已存在"),
    ADMIN_LAST_ENABLED("40908", 409, "不能禁用最后一个启用的管理员"),
    PAYLOAD_TOO_LARGE("41301", 413, "请求体过大"),
    UNSUPPORTED_ENCODING("41501", 415, "不支持的 Content-Encoding"),
    RATE_LIMITED("42901", 429, "超出配额或限流"),
    MODEL_ERROR("50001", 500, "模型调用失败"),
    INTERNAL_ERROR("50003", 500, "系统内部错误"),
    MAX_TOOL_ROUNDS("50004", 500, "超过最大工具调用轮次"),
    TOOL_POOL_BUSY("50005", 500, "工具线程池繁忙，拒绝执行");

    private final String code;
    private final int httpStatus;
    private final String defaultMessage;

    ErrorCode(String code, int httpStatus, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public String code() {
        return code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String defaultMessage() {
        return defaultMessage;
    }

    public static ErrorCode fromCode(String code) {
        for (ErrorCode value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        throw new IllegalArgumentException("unknown error code: " + code);
    }
}
