package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

/**
 * 连接状态派生策略（IOV-TSP-DSN-CR-027 D027-02，确定性、无 I/O）。
 * <p>
 * 语义为<b>最近上报新鲜度派生</b>（不是真实 MQTT 会话状态）：只使用本 VIN 真实快照字段的
 * {@code receivedAt} 最大值与配置窗口，不写库、不改 {@code snapshotVersion/overallQuality}，
 * 也不用于远控下发判定或唤醒。
 * <p>
 * 在测试覆盖开启时，调用方必须传入<b>原始</b>快照字段（不能含 V23 覆盖行），
 * 以免编辑时刻被误当成上报时刻。
 *
 * @author hwyz_leo
 */
public class VehicleLinkStatusPolicy {

    private final Duration linkOnlineWindow;

    public VehicleLinkStatusPolicy(Duration linkOnlineWindow) {
        this.linkOnlineWindow = linkOnlineWindow;
    }

    /**
     * 最近上报时刻（全部字段 receivedAt 最大值）
     *
     * @param fields 真实快照字段
     * @return 最大值；无字段/全为空 → empty
     */
    public Optional<Instant> lastReportedAt(Collection<VehicleStateField> fields) {
        if (fields == null) {
            return Optional.empty();
        }
        return fields.stream().map(VehicleStateField::getReceivedAt).filter(Objects::nonNull)
                .max(Comparator.naturalOrder());
    }

    /**
     * 连接状态派生
     *
     * @param lastReportedAt 最近上报时刻（可空）
     * @param now            服务端当前时刻
     * @return 连接状态
     */
    public VehicleLinkStatus linkStatus(Instant lastReportedAt, Instant now) {
        if (lastReportedAt == null || now == null) {
            return VehicleLinkStatus.UNKNOWN;
        }
        // 边界相等仍视为 ONLINE（避免阈值抖动）
        Instant threshold = now.minus(linkOnlineWindow);
        return lastReportedAt.isBefore(threshold) ? VehicleLinkStatus.LIKELY_OFFLINE : VehicleLinkStatus.ONLINE;
    }
}
