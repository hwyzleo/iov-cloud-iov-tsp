package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

/**
 * 事实账本事件类型（IOV-TSP-DSN-CR-023 §5.3）。
 *
 * @author hwyz_leo
 */
public enum RemoteOperationEventType {

    /**
     * 受理
     */
    ACCEPTED,

    /**
     * 技术投递事实
     */
    DISPATCH_FACT,

    /**
     * 车端 Ack
     */
    TBOX_ACK,

    /**
     * 车端进度（可选能力）
     */
    PROGRESS,

    /**
     * 车端结果
     */
    RESULT,

    /**
     * 超时结算
     */
    TIMEOUT,

    /**
     * 唤醒请求
     */
    WAKE_REQUESTED,

    /**
     * 唤醒通道受理
     */
    WAKE_ACCEPTED,

    /**
     * 可信会话恢复观测
     */
    SESSION_RESTORED,

    /**
     * 唤醒等待超时
     */
    WAKE_TIMEOUT,

    /**
     * 车况上报（不关联操作）
     */
    STATE_REPORT,

    /**
     * 迟到结果（不改写 state）
     */
    LATE_RESULT,

    /**
     * 结果触达（UMR 投递尝试，v0.10 新增；失败记 applied=0，不重试）
     */
    RESULT_PUSH
}
