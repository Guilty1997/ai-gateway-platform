package com.aigw.gateway.tool.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 工具方法参数说明；未标注时使用参数名（编译开启 {@code -parameters}）。
 */
@Documented
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface AiToolParam {

    /** 参数名；为空时使用 Java 参数名。 */
    String name() default "";

    /** 参数说明。 */
    String description() default "";

    /** 是否必填。 */
    boolean required() default true;
}
