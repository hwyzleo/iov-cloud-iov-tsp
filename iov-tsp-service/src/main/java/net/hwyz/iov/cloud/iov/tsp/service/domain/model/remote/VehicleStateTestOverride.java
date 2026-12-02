package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;

import java.time.Instant;

/**
 * 车辆状态测试覆盖行（IOV-TSP-DSN-CR-026 D026-10 §12.3，表 {@code tb_vehicle_state_test_override}）。
 * <p>
 * <b>只保存当前测试覆盖，不声称是车端事实账本</b>：本行只参与应用层「有效读视图」合并，
 * 不改写 V22 原始快照主表/日志，也不参与 {@code FieldValueCodec} 的车端 wire encode。
 * <p>
 * {@code value} 存直接校验后的<b>受控表示</b>（非车端缩放整数）；{@code cloudTtlSeconds} 固定本次
 * 编辑时的配置值，读取据此计算 {@code expiresAt}，避免后续 TTL 配置变化无法解释旧覆盖。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VehicleStateTestOverride {

    /**
     * 主键
     */
    private Long id;

    /**
     * VIN（归一后大写）
     */
    private String vin;

    /**
     * P0 字段目录码
     */
    private String fieldCode;

    /**
     * 测试覆盖值（云端受控表示）
     */
    private String value;

    /**
     * 覆盖质量（VALID/INVALID/UNSUPPORTED/UNKNOWN；不含 STALE）
     */
    private VehicleFieldQuality quality;

    /**
     * 模拟采集时刻（UTC，仅测试语义）
     */
    private Instant collectedAt;

    /**
     * 测试覆盖写入/修改时刻（UTC）
     */
    private Instant receivedAt;

    /**
     * 本次覆盖采用的云端 TTL 秒数
     */
    private int cloudTtlSeconds;

    /**
     * 乐观锁版本
     */
    private int rowVersion;
}
