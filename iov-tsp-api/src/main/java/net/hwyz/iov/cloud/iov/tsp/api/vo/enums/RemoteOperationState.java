package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.EnumSet;
import java.util.Set;

/**
 * 远程操作九态（IOV-TSP-DSN-CR-023 §3.6 / §7.12.3）。
 * <p>
 * 状态只能由 {@code RemoteOperationStateMachine} 按允许迁移表推进；四个终态受保护，
 * 迟到事实只写 {@code late_result_*}，不改写 {@code state}。
 *
 * @author hwyz_leo
 */
@Getter
@AllArgsConstructor
public enum RemoteOperationState {

    /**
     * 已受理（落库即此态）
     */
    CREATED(false),

    /**
     * 等待车端可信会话（唤醒等待中）
     */
    WAITING_CONNECTION(false),

    /**
     * 已由网关技术接管下发
     */
    DISPATCHED(false),

    /**
     * 车端已回执
     */
    ACKNOWLEDGED(false),

    /**
     * 车端执行中
     */
    EXECUTING(false),

    /**
     * 全部成功
     */
    SUCCEEDED(true),

    /**
     * 部分成功（仅由 Result.outcome=PARTIAL 表达）
     */
    PARTIAL(true),

    /**
     * 明确失败
     */
    FAILED(true),

    /**
     * 超时（结果未知）
     */
    TIMED_OUT(true);

    /**
     * 是否终态
     */
    private final boolean terminal;

    /**
     * 进行中集合（同 VIN 互斥判据，与 §5.2 生成列 {@code active_vin_key} 保持一致）
     */
    public static final Set<RemoteOperationState> IN_FLIGHT = EnumSet.of(CREATED, WAITING_CONNECTION,
            DISPATCHED, ACKNOWLEDGED, EXECUTING);

    /**
     * 终态集合
     */
    public static final Set<RemoteOperationState> TERMINAL = EnumSet.of(SUCCEEDED, PARTIAL, FAILED, TIMED_OUT);

    /**
     * 是否进行中（参与同 VIN 互斥）
     *
     * @return true 表示进行中
     */
    public boolean inFlight() {
        return IN_FLIGHT.contains(this);
    }
}
