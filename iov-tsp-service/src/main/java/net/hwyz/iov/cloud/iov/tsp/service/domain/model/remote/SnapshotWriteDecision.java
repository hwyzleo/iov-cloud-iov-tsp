package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality.FieldReasonCode;

/**
 * 快照写入判定（§5.7 九条规则的确定性结果）。
 *
 * @param applied         是否覆盖主表
 * @param ignoreReason    历史表 {@code ignore_reason}（applied=false 时非空）
 * @param fieldReasonCode 对外字段原因码（可为空，如 DUPLICATE 不改变读侧原因码）
 * @author hwyz_leo
 */
public record SnapshotWriteDecision(boolean applied, String ignoreReason, FieldReasonCode fieldReasonCode) {

    /**
     * 允许覆盖
     *
     * @return 判定
     */
    public static SnapshotWriteDecision allowed() {
        return new SnapshotWriteDecision(true, null, null);
    }

    /**
     * 丢弃
     *
     * @param reason 丢弃原因
     * @return 判定
     */
    public static SnapshotWriteDecision discarded(VehicleStateSnapshotLogIgnoreReason reason) {
        return new SnapshotWriteDecision(false, reason.name(), reason.fieldReasonCode());
    }
}
