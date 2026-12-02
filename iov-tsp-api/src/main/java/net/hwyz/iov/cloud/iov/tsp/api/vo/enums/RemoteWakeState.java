package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

/**
 * 唤醒状态（IOV-TSP-DSN-CR-023 §3.6）。
 * <p>
 * 只有 {@link #SESSION_RESTORED} 表示可信会话恢复（仅由 {@code GET /v1/vehicles/{vin}/status}
 * 轮询或后续 CR 启用的会话恢复事实判定）；{@link #ACCEPTED} 仅表示通道受理。
 *
 * @author hwyz_leo
 */
public enum RemoteWakeState {

    /**
     * 无需唤醒（车辆在线或唤醒未启用且直接判定不可唤醒）
     */
    NOT_REQUIRED,

    /**
     * 已发起唤醒请求
     */
    REQUESTED,

    /**
     * 唤醒通道受理（不表示已上线/可执行）
     */
    ACCEPTED,

    /**
     * 唤醒通道拒绝
     */
    REJECTED,

    /**
     * 唤醒等待超时（确认未下发）
     */
    TIMED_OUT,

    /**
     * 可信会话恢复
     */
    SESSION_RESTORED
}
