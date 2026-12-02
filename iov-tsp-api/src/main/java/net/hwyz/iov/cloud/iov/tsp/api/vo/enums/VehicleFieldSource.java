package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 字段来源与排序秩（IOV-TSP-DSN-CR-023 §3.4 / §5.7 规则 7）。
 * <p>
 * 同 {@code collectedAt} 时按来源秩决胜：{@code REFRESH_RESULT(2) > VEHICLE_REPORT(1)}。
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
    REFRESH_RESULT(2);

    /**
     * 覆盖优先级（越大越优先）
     */
    private final int rank;
}
