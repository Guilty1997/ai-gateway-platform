package com.aigw.gateway.core.port;

/** EXT-01 业务用户指标的端口；具体 Micrometer 实现在 gateway-boot。 */
public interface AppUserMetrics {

    /** 无操作实现，供单元测试与未装配指标的调用方使用。 */
    AppUserMetrics NO_OP = new AppUserMetrics() {
        @Override
        public void admissionRejected(String appId, String reason) {
        }

        @Override
        public void passthrough(String appId) {
        }

        @Override
        public void syncRequest(String appId, String result) {
        }

        @Override
        public void syncUsers(String appId, int count) {
        }
    };

    void admissionRejected(String appId, String reason);

    void passthrough(String appId);

    void syncRequest(String appId, String result);

    void syncUsers(String appId, int count);
}
