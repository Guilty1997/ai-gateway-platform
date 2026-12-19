package com.aigw.gateway.core.spi;

/** 会话级互斥锁端口（首版进程内；多实例前换 Redis 实现）。 */
public interface ConversationLockRegistryPort {

    /** 尝试获取会话锁；已被占用返回 null。 */
    LockHandle tryLock(long conversationPk);

    interface LockHandle extends AutoCloseable {
        @Override
        void close();
    }
}
