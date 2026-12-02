package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

/**
 * 事件未应用原因（IOV-TSP-DSN-CR-023 §5.3 {@code ignore_reason}）。
 * <p>
 * {@code applied=0} 是<b>一等事实</b>（Ack{DUPLICATE}、Progress{VALIDATING|DISPATCHING}、
 * 契约违背、唤醒门观测等均落此类），不得丢弃。
 *
 * @author hwyz_leo
 */
public enum RemoteOperationIgnoreReason {

    /**
     * 当前状态不可到达目标状态（迁移表未允许）
     */
    STATE_NOT_ADVANCEABLE,

    /**
     * 重复事实（车端判定重复/同值同时间）
     */
    DUPLICATE,

    /**
     * 乱序（事实时刻早于已记录事实）
     */
    OUT_OF_ORDER,

    /**
     * 时钟偏移（事实时刻超前云端 now 超过容差）
     */
    TIME_SKEW,

    /**
     * 终态保护（迟到事实只写 late_result_*）
     */
    TERMINAL_PROTECTED,

    /**
     * 契约违背（payload 携带保留字段/结构非法/车端上报 STALE）
     */
    CONTRACT_VIOLATION,

    /**
     * 唤醒门/会话恢复阶段的观测事实（只记账，不推进任何业务态）
     */
    WAKE_GATE_OBSERVED
}
