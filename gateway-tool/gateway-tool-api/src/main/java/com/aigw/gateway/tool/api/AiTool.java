package com.aigw.gateway.tool.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 将 Spring Bean 的 public 方法暴露为模型可调用的工具。
 * 业务工具只需依赖 {@code gateway-tool-api}。
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AiTool {

    /** 工具名；为空时使用方法名。 */
    String name() default "";

    /** 工具说明（供模型理解用途）。 */
    String description() default "";
}
