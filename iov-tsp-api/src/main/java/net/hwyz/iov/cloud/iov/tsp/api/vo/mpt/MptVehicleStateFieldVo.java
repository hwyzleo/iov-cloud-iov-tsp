package net.hwyz.iov.cloud.iov.tsp.api.vo.mpt;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;

import java.time.LocalDateTime;

/**
 * MPT 车辆状态快照字段（IOV-TSP-DSN-CR-026 D026-04 / D026-10）。
 * <p>
 * 时间字段为<b>生效展示时区的无偏移墙钟</b>（{@link LocalDateTime}）；绝对时刻（UTC）与 ISO-8601
 * {@code Z} 语义只属于手机端 VO，本 VO 不复用其序列化方案，避免同一字段出现两种时间解释。
 * <p>
 * {@code source=MPT_TEST} 表示该字段来自启用中的测试覆盖，<b>不代表</b>真实车端事实。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MptVehicleStateFieldVo {

    /**
     * 字段目录码
     */
    private String fieldCode;

    /**
     * 值（受控表示；无有效值/隐私裁剪为 null）
     */
    private Object value;

    /**
     * 值类型
     */
    private VehicleFieldValueType valueType;

    /**
     * 单位（可空）
     */
    private String unit;

    /**
     * VALID/INVALID/UNSUPPORTED/UNKNOWN；STALE 为读侧派生值
     */
    private VehicleFieldQuality quality;

    /**
     * VEHICLE_REPORT/REFRESH_RESULT/MPT_TEST；无值为 null
     */
    private VehicleFieldSource source;

    /**
     * 采集时刻（展示墙钟）
     */
    private LocalDateTime collectedAt;

    /**
     * 云端接收时刻（展示墙钟）
     */
    private LocalDateTime receivedAt;

    /**
     * 有效期截止（展示墙钟）
     */
    private LocalDateTime expiresAt;

    /**
     * 原因码（含 PRIVACY_NOT_GRANTED 等字段级原因）
     */
    private String reasonCode;
}
