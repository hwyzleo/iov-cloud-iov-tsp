package net.hwyz.iov.cloud.iov.tsp.api.vo.mpt;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteCapabilityVo;

import java.time.LocalDateTime;
import java.util.List;

/**
 * MPT 车辆状态快照（IOV-TSP-DSN-CR-026 D026-04 / D026-10）。
 * <p>
 * 与手机端快照<b>同源</b>（同一应用层读模型与同一质量算法）：{@code snapshotVersion/overallQuality}
 * 必须与 mobile 相等，差异只在展示时区与隐私/权限投影。
 * <p>
 * 时间字段一律为生效展示时区的<b>无偏移墙钟</b>，不追加 {@code Z}；内部事实仍为 UTC。
 * {@code isRealtime} 恒 false（查询不唤醒车辆）。
 * <p>
 * {@code testOverrideEnabled} 为全局测试覆盖开关；{@code testOverrideActive} 表示本 VIN 当前
 * 有效视图是否合并了测试覆盖。两者<b>仅</b>出现在 MPT VO，不加入手机端 VO。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MptVehicleStateSnapshotVo {

    /**
     * 归一后 VIN
     */
    private String vin;

    /**
     * 全部有效字段 collectedAt 最大值（展示墙钟）；无字段为 null
     */
    private LocalDateTime snapshotAt;

    /**
     * 全部有效字段 collectedAt 最小值（展示墙钟）；无字段为 null
     */
    private LocalDateTime oldestCollectedAt;

    /**
     * 派生聚合质量（FRESH/PARTIAL/STALE/UNKNOWN）
     */
    private VehicleSnapshotOverallQuality overallQuality;

    /**
     * 恒 false
     */
    private Boolean isRealtime;

    /**
     * 快照聚合版本；有测试覆盖时形如 {@code test-<16位摘要>}
     */
    private String snapshotVersion;

    /**
     * 连接状态（IOV-TSP-DSN-CR-027 D027-02：最近上报新鲜度派生，非实时 MQTT 会话状态）
     */
    private VehicleLinkStatus linkStatus;

    /**
     * 最近上报时刻（生效展示时区墙钟）
     */
    private LocalDateTime lastReportedAt;

    /**
     * 能力目录
     */
    private RemoteCapabilityVo capabilities;

    /**
     * 字段列表
     */
    private List<MptVehicleStateFieldVo> fields;

    /**
     * 全局测试覆盖开关（tsp.remote-operation.snapshot.test-override-enabled）
     */
    private Boolean testOverrideEnabled;

    /**
     * 本 VIN 当前有效视图是否合并了测试覆盖
     */
    private Boolean testOverrideActive;
}
