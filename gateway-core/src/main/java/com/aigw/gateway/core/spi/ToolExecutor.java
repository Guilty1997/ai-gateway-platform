package com.aigw.gateway.core.spi;

import com.aigw.gateway.core.model.ToolInvocation;
import com.aigw.gateway.core.model.ToolResult;
import com.aigw.gateway.tool.api.ToolContext;

/** 工具执行端口（实现位于 gateway-tool.exec.DefaultToolExecutor）。 */
public interface ToolExecutor {

    /** 不抛出业务异常；结果含 status（错误/超时作为 tool 结果回填）。 */
    ToolResult execute(ToolInvocation inv, ToolContext ctx, CancelToken cancelToken);
}
