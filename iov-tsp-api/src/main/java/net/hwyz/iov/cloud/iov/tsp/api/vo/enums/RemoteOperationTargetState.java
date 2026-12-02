package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

/**
 * 逐目标结果状态（IOV-TSP-DSN-CR-023 §5.4）。
 *
 * @author hwyz_leo
 */
public enum RemoteOperationTargetState {

    /**
     * 待执行
     */
    PENDING,

    /**
     * 成功
     */
    SUCCEEDED,

    /**
     * 失败
     */
    FAILED,

    /**
     * 未知（车端未给出该目标结论）
     */
    UNKNOWN
}
