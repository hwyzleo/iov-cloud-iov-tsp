package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

/**
 * 远程车辆操作分期（IOV-TSP-DSN-CR-023 §7.12.12 范围收窄）。
 * <p>
 * P0 为冻结实施范围；P1（LOCK/UNLOCK/WINDOW_x）与 P2（CLIMATE_*）保留枚举与结构，
 * 参数细则统一标注「目标口径·待需求细化」（{@code TBD-P12}），能力目录条目默认不启用。
 *
 * @author hwyz_leo
 */
public enum RemoteOperationPhase {

    /**
     * 本期实现
     */
    P0,

    /**
     * 保留枚举与结构，参数待细化
     */
    P1,

    /**
     * 保留枚举与结构，参数待细化
     */
    P2
}
