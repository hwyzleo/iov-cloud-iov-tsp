package net.hwyz.iov.cloud.iov.tsp.service.application.dto.result;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;

import java.time.Instant;

/**
 * 共享快照读模型的字段结果（IOV-TSP-DSN-CR-026 D026-04 §4.1）。
 * <p>
 * 只承载<b>事实</b>（UTC 绝对时刻 + 已派生的展示质量/原因码），不承担任何展示时区转换；
 * 时区只在 MPT Assembler 做一次，隐私裁剪只在手机端入口做一次。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VehicleStateFieldResult {

    /**
     * 字段目录码
     */
    private String fieldCode;

    /**
     * 对客值（受控表示解码后；无有效值/隐私裁剪为 null）
     */
    private Object value;

    /**
     * 值类型
     */
    private VehicleFieldValueType valueType;

    /**
     * 单位
     */
    private String unit;

    /**
     * 展示质量（VALID/INVALID/UNSUPPORTED/UNKNOWN，读侧可派生 STALE）
     */
    private VehicleFieldQuality quality;

    /**
     * 来源（VEHICLE_REPORT/REFRESH_RESULT/MPT_TEST）
     */
    private VehicleFieldSource source;

    /**
     * 采集时刻（UTC）
     */
    private Instant collectedAt;

    /**
     * 云端接收时刻（UTC）
     */
    private Instant receivedAt;

    /**
     * 有效期截止（UTC）
     */
    private Instant expiresAt;

    /**
     * 原因码（含 STALE_BEYOND_TTL / PRIVACY_NOT_GRANTED）
     */
    private String reasonCode;
}
