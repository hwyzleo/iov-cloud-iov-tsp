package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality.FieldReasonCode;

/**
 * 快照写入历史 {@code ignore_reason}（IOV-TSP-DSN-CR-023 §5.6）。
 * <p>
 * 历史表使用大写枚举名快照，便于长期追溯；其中 {@link #DUPLICATE} 不影响读侧原因码
 * （既有值保持不变，读侧仍按原值/原原因码展示），故其 {@code fieldReasonCode} 为 null。
 *
 * @author hwyz_leo
 */
public enum VehicleStateSnapshotLogIgnoreReason {

    /**
     * 乱序（候选 collectedAt 早于既有值）
     */
    OUT_OF_ORDER(FieldReasonCode.OUT_OF_ORDER),

    /**
     * 重复（同 collectedAt 且来源秩不更高；不刷新 expiresAt）
     */
    DUPLICATE(null),

    /**
     * 时钟偏移（collectedAt 超前 now 超过容差）
     */
    TIME_SKEW(FieldReasonCode.TIME_SKEW),

    /**
     * 采集时刻缺失
     */
    MISSING_COLLECTED_AT(FieldReasonCode.MISSING_COLLECTED_AT),

    /**
     * 候选非 VALID 不得覆盖既有 VALID
     */
    INVALID_NOT_OVERWRITE(FieldReasonCode.INVALID),

    /**
     * 字典外字段（不建行）
     */
    NOT_SUPPORTED(FieldReasonCode.NOT_SUPPORTED);

    private final FieldReasonCode fieldReasonCode;

    VehicleStateSnapshotLogIgnoreReason(FieldReasonCode fieldReasonCode) {
        this.fieldReasonCode = fieldReasonCode;
    }

    /**
     * 对应对外字段原因码（可能为 null）
     *
     * @return 字段原因码
     */
    public FieldReasonCode fieldReasonCode() {
        return fieldReasonCode;
    }
}
