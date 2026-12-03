package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 车辆状态字段目录（IOV-TSP-DSN-CR-023 §3.4 / IOV-TSP-DSN-CR-026 D026-03，`vss-fields-2` 云端投影）。
 * <p>
 * 字段码权威在 TBOX-VSS 字段字典；云端只做<b>受控表示</b>：枚举出字符串、定点数出工程单位小数。
 * 目录外字段码一律视为不支持（不动态扩展返回）。
 * <p>
 * CR-026 起 P0 共 29 项；<b>CR-027 起 P0 共 33 项</b>（座舱温度由 P2 解冻，新增车外温度与内外 AQI），
 * 目录合计 <b>35</b> 项，与 {@code max-requested-fields=40} 对齐。
 * P2 空调状态与目标温度仍为占位（不解冻）。
 * 本期仍不含胎温、车门开闭与历史轨迹。
 *
 * @author hwyz_leo
 */
@Getter
@AllArgsConstructor
public enum RemoteVehicleFieldCode {

    /**
     * 车锁状态（车端内码 1/2 禁止透出）
     */
    LOCK_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    /**
     * 左前车窗开度
     */
    WINDOW_FRONT_LEFT_POSITION(VehicleFieldValueType.INT, "PERCENT", RemoteOperationPhase.P0),

    /**
     * 右前车窗开度
     */
    WINDOW_FRONT_RIGHT_POSITION(VehicleFieldValueType.INT, "PERCENT", RemoteOperationPhase.P0),

    /**
     * 左后车窗开度
     */
    WINDOW_REAR_LEFT_POSITION(VehicleFieldValueType.INT, "PERCENT", RemoteOperationPhase.P0),

    /**
     * 右后车窗开度
     */
    WINDOW_REAR_RIGHT_POSITION(VehicleFieldValueType.INT, "PERCENT", RemoteOperationPhase.P0),

    // ---------------------------------------------------------------- 能源（CR-026 新增）

    /**
     * 动力电池荷电状态（wire 0..100）
     */
    BATTERY_SOC(VehicleFieldValueType.INT, "PERCENT", RemoteOperationPhase.P0),

    /**
     * 燃油液位百分比（wire 0..100）
     */
    FUEL_LEVEL_PERCENT(VehicleFieldValueType.INT, "PERCENT", RemoteOperationPhase.P0),

    /**
     * 总续航（wire 0.1km 定点整数）
     */
    TOTAL_RANGE(VehicleFieldValueType.DECIMAL, "KILOMETER", RemoteOperationPhase.P0),

    /**
     * 纯电续航（wire 0.1km 定点整数）
     */
    EV_RANGE(VehicleFieldValueType.DECIMAL, "KILOMETER", RemoteOperationPhase.P0),

    // ---------------------------------------------------------------- 四门锁（独立车端事实）

    /**
     * 左前门锁状态（wire 1/2）
     */
    DOOR_FRONT_LEFT_LOCK_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    /**
     * 右前门锁状态（wire 1/2）
     */
    DOOR_FRONT_RIGHT_LOCK_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    /**
     * 左后门锁状态（wire 1/2）
     */
    DOOR_REAR_LEFT_LOCK_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    /**
     * 右后门锁状态（wire 1/2）
     */
    DOOR_REAR_RIGHT_LOCK_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    // ---------------------------------------------------------------- 行驶与充电

    /**
     * 行驶状态（wire 1/2）
     */
    DRIVING_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    /**
     * 挡位（wire 1..5）
     */
    GEAR_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    /**
     * 电源模式（wire 1..4）
     */
    POWER_MODE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    /**
     * 充电状态（wire 1..4）
     */
    CHARGING_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    /**
     * 里程（wire 0.1km 定点整数）
     */
    ODOMETER(VehicleFieldValueType.DECIMAL, "KILOMETER", RemoteOperationPhase.P0),

    // ---------------------------------------------------------------- 盖体

    /**
     * 充电口盖状态（wire 1/2）
     */
    CHARGE_PORT_DOOR_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    /**
     * 燃油加注口盖状态（wire 1/2）
     */
    FUEL_DOOR_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P0),

    // ---------------------------------------------------------------- 轮胎

    /**
     * 左前胎压（wire kPa 整数）
     */
    TIRE_PRESSURE_FRONT_LEFT(VehicleFieldValueType.INT, "KPA", RemoteOperationPhase.P0),

    /**
     * 右前胎压（wire kPa 整数）
     */
    TIRE_PRESSURE_FRONT_RIGHT(VehicleFieldValueType.INT, "KPA", RemoteOperationPhase.P0),

    /**
     * 左后胎压（wire kPa 整数）
     */
    TIRE_PRESSURE_REAR_LEFT(VehicleFieldValueType.INT, "KPA", RemoteOperationPhase.P0),

    /**
     * 右后胎压（wire kPa 整数）
     */
    TIRE_PRESSURE_REAR_RIGHT(VehicleFieldValueType.INT, "KPA", RemoteOperationPhase.P0),

    // ---------------------------------------------------------------- 位置（手机端受隐私授权门禁）

    /**
     * 纬度（wire 微度整数）
     */
    LOCATION_LATITUDE(VehicleFieldValueType.DECIMAL, "DEGREE", RemoteOperationPhase.P0),

    /**
     * 经度（wire 微度整数）
     */
    LOCATION_LONGITUDE(VehicleFieldValueType.DECIMAL, "DEGREE", RemoteOperationPhase.P0),

    /**
     * 海拔（wire 0.1m 定点整数，允许负值）
     */
    LOCATION_ALTITUDE(VehicleFieldValueType.DECIMAL, "METER", RemoteOperationPhase.P0),

    /**
     * 车头方向（wire 0.1° 整数 0..3599，正北 0° 顺时针）
     */
    VEHICLE_HEADING(VehicleFieldValueType.DECIMAL, "DEGREE", RemoteOperationPhase.P0),

    // ---------------------------------------------------------------- 车速

    /**
     * 车速（wire 0.1km/h 定点整数）
     */
    VEHICLE_SPEED(VehicleFieldValueType.DECIMAL, "KILOMETER_PER_HOUR", RemoteOperationPhase.P0),

    // ---------------------------------------------------------------- P2 占位（本期不解冻）

    /**
     * 空调状态（枚举以 vss-fields-2 为准，P2 实施前定稿）
     */
    CLIMATE_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P2),

    /**
     * 空调目标温度（车端 INT 0.1℃，云端换算为一位小数摄氏度）
     */
    CLIMATE_TARGET_TEMP(VehicleFieldValueType.DECIMAL, "CELSIUS", RemoteOperationPhase.P2),

    /**
     * 座舱温度（同上；CR-027 起解冻为 P0）
     */
    CLIMATE_CABIN_TEMP(VehicleFieldValueType.DECIMAL, "CELSIUS", RemoteOperationPhase.P0),

    // ---------------------------------------------------------------- 环境（CR-027 新增）

    /**
     * 车外温度（wire 0.1℃ 定点整数，可负值）
     */
    OUTSIDE_TEMP(VehicleFieldValueType.DECIMAL, "CELSIUS", RemoteOperationPhase.P0),

    /**
     * 车内空气质量 AQI（wire AQI 整数 0..500，数值而非档位枚举）
     */
    CABIN_AIR_QUALITY(VehicleFieldValueType.INT, "AQI", RemoteOperationPhase.P0),

    /**
     * 车外空气质量 AQI（同车内编码）
     */
    OUTSIDE_AIR_QUALITY(VehicleFieldValueType.INT, "AQI", RemoteOperationPhase.P0);

    /**
     * 值类型
     */
    private final VehicleFieldValueType valueType;

    /**
     * 单位（无单位字段为 null）
     */
    private final String unit;

    /**
     * 分期（P2 字段本期不启用）
     */
    private final RemoteOperationPhase phase;

    /**
     * 严格解析字段码（目录外返回 empty，不动态扩展）
     *
     * @param fieldCode 字段码
     * @return 命中枚举
     */
    public static Optional<RemoteVehicleFieldCode> parse(String fieldCode) {
        if (fieldCode == null || fieldCode.isBlank()) {
            return Optional.empty();
        }
        String candidate = fieldCode.trim();
        return Arrays.stream(values()).filter(code -> code.name().equals(candidate)).findFirst();
    }

    /**
     * P0 字段目录（用于能力目录默认值与 required 集合）
     *
     * @return 码 → 枚举（保持声明顺序）
     */
    public static Map<String, RemoteVehicleFieldCode> p0Catalog() {
        Map<String, RemoteVehicleFieldCode> catalog = new LinkedHashMap<>();
        for (RemoteVehicleFieldCode code : values()) {
            if (code.phase == RemoteOperationPhase.P0) {
                catalog.put(code.name(), code);
            }
        }
        return catalog;
    }

    /**
     * 全部字段码（目录内）
     *
     * @return 字段码列表
     */
    public static List<String> allCodes() {
        return Arrays.stream(values()).map(Enum::name).toList();
    }
}
