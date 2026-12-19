package com.aigw.gateway.boot;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * 模块边界约束（详细设计 §2.1 / §3.1 / §3.2 / §12）：
 * <ul>
 *   <li>顶层家族切片无循环依赖；</li>
 *   <li>core（已吸收原 common）禁止 Web/JDBC/Spring AI；</li>
 *   <li>只有 model-springai 适配器允许依赖 Spring AI；</li>
 *   <li>chat-runtime 禁止依赖 Spring AI 与 chat-conversation 禁止反向依赖 chat-runtime；</li>
 *   <li>tool-api 保持零框架依赖；</li>
 *   <li>chat Web 依赖仅限 SseEmitter。</li>
 * </ul>
 * P0 骨架期部分家族子模块尚未加入类，使用 allowEmptyShould(true) 让规则随类加入自动生效。
 */
@AnalyzeClasses(packages = "com.aigw.gateway", importOptions = ImportOption.DoNotIncludeTests.class)
class ModuleArchitectureTest {

    @ArchTest
    static final ArchRule module_slices_are_free_of_cycles =
            slices().matching("com.aigw.gateway.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule core_has_no_web_jdbc_ai =
            noClasses().that().resideInAPackage("com.aigw.gateway.core..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework.web..", "jakarta.servlet..", "org.springframework.ai..",
                            "java.sql..", "javax.sql..", "com.github.benmanes.caffeine..");

    @ArchTest
    static final ArchRule auth_has_no_web_servlet_ai =
            noClasses().that().resideInAPackage("com.aigw.gateway.auth..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework.web..", "jakarta.servlet..", "org.springframework.ai..",
                            "java.sql..", "javax.sql..", "org.apache.catalina..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule tool_api_has_no_framework_dependencies =
            noClasses().that().resideInAPackage("com.aigw.gateway.tool.api..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework..", "tools.jackson..", "com.fasterxml.jackson..");

    @ArchTest
    static final ArchRule tool_runtime_has_no_web_jdbc_ai =
            noClasses().that().resideInAPackage("com.aigw.gateway.tool..")
                    .and().resideOutsideOfPackage("com.aigw.gateway.tool.api..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework.web..", "org.springframework.ai..", "java.sql..", "javax.sql..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule only_model_springai_uses_spring_ai =
            noClasses().that().resideOutsideOfPackage("com.aigw.gateway.model.springai..")
                    .should().dependOnClassesThat().resideInAPackage("org.springframework.ai..");

    @ArchTest
    static final ArchRule model_core_does_not_use_spring_ai_or_web =
            noClasses().that().resideInAPackage("com.aigw.gateway.model..")
                    .and().resideOutsideOfPackage("com.aigw.gateway.model.springai..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework.ai..", "org.springframework.web..", "java.sql..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule chat_runtime_does_not_depend_on_spring_ai_or_jdbc =
            noClasses().that().resideInAPackage("com.aigw.gateway.chat.runtime..")
                    .should().dependOnClassesThat().resideInAnyPackage(
                            "org.springframework.ai..", "com.aigw.gateway.model.springai..",
                            "java.sql..", "javax.sql..")
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule chat_conversation_does_not_depend_on_chat_runtime =
            noClasses().that().resideInAPackage("com.aigw.gateway.chat.conversation..")
                    .should().dependOnClassesThat().resideInAPackage("com.aigw.gateway.chat.runtime..")
                    .allowEmptyShould(true);

    /**
     * gateway-chat-runtime 只允许依赖 org.springframework.web 下的 SseEmitter 及其嵌套类型。
     */
    @ArchTest
    static final ArchRule chat_web_dependencies_limited_to_sse_emitter =
            classes().that().resideInAPackage("com.aigw.gateway.chat.runtime..")
                    .should(new ArchCondition<JavaClass>("only use SseEmitter from org.springframework.web") {
                        @Override
                        public void check(JavaClass item, ConditionEvents events) {
                            for (Dependency dependency : item.getDirectDependenciesFromSelf()) {
                                String target = dependency.getTargetClass().getName();
                                if (target.startsWith("org.springframework.web")
                                        && !target.startsWith("org.springframework.web.servlet.mvc.method.annotation.SseEmitter")) {
                                    events.add(SimpleConditionEvent.violated(dependency,
                                            item.getName() + " depends on disallowed web class " + target));
                                }
                            }
                        }
                    })
                    .allowEmptyShould(true);
}
