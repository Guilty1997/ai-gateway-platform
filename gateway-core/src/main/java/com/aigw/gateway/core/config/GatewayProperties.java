package com.aigw.gateway.core.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 网关全部配置项（{@code gateway.*}），默认值与 {@code application.yml} 保持一致。
 * 启动校验由 {@link PropertyValidator} 统一执行。
 */
@ConfigurationProperties(prefix = "gateway")
public class GatewayProperties {

    private Admin admin = new Admin();
    private Crypto crypto = new Crypto();
    private Security security = new Security();
    private Chat chat = new Chat();
    private Model model = new Model();
    private Tool tool = new Tool();
    private RateLimit rateLimit = new RateLimit();
    private Sso sso = new Sso();
    private Retention retention = new Retention();
    private AdminAudit adminAudit = new AdminAudit();

    public Admin getAdmin() { return admin; }
    public void setAdmin(Admin admin) { this.admin = admin; }
    public Crypto getCrypto() { return crypto; }
    public void setCrypto(Crypto crypto) { this.crypto = crypto; }
    public Security getSecurity() { return security; }
    public void setSecurity(Security security) { this.security = security; }
    public Chat getChat() { return chat; }
    public void setChat(Chat chat) { this.chat = chat; }
    public Model getModel() { return model; }
    public void setModel(Model model) { this.model = model; }
    public Tool getTool() { return tool; }
    public void setTool(Tool tool) { this.tool = tool; }
    public RateLimit getRateLimit() { return rateLimit; }
    public void setRateLimit(RateLimit rateLimit) { this.rateLimit = rateLimit; }
    public Sso getSso() { return sso; }
    public void setSso(Sso sso) { this.sso = sso; }
    public Retention getRetention() { return retention; }
    public void setRetention(Retention retention) { this.retention = retention; }
    public AdminAudit getAdminAudit() { return adminAudit; }
    public void setAdminAudit(AdminAudit adminAudit) { this.adminAudit = adminAudit; }

    public static class Admin {
        private int port = 8081;
        private String bindAddress = "127.0.0.1";
        private String initialUser = "";
        private String initialPassword = "";

        public int getPort() { return port; }
        public void setPort(int port) { this.port = port; }
        public String getBindAddress() { return bindAddress; }
        public void setBindAddress(String bindAddress) { this.bindAddress = bindAddress; }
        public String getInitialUser() { return initialUser; }
        public void setInitialUser(String initialUser) { this.initialUser = initialUser; }
        public String getInitialPassword() { return initialPassword; }
        public void setInitialPassword(String initialPassword) { this.initialPassword = initialPassword; }
    }

    public static class Crypto {
        private String masterKey = "";

        public String getMasterKey() { return masterKey; }
        public void setMasterKey(String masterKey) { this.masterKey = masterKey; }
    }

    public static class Security {
        private List<String> trustedProxies = new ArrayList<>();
        private int timestampFutureSkewSeconds = 30;
        private int timestampPastSkewSeconds = 300;
        private int nonceTtlSeconds = 360;
        private int nonceCapacity = 200_000;

        public List<String> getTrustedProxies() { return trustedProxies; }
        public void setTrustedProxies(List<String> trustedProxies) { this.trustedProxies = trustedProxies; }
        public int getTimestampFutureSkewSeconds() { return timestampFutureSkewSeconds; }
        public void setTimestampFutureSkewSeconds(int v) { this.timestampFutureSkewSeconds = v; }
        public int getTimestampPastSkewSeconds() { return timestampPastSkewSeconds; }
        public void setTimestampPastSkewSeconds(int v) { this.timestampPastSkewSeconds = v; }
        public int getNonceTtlSeconds() { return nonceTtlSeconds; }
        public void setNonceTtlSeconds(int nonceTtlSeconds) { this.nonceTtlSeconds = nonceTtlSeconds; }
        public int getNonceCapacity() { return nonceCapacity; }
        public void setNonceCapacity(int nonceCapacity) { this.nonceCapacity = nonceCapacity; }
    }

    public static class Chat {
        private long totalTimeoutMs = 120_000;
        private long heartbeatIntervalMs = 15_000;
        private int sseQueueCapacity = 1024;
        private long sseQueueBytes = 8_388_608L;
        private int leaseSeconds = 150;
        private int idempotencyTtlHours = 24;
        private String requestIdPattern = "^[A-Za-z0-9_.-]{8,64}$";

        public long getTotalTimeoutMs() { return totalTimeoutMs; }
        public void setTotalTimeoutMs(long totalTimeoutMs) { this.totalTimeoutMs = totalTimeoutMs; }
        public long getHeartbeatIntervalMs() { return heartbeatIntervalMs; }
        public void setHeartbeatIntervalMs(long heartbeatIntervalMs) { this.heartbeatIntervalMs = heartbeatIntervalMs; }
        public int getSseQueueCapacity() { return sseQueueCapacity; }
        public void setSseQueueCapacity(int sseQueueCapacity) { this.sseQueueCapacity = sseQueueCapacity; }
        public long getSseQueueBytes() { return sseQueueBytes; }
        public void setSseQueueBytes(long sseQueueBytes) { this.sseQueueBytes = sseQueueBytes; }
        public int getLeaseSeconds() { return leaseSeconds; }
        public void setLeaseSeconds(int leaseSeconds) { this.leaseSeconds = leaseSeconds; }
        public int getIdempotencyTtlHours() { return idempotencyTtlHours; }
        public void setIdempotencyTtlHours(int idempotencyTtlHours) { this.idempotencyTtlHours = idempotencyTtlHours; }
        public String getRequestIdPattern() { return requestIdPattern; }
        public void setRequestIdPattern(String requestIdPattern) { this.requestIdPattern = requestIdPattern; }
    }

    public static class Model {
        private int budgetMarginPercent = 5;
        private int retryMaxAttempts = 2;
        private long retryBackoffMs = 200;
        private long defaultTimeoutMs = 60_000;
        private long defaultConnectTimeoutMs = 5_000;
        private long retiredForceCloseGraceMs = 30_000;

        public int getBudgetMarginPercent() { return budgetMarginPercent; }
        public void setBudgetMarginPercent(int v) { this.budgetMarginPercent = v; }
        public int getRetryMaxAttempts() { return retryMaxAttempts; }
        public void setRetryMaxAttempts(int v) { this.retryMaxAttempts = v; }
        public long getRetryBackoffMs() { return retryBackoffMs; }
        public void setRetryBackoffMs(long v) { this.retryBackoffMs = v; }
        public long getDefaultTimeoutMs() { return defaultTimeoutMs; }
        public void setDefaultTimeoutMs(long v) { this.defaultTimeoutMs = v; }
        public long getDefaultConnectTimeoutMs() { return defaultConnectTimeoutMs; }
        public void setDefaultConnectTimeoutMs(long v) { this.defaultConnectTimeoutMs = v; }
        public long getRetiredForceCloseGraceMs() { return retiredForceCloseGraceMs; }
        public void setRetiredForceCloseGraceMs(long v) { this.retiredForceCloseGraceMs = v; }
    }

    public static class Tool {
        private int corePoolSize = 8;
        private int maxPoolSize = 32;
        private int queueCapacity = 64;
        private long timeoutMs = 10_000;
        private int maxResultBytes = 1_048_576;
        private int maxFillChars = 32_000;

        public int getCorePoolSize() { return corePoolSize; }
        public void setCorePoolSize(int v) { this.corePoolSize = v; }
        public int getMaxPoolSize() { return maxPoolSize; }
        public void setMaxPoolSize(int v) { this.maxPoolSize = v; }
        public int getQueueCapacity() { return queueCapacity; }
        public void setQueueCapacity(int v) { this.queueCapacity = v; }
        public long getTimeoutMs() { return timeoutMs; }
        public void setTimeoutMs(long v) { this.timeoutMs = v; }
        public int getMaxResultBytes() { return maxResultBytes; }
        public void setMaxResultBytes(int v) { this.maxResultBytes = v; }
        public int getMaxFillChars() { return maxFillChars; }
        public void setMaxFillChars(int v) { this.maxFillChars = v; }
    }

    public static class RateLimit {
        private int unauthIpQps = 20;
        private int appQps = 10;
        private int globalSseConcurrency = 200;
        private int adminQps = 20;
        private int loginFailMax = 5;
        private int loginLockMinutes = 15;
        private int authFailLogSamplePerSecond = 5;

        public int getUnauthIpQps() { return unauthIpQps; }
        public void setUnauthIpQps(int v) { this.unauthIpQps = v; }
        public int getAppQps() { return appQps; }
        public void setAppQps(int v) { this.appQps = v; }
        public int getGlobalSseConcurrency() { return globalSseConcurrency; }
        public void setGlobalSseConcurrency(int v) { this.globalSseConcurrency = v; }
        public int getAdminQps() { return adminQps; }
        public void setAdminQps(int v) { this.adminQps = v; }
        public int getLoginFailMax() { return loginFailMax; }
        public void setLoginFailMax(int v) { this.loginFailMax = v; }
        public int getLoginLockMinutes() { return loginLockMinutes; }
        public void setLoginLockMinutes(int v) { this.loginLockMinutes = v; }
        public int getAuthFailLogSamplePerSecond() { return authFailLogSamplePerSecond; }
        public void setAuthFailLogSamplePerSecond(int v) { this.authFailLogSamplePerSecond = v; }
    }

    public static class Sso {
        private int ticketTtlSeconds = 300;
        private String statePattern = "^[A-Za-z0-9_.~-]{1,128}$";

        public int getTicketTtlSeconds() { return ticketTtlSeconds; }
        public void setTicketTtlSeconds(int v) { this.ticketTtlSeconds = v; }
        public String getStatePattern() { return statePattern; }
        public void setStatePattern(String statePattern) { this.statePattern = statePattern; }
    }

    public static class Retention {
        private int messageDays = 180;
        private int invokeLogDays = 90;
        private int adminAuditDays = 180;
        private int conversationNoMessageIdleDays = 30;
        private int conversationWithMessageIdleDays = 180;

        public int getMessageDays() { return messageDays; }
        public void setMessageDays(int v) { this.messageDays = v; }
        public int getInvokeLogDays() { return invokeLogDays; }
        public void setInvokeLogDays(int v) { this.invokeLogDays = v; }
        public int getAdminAuditDays() { return adminAuditDays; }
        public void setAdminAuditDays(int v) { this.adminAuditDays = v; }
        public int getConversationNoMessageIdleDays() { return conversationNoMessageIdleDays; }
        public void setConversationNoMessageIdleDays(int v) { this.conversationNoMessageIdleDays = v; }
        public int getConversationWithMessageIdleDays() { return conversationWithMessageIdleDays; }
        public void setConversationWithMessageIdleDays(int v) { this.conversationWithMessageIdleDays = v; }
    }

    public static class AdminAudit {
        private boolean enabled = true;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }
}
