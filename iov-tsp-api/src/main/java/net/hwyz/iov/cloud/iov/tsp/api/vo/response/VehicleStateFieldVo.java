package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;

import java.time.Instant;

/**
 * 快照字段（IOV-TSP-DSN-CR-023 §3.4 {@code StatusFieldVo}）。
 * <p>
 * {@code quality} 基础四值落库，{@code STALE} 仅在读侧按云端 TTL 派生；无有效值必须为
 * {@code value=null}，禁止默认值/当前时间冒充；枚举字段一律为字符串受控值。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class VehicleStateFieldVo {

    /**
     * 字段目录码
     */
    private String fieldCode;

    /**
     * 值（受控表示；无有效值为 null）
     */
    private Object value;

    /**
     * 值类型
     */
    private VehicleFieldValueType valueType;

    /**
     * 单位（如 PERCENT/CELSIUS，可空）
     */
    private String unit;

    /**
     * VALID/INVALID/UNSUPPORTED/UNKNOWN；STALE 为云端展示派生值
     */
    private VehicleFieldQuality quality;

    /**
     * VEHICLE_REPORT/REFRESH_RESULT；无值为 null
     */
    private VehicleFieldSource source;

    /**
     * 采集时刻（车端事实时间）
     */
    private Instant collectedAt;

    /**
     * 云端接收时刻
     */
    private Instant receivedAt;

    /**
     * collectedAt + 云端 field-ttl
     */
    private Instant expiresAt;

    /**
     * 原因码（NOT_YET_REPORTED/STALE_BEYOND_TTL/INVALID/TIME_SKEW/...）
     */
    private String reasonCode;
}
