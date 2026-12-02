package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 车辆状态字段目录（IOV-TSP-DSN-CR-023 §3.4，`vss-fields-1` 云端投影）。
 * <p>
 * 字段码权威在 TBOX-VSS 字段字典；云端只做<b>受控表示</b>：枚举出字符串、温度出一位小数摄氏度。
 * 目录外字段码一律视为不支持（不动态扩展返回）；本期不含车外温度/空气质量/胎压/胎温。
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

    /**
     * 空调状态（枚举以 vss-fields-1 为准，P2 实施前定稿）
     */
    CLIMATE_STATE(VehicleFieldValueType.ENUM, null, RemoteOperationPhase.P2),

    /**
     * 空调目标温度（车端 INT 0.1℃，云端换算为一位小数摄氏度）
     */
    CLIMATE_TARGET_TEMP(VehicleFieldValueType.DECIMAL, "CELSIUS", RemoteOperationPhase.P2),

    /**
     * 座舱温度（同上）
     */
    CLIMATE_CABIN_TEMP(VehicleFieldValueType.DECIMAL, "CELSIUS", RemoteOperationPhase.P2);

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
