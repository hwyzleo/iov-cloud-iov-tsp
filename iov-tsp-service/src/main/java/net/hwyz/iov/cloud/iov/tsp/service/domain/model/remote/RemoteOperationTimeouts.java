package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import java.time.Duration;

/**
 * 超时矩阵（IOV-TSP-DSN-CR-023 §3.8，默认值可配，与快照 TTL 无关）。
 *
 * @param dispatchTimeout 技术投递接管超时（起点 accepted_at）
 * @param resultTimeout   车端结果超时（起点 dispatched_at）
 * @param wakeWaitTimeout 唤醒等待超时（起点 wake_requested_at，且 ≤ operation.ttl）
 * @param operationTtl    操作硬过期（起点 accepted_at）
 * @author hwyz_leo
 */
public record RemoteOperationTimeouts(Duration dispatchTimeout, Duration resultTimeout, Duration wakeWaitTimeout,
                                      Duration operationTtl) {
}
