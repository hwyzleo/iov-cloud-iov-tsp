package net.hwyz.iov.cloud.iov.tsp.service.application.dto.result;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteCapabilityVo;

import java.time.Instant;
import java.util.List;

/**
 * 共享快照读模型结果（IOV-TSP-DSN-CR-026 D026-04 §4.1 / D026-10 §12.4）。
 * <p>
 * 手机端与 MPT 共用本结果：{@code snapshotVersion/overallQuality} 必须同源相等，差异只在
 * Adapter 层的展示时区与权限/隐私投影。所有时刻为 UTC；本结果不含任何展示时区语义。
 * <p>
 * {@code testOverrideEnabled/testOverrideActive} 仅用于 MPT 元数据投影，不进入手机端 VO。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VehicleStateSnapshotResult {

    /**
     * 归一 VIN
     */
    private String vin;

    /**
     * 全部有效字段 collectedAt 最大值（UTC）
     */
    private Instant snapshotAt;

    /**
     * 全部有效字段 collectedAt 最小值（UTC）
     */
    private Instant oldestCollectedAt;

    /**
     * 派生聚合质量
     */
    private VehicleSnapshotOverallQuality overallQuality;

    /**
     * 恒 false
     */
    private Boolean isRealtime;

    /**
     * 快照聚合版本；有测试覆盖时为 {@code test-<16位摘要>}
     */
    private String snapshotVersion;

    /**
     * 连接状态（CR-027：最近上报新鲜度派生，非真实 MQTT 会话；不属于位置字段，不做隐私裁剪）
     */
    private VehicleLinkStatus linkStatus;

    /**
     * 最近上报时刻（UTC；全部字段 receivedAt 最大值，无上报为 null）
     */
    private Instant lastReportedAt;

    /**
     * 能力目录
     */
    private RemoteCapabilityVo capabilities;

    /**
     * 字段结果（确定性顺序）
     */
    private List<VehicleStateFieldResult> fields;

    /**
     * 全局测试覆盖开关
     */
    private Boolean testOverrideEnabled;

    /**
     * 本 VIN 当前是否合并了测试覆盖
     */
    private Boolean testOverrideActive;
}
