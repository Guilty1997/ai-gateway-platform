package com.aigw.gateway.core.spi;

/** 取消原因：首次原因生效（CLIENT_CLOSED / TIMEOUT），后续 cancel 不覆盖。 */
public enum CancelReason {
    CLIENT_CLOSED,
    TIMEOUT
}
