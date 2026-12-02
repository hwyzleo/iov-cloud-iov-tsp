package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 字段质量枚举（IOV-TSP-DSN-CR-023 §3.4 / §7.12.4，F2 冻结）。
 * <p>
 * <b>基础枚举仅四值</b> {@link #VALID}/{@link #INVALID}/{@link #UNSUPPORTED}/{@link #UNKNOWN}：
 * 车端上行只允许这四值、落库只允许这四值。
 * <p>
 * {@link #STALE} <b>仅云端展示层派生</b>（{@code now > expiresAt}，按云端 TTL）：
 * SHALL NOT 落库、SHALL NOT 进入车端上下行报文、SHALL NOT 作为车端契约值。
 *
 * @author hwyz_leo
 */
@Getter
@AllArgsConstructor
public enum VehicleFieldQuality {

    /**
     * 有效
     */
    VALID(true, false),

    /**
     * 无效（车端上报无效值或内码无法映射）
     */
    INVALID(true, false),

    /**
     * 本车/该 ECU 不支持（车端显式上报，云端原样采信，不得降级为 UNKNOWN）
     */
    UNSUPPORTED(true, false),

    /**
     * 未知（未上报/缺失采集时刻/时钟偏移等）
     */
    UNKNOWN(true, false),

    /**
     * 过期（仅云端展示派生：now > expiresAt）
     */
    STALE(false, true);

    /**
     * 是否允许落库/在车端链路传输
     */
    private final boolean wireAndStored;

    /**
     * 是否仅云端展示派生
     */
    private final boolean displayDerived;

    /**
     * 车辆字段原因码（IOV-TSP-DSN-CR-023 §3.4 {@code StatusFieldVo.reasonCode}）。
     */
    public enum FieldReasonCode {

        /**
         * 尚未上报
         */
        NOT_YET_REPORTED,

        /**
         * 超过云端 TTL（仅云端展示派生）
         */
        STALE_BEYOND_TTL,

        /**
         * 值无效
         */
        INVALID,

        /**
         * 时钟偏移（collectedAt 超前 now 超过容差）
         */
        TIME_SKEW,

        /**
         * 采集时刻缺失
         */
        MISSING_COLLECTED_AT,

        /**
         * 乱序（候选 collectedAt 早于既有值）
         */
        OUT_OF_ORDER,

        /**
         * 本车型/本车不支持
         */
        NOT_SUPPORTED,

        /**
         * 位置信息未获隐私授权（字段级原因码，手机端位置投影专用）。
         * <p>
         * IOV-TSP-DSN-CR-026 D026-05：仅用于 {@code LOCATION_LATITUDE/LOCATION_LONGITUDE/
         * LOCATION_ALTITUDE/VEHICLE_HEADING} 四字段的读侧投影，<b>不是</b> HTTP 业务错误码，
         * 也不进入车端 wire quality。
         */
        PRIVACY_NOT_GRANTED
    }
}
