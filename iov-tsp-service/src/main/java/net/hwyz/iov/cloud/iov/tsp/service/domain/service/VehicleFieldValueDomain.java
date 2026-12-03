package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 字段取值域字典（IOV-TSP-DSN-CR-026 D026-03 §3.2 唯一转换表的代码侧登记）。
 * <p>
 * 本类是「wire 内码/定点数 → 云端受控表示」与「云端受控值域校验」的<b>单一事实源</b>：
 * {@link FieldValueCodec}（车端上报）与测试覆盖校验（MPT 编辑）共用同一枚举字面量集合、
 * 小数位与上下限，禁止两处各写一套范围。
 * <p>
 * 硬约束：
 * <ul>
 *   <li>枚举内码 {@code 0}、表外值和负值均为未知内码 → {@code null}（不映射成业务 UNKNOWN 字符串）；</li>
 *   <li>数值上下限登记在此；范围外一律判为 INVALID，<b>不截断、不夹取</b>；</li>
 *   <li>换算使用 {@link BigDecimal} 定点，禁止 double 拼接字符串。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
public final class VehicleFieldValueDomain {

    /**
     * 里程/续航/车速等无业务上限字段的字典上限（远超整车寿命，仅防止脏数据溢出）
     */
    private static final BigDecimal LARGE_LIMIT = new BigDecimal("1000000");

    /**
     * 胎压字典上限（kPa）；车型级上限确认后可下沉为车型字典覆盖
     */
    private static final BigDecimal TIRE_PRESSURE_MAX = new BigDecimal("1200");

    /**
     * 海拔字典合理范围（m）：含负值（低于海平面），上限高于民用道路最高点
     */
    private static final BigDecimal ALTITUDE_MIN = new BigDecimal("-1000.0");

    private static final BigDecimal ALTITUDE_MAX = new BigDecimal("10000.0");

    /**
     * 车内外温度字典下限（CR-027：座舱/车外一致，-40.0℃）
     */
    private static final BigDecimal TEMPERATURE_MIN = new BigDecimal("-40.0");

    /**
     * 车内外温度字典上限（85.0℃）
     */
    private static final BigDecimal TEMPERATURE_MAX = new BigDecimal("85.0");

    /**
     * AQI 字典上限（数值，非档位枚举）
     */
    private static final BigDecimal AQI_MAX = new BigDecimal("500");

    /**
     * 枚举 wire 内码 → 受控字面量（{@code 0}/表外值为未知内码，不在表内）
     */
    private static final Map<RemoteVehicleFieldCode, Map<Long, String>> ENUM_WIRE = new LinkedHashMap<>();

    /**
     * 枚举受控字面量集合（顺序即 wire 1..n）
     */
    private static final Map<RemoteVehicleFieldCode, List<String>> ENUM_LITERALS = new LinkedHashMap<>();

    static {
        registerEnum(RemoteVehicleFieldCode.LOCK_STATE, "LOCKED", "UNLOCKED");
        registerEnum(RemoteVehicleFieldCode.DOOR_FRONT_LEFT_LOCK_STATE, "LOCKED", "UNLOCKED");
        registerEnum(RemoteVehicleFieldCode.DOOR_FRONT_RIGHT_LOCK_STATE, "LOCKED", "UNLOCKED");
        registerEnum(RemoteVehicleFieldCode.DOOR_REAR_LEFT_LOCK_STATE, "LOCKED", "UNLOCKED");
        registerEnum(RemoteVehicleFieldCode.DOOR_REAR_RIGHT_LOCK_STATE, "LOCKED", "UNLOCKED");
        registerEnum(RemoteVehicleFieldCode.DRIVING_STATE, "STATIONARY", "DRIVING");
        registerEnum(RemoteVehicleFieldCode.GEAR_STATE, "P", "R", "N", "D", "S");
        registerEnum(RemoteVehicleFieldCode.POWER_MODE, "OFF", "ACC", "ON", "READY");
        registerEnum(RemoteVehicleFieldCode.CHARGING_STATE, "NOT_CHARGING", "CHARGING", "FULL", "FAULT");
        registerEnum(RemoteVehicleFieldCode.CHARGE_PORT_DOOR_STATE, "OPEN", "CLOSED");
        registerEnum(RemoteVehicleFieldCode.FUEL_DOOR_STATE, "OPEN", "CLOSED");
    }

    /**
     * 隐私门禁字段（手机端位置投影只作用于这四个字段）
     */
    private static final Set<RemoteVehicleFieldCode> LOCATION_FIELDS = Set.of(
            RemoteVehicleFieldCode.LOCATION_LATITUDE,
            RemoteVehicleFieldCode.LOCATION_LONGITUDE,
            RemoteVehicleFieldCode.LOCATION_ALTITUDE,
            RemoteVehicleFieldCode.VEHICLE_HEADING);

    private VehicleFieldValueDomain() {
    }

    private static void registerEnum(RemoteVehicleFieldCode code, String... literals) {
        Map<Long, String> wire = new LinkedHashMap<>();
        for (int index = 0; index < literals.length; index++) {
            // wire 内码从 1 起，0/表外值为未知内码
            wire.put((long) (index + 1), literals[index]);
        }
        ENUM_WIRE.put(code, Map.copyOf(wire));
        ENUM_LITERALS.put(code, List.of(literals));
    }

    /**
     * 枚举受控字面量集合（非枚举字段返回空列表）
     *
     * @param code 字段码
     * @return 字面量集合
     */
    public static List<String> enumLiterals(RemoteVehicleFieldCode code) {
        return ENUM_LITERALS.getOrDefault(code, List.of());
    }

    /**
     * 是否位置四字段之一
     *
     * @param code 字段码
     * @return true 表示位置字段
     */
    public static boolean isLocationField(RemoteVehicleFieldCode code) {
        return code != null && LOCATION_FIELDS.contains(code);
    }

    /**
     * 是否位置四字段之一（按字段码字面量）
     *
     * @param fieldCode 字段码
     * @return true 表示位置字段
     */
    public static boolean isLocationField(String fieldCode) {
        return RemoteVehicleFieldCode.parse(fieldCode).filter(VehicleFieldValueDomain::isLocationField)
                .isPresent();
    }

    /**
     * 小数位上限（INT 字段为 0；纬度/经度为 6；其余 DECIMAL 为 1）
     *
     * @param code 字段码
     * @return 小数位
     */
    public static int scale(RemoteVehicleFieldCode code) {
        if (code == null) {
            return 0;
        }
        return switch (code) {
            case LOCATION_LATITUDE, LOCATION_LONGITUDE -> 6;
            case TOTAL_RANGE, EV_RANGE, ODOMETER, LOCATION_ALTITUDE, VEHICLE_HEADING, VEHICLE_SPEED,
                 CLIMATE_TARGET_TEMP, CLIMATE_CABIN_TEMP -> 1;
            default -> 0;
        };
    }

    /**
     * 受控值下限（工程单位）
     *
     * @param code 字段码
     * @return 下限
     */
    public static BigDecimal min(RemoteVehicleFieldCode code) {
        if (code == null) {
            return BigDecimal.ZERO;
        }
        return switch (code) {
            case LOCATION_LATITUDE -> new BigDecimal("-90");
            case LOCATION_LONGITUDE -> new BigDecimal("-180");
            case LOCATION_ALTITUDE -> ALTITUDE_MIN;
            case CLIMATE_TARGET_TEMP -> new BigDecimal("16.0");
            case CLIMATE_CABIN_TEMP, OUTSIDE_TEMP -> TEMPERATURE_MIN;
            default -> BigDecimal.ZERO;
        };
    }

    /**
     * 受控值上限（工程单位）
     *
     * @param code 字段码
     * @return 上限
     */
    public static BigDecimal max(RemoteVehicleFieldCode code) {
        if (code == null) {
            return LARGE_LIMIT;
        }
        return switch (code) {
            case BATTERY_SOC, FUEL_LEVEL_PERCENT -> new BigDecimal("100");
            case TIRE_PRESSURE_FRONT_LEFT, TIRE_PRESSURE_FRONT_RIGHT, TIRE_PRESSURE_REAR_LEFT,
                 TIRE_PRESSURE_REAR_RIGHT -> TIRE_PRESSURE_MAX;
            case LOCATION_LATITUDE -> new BigDecimal("90");
            case LOCATION_LONGITUDE -> new BigDecimal("180");
            case LOCATION_ALTITUDE -> ALTITUDE_MAX;
            case VEHICLE_HEADING -> new BigDecimal("359.9");
            case VEHICLE_SPEED -> new BigDecimal("500.0");
            case CLIMATE_TARGET_TEMP -> new BigDecimal("30.0");
            case CLIMATE_CABIN_TEMP, OUTSIDE_TEMP -> TEMPERATURE_MAX;
            case CABIN_AIR_QUALITY, OUTSIDE_AIR_QUALITY -> AQI_MAX;
            default -> LARGE_LIMIT;
        };
    }

    /**
     * wire 内码 → 受控表示字符串（单点转换）。
     *
     * @param code 字段码
     * @param raw  车端原始 int64
     * @return 受控表示；未知内码/越界返回 null（由调用方转 INVALID）
     */
    public static String encodeWire(RemoteVehicleFieldCode code, long raw) {
        if (code == null) {
            return null;
        }
        Map<Long, String> literals = ENUM_WIRE.get(code);
        if (literals != null) {
            return literals.get(raw);
        }
        return switch (code) {
            case WINDOW_FRONT_LEFT_POSITION, WINDOW_FRONT_RIGHT_POSITION, WINDOW_REAR_LEFT_POSITION,
                 WINDOW_REAR_RIGHT_POSITION -> withinRaw(raw, 0, 100) ? Long.toString(raw) : null;
            case BATTERY_SOC, FUEL_LEVEL_PERCENT -> withinRaw(raw, 0, 100) ? Long.toString(raw) : null;
            case TIRE_PRESSURE_FRONT_LEFT, TIRE_PRESSURE_FRONT_RIGHT, TIRE_PRESSURE_REAR_LEFT,
                 TIRE_PRESSURE_REAR_RIGHT -> withinRaw(raw, 0, TIRE_PRESSURE_MAX.longValue())
                    ? Long.toString(raw) : null;
            case TOTAL_RANGE, EV_RANGE, ODOMETER -> withinRaw(raw, 0, LARGE_LIMIT.movePointRight(1).longValue())
                    ? fixed(raw, 1) : null;
            case VEHICLE_SPEED -> withinRaw(raw, 0, 5000) ? fixed(raw, 1) : null;
            case VEHICLE_HEADING -> withinRaw(raw, 0, 3599) ? fixed(raw, 1) : null;
            case LOCATION_LATITUDE -> withinRaw(raw, -90_000_000, 90_000_000) ? fixed(raw, 6) : null;
            case LOCATION_LONGITUDE -> withinRaw(raw, -180_000_000, 180_000_000) ? fixed(raw, 6) : null;
            case LOCATION_ALTITUDE -> withinRaw(raw, ALTITUDE_MIN.movePointRight(1).longValue(),
                    ALTITUDE_MAX.movePointRight(1).longValue()) ? fixed(raw, 1) : null;
            case CABIN_AIR_QUALITY, OUTSIDE_AIR_QUALITY -> withinRaw(raw, 0, 500) ? Long.toString(raw) : null;
            case CLIMATE_CABIN_TEMP, OUTSIDE_TEMP -> withinRaw(raw,
                    TEMPERATURE_MIN.movePointRight(1).longValue(),
                    TEMPERATURE_MAX.movePointRight(1).longValue()) ? fixed(raw, 1) : null;
            // CR-027：目标温度仍为 P2 占位，值域保持 16.0..30.0（wire 160..300），不随座舱温度解冻而放宽
            case CLIMATE_TARGET_TEMP -> withinRaw(raw, 160, 300) ? fixed(raw, 1) : null;
            // CLIMATE_STATE：枚举以 vss-fields-2 为准，P2 实施前定稿 → 未定稿前一律不可映射
            case CLIMATE_STATE -> null;
            // 枚举字段的 wire 内码映射已由上方 ENUM_WIRE 统一处理
            default -> null;
        };
    }

    /**
     * 受控值 → 规范字符串（去尾零定点表示；不做四舍五入）
     *
     * @param code  字段码
     * @param value 受控值
     * @return 规范字符串
     */
    public static String canonical(RemoteVehicleFieldCode code, BigDecimal value) {
        int scale = Math.min(scale(code), Math.max(value.scale(), 0));
        return value.setScale(scale).stripTrailingZeros().toPlainString();
    }

    /**
     * 受控值是否在字段字典值域内（枚举须精确大小写；DECIMAL 精度不得超目录）
     *
     * @param code  字段码
     * @param value 受控值
     * @return true 表示合法
     */
    public static boolean withinDomain(RemoteVehicleFieldCode code, BigDecimal value) {
        if (value == null) {
            return false;
        }
        if (value.compareTo(min(code)) < 0 || value.compareTo(max(code)) > 0) {
            return false;
        }
        return value.stripTrailingZeros().scale() <= scale(code);
    }

    /**
     * 受控字符串是否可被本字段解码（写库前兜底校验）
     *
     * @param code  字段码
     * @param value 受控表示
     * @return true 表示可解码
     */
    public static boolean decodable(RemoteVehicleFieldCode code, String value) {
        if (code == null || value == null) {
            return false;
        }
        switch (code.getValueType()) {
            case ENUM:
                return enumLiterals(code).contains(value);
            case INT, DECIMAL:
                try {
                    return withinDomain(code, new BigDecimal(value));
                } catch (NumberFormatException e) {
                    return false;
                }
            default:
                return false;
        }
    }

    /**
     * 定点换算（{@code raw} / 10^scale，去除多余尾零但不丢精度）
     *
     * @param raw   原始整数
     * @param scale 小数位
     * @return 受控表示
     */
    private static String fixed(long raw, int scale) {
        return BigDecimal.valueOf(raw, scale).stripTrailingZeros().toPlainString();
    }

    private static boolean withinRaw(long raw, long min, long max) {
        return raw >= min && raw <= max;
    }

    /**
     * 解码车端原始值（编码→解码往返辅助，仅测试/校验使用）
     *
     * @param code 字段码
     * @param raw  原始值
     * @return 受控表示
     */
    public static Optional<String> wireToControlled(RemoteVehicleFieldCode code, Long raw) {
        return raw == null ? Optional.empty() : Optional.ofNullable(encodeWire(code, raw));
    }
}
