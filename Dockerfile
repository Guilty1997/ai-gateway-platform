# 运行镜像（详细设计 §3.1 / §15.1）：先执行 `mvn verify` 生成 gateway-boot/target/ai-gateway-platform.jar
FROM eclipse-temurin:21-jre

LABEL org.opencontainers.image.title="ai-gateway-platform" \
      org.opencontainers.image.description="AI 网关平台（业务端口 8080，管理端口 8081）"

RUN groupadd --system gateway \
    && useradd --system --gid gateway --no-create-home --home-dir /app gateway

WORKDIR /app

COPY --chown=gateway:gateway gateway-boot/target/ai-gateway-platform.jar /app/app.jar

USER gateway

# 8080 业务端口；8081 管理端口（仅 /actuator/health、/actuator/info、/actuator/prometheus 与 /admin/**）
EXPOSE 8080 8081

ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75.0 -Dfile.encoding=UTF-8"

# 必须通过环境变量注入：GATEWAY_MASTER_KEY、GATEWAY_DB_PASSWORD；
# 空库引导首个管理员可选配 GATEWAY_ADMIN_INITIAL_USER / GATEWAY_ADMIN_INITIAL_PASSWORD；
# 容器内若管理端口需被宿主机访问，还需 GATEWAY_IN_CONTAINER=true + --gateway.admin.bind-address=0.0.0.0
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
