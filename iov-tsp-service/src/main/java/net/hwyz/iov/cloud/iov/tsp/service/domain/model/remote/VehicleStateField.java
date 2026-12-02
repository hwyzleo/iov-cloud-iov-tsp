package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;

import java.time.Instant;

/**
 * 车辆状态快照字段（当前值，逐字段存储，IOV-TSP-DSN-CR-023 §5.5）。
 * <p>
 * {@code value} 只存<b>云端受控表示</b>（枚举=字符串、温度=一位小数摄氏度）；
 * 车端内码与 0.1℃ 原值在写入前完成换算，禁止落在本字段。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VehicleStateField {

    /**
     * 主键
     */
    private Long id;

    /**
     * VIN
     */
    private String vin;

    /**
     * 字段码
     */
    private String fieldCode;

    /**
     * 受控表示值（规范化字符串）
     */
    private String value;

    /**
     * 值类型
     */
    private VehicleFieldValueType valueType;

    /**
     * 单位
     */
    private String unit;

    /**
     * 落库质量（仅 VALID/INVALID/UNSUPPORTED/UNKNOWN）
     */
    private VehicleFieldQuality quality;

    /**
     * 来源
     */
    private VehicleFieldSource source;

    /**
     * 车端采集时刻
     */
    private Instant collectedAt;

    /**
     * 云端接收时刻
     */
    private Instant receivedAt;

    /**
     * 车端来源内版本
     */
    private Long sourceVersion;

    /**
     * 本次写入使用的云端 TTL（秒）
     */
    private int cloudTtlSeconds;

    /**
     * 有效期截止（collectedAt + 云端 TTL）
     */
    private Instant expiresAt;

    /**
     * 写入后的快照聚合版本
     */
    private String snapshotVersion;

    /**
     * 原因码
     */
    private String reasonCode;

    /**
     * 乐观锁版本
     */
    private int rowVersion;

    /**
     * 展示质量（读侧派生：now > expiresAt → STALE）
     *
     * @param now 当前时刻
     * @return 展示用质量
     */
    public VehicleFieldQuality displayQuality(Instant now) {
        if (quality == VehicleFieldQuality.VALID && expiresAt != null && now.isAfter(expiresAt)) {
            return VehicleFieldQuality.STALE;
        }
        return quality;
    }
}
