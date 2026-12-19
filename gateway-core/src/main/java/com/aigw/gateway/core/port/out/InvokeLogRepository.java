package com.aigw.gateway.core.port.out;

import com.aigw.gateway.core.model.InvokeLogEntry;

/** invoke_log 仓储端口（执行阶段终态写入；实现见 gateway-infra.jdbc）。 */
public interface InvokeLogRepository {

    /** 写入一条调用日志（最小闭环只需 SUCCESS/FAILED 两态）。 */
    void insert(InvokeLogEntry entry);
}
