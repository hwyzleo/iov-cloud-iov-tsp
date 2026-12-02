package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 字段来源与排序秩（IOV-TSP-DSN-CR-023 §3.4 / §5.7 规则 7；IOV-TSP-DSN-CR-026 D026-10）。
 * <p>
 * 同 {@code collectedAt} 时按来源秩决胜：{@code REFRESH_RESULT(2) > VEHICLE_REPORT(1)}。
 * <p>
 * {@link #MPT_TEST} <b>仅存在于有效读视图</b>（CR-026 V23 测试覆盖）：秩恒 0，不参与车端写入
 * 决胜，SHALL NOT 进入车端上下行报文，SHALL NOT 由普通 RVO 快照写入路径落原始主表。
 *
 * @author hwyz_leo
 */
@Getter
@AllArgsConstructor
public enum VehicleFieldSource {

    /**
     * 车端周期/事件上报（不关联操作）
     */
    VEHICLE_REPORT(1),

    /**
     * 刷新操作结果携带的有效字段
     */
    REFRESH_RESULT(2),

    /**
     * MPT 测试覆盖（仅有效视图；不进入真实事实账本，秩 0 不参与决胜）
     */
    MPT_TEST(0);

    /**
     * 覆盖优先级（越大越优先）
     */
    private final int rank;
}
