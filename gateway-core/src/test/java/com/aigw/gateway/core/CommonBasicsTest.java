package com.aigw.gateway.core;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.error.ErrorInfo;
import com.aigw.gateway.core.json.JsonSupport;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CommonBasicsTest {

    @Test
    void errorCodesMatchRequirementTable() {
        assertThat(ErrorCode.values()).hasSize(30);
        assertThat(ErrorCode.BAD_REQUEST.code()).isEqualTo("40001");
        assertThat(ErrorCode.INTERNAL_ERROR.code()).isEqualTo("50003");
        assertThat(ErrorCode.TOOL_POOL_BUSY.code()).isEqualTo("50005");
        assertThat(ErrorCode.MODEL_ERROR.httpStatus()).isEqualTo(500);
        assertThat(ErrorCode.ADMIN_UNAUTHORIZED.code()).isEqualTo("40111");
        assertThat(ErrorCode.ADMIN_LOGIN_FAILED.code()).isEqualTo("40112");
        assertThat(ErrorCode.ADMIN_LOGIN_LOCKED.httpStatus()).isEqualTo(429);
        assertThat(ErrorCode.ADMIN_CSRF_INVALID.httpStatus()).isEqualTo(403);
        assertThat(ErrorCode.ADMIN_OLD_PASSWORD_WRONG.code()).isEqualTo("40115");
        assertThat(ErrorCode.ADMIN_USER_NOT_FOUND.code()).isEqualTo("40403");
        assertThat(ErrorCode.ADMIN_USER_EXISTS.httpStatus()).isEqualTo(409);
        assertThat(ErrorCode.ADMIN_LAST_ENABLED.code()).isEqualTo("40908");
        assertThat(ErrorCode.fromCode("40906")).isEqualTo(ErrorCode.TOOL_INVOKED_RETRY_FORBIDDEN);
    }

    @Test
    void apiExceptionAndErrorInfo() {
        ApiException ex = new ApiException(ErrorCode.CONVERSATION_NOT_FOUND);
        assertThat(ex.responseMessage()).isEqualTo("会话不存在或不属于当前用户");
        ErrorInfo info = ErrorInfo.from(ex);
        assertThat(info.code()).isEqualTo("40402");
        assertThat(info.httpStatus()).isEqualTo(404);

        assertThat(ErrorInfo.timeout().code()).isEqualTo("50003");
        assertThat(ErrorInfo.timeout().message()).isEqualTo("请求处理超时");
        assertThat(ErrorInfo.leaseLost().code()).isEqualTo("40902");
        assertThat(ErrorInfo.internal(new RuntimeException("secret detail")).message()).isEqualTo("系统内部错误");
    }

    @Test
    void jsonSupportUsesJackson3() {
        String json = JsonSupport.writeString(Map.of("code", "40001", "ok", true));
        JsonNode node = JsonSupport.readTree(json);
        assertThat(node.get("code").asString()).isEqualTo("40001");
        assertThat(node.get("ok").asBoolean()).isTrue();
        assertThat(JsonSupport.writeString(Map.of("n", 1))).isEqualTo("{\"n\":1}");
    }
}
