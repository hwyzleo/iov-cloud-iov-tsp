package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;

import java.time.Instant;
import java.util.List;

/**
 * 车辆状态快照（IOV-TSP-DSN-CR-023 §3.4，{@code GET /vehicles/{vin}/status}）。
 * <p>
 * {@code isRealtime} <b>恒 false</b>：快照永远不是实时状态，新鲜度以 {@code expiresAt} /
 * {@code overallQuality} 表达（云端 TTL，默认 60s）。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class VehicleStateSnapshotVo {

    /**
     * 归一后 VIN
     */
    private String vin;

    /**
     * 全部字段 collectedAt 最大值；无任何字段为 null
     */
    private Instant snapshotAt;

    /**
     * 全部字段 collectedAt 最小值
     */
    private Instant oldestCollectedAt;

    /**
     * 派生聚合质量（FRESH/PARTIAL/STALE/UNKNOWN）
     */
    private VehicleSnapshotOverallQuality overallQuality;

    /**
     * 恒 false
     */
    private Boolean isRealtime;

    /**
     * 快照聚合版本 {@code v-<snapshotAt>-<8位哈希>}
     */
    private String snapshotVersion;

    /**
     * 连接状态（IOV-TSP-DSN-CR-027 D027-02：最近上报新鲜度派生，非实时 MQTT 会话状态）
     */
    private VehicleLinkStatus linkStatus;

    /**
     * 最近上报时刻（全部字段 receivedAt 最大值，无上报为 null）
     */
    private Instant lastReportedAt;

    /**
     * 能力目录
     */
    private RemoteCapabilityVo capabilities;

    /**
     * 字段列表
     */
    private List<VehicleStateFieldVo> fields;
}
