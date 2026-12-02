package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;

import java.math.BigDecimal;

/**
 * 字段值编解码（IOV-TSP-DSN-CR-023 §3.4 / §6.4，<b>单点</b>转换）。
 * <p>
 * 「车端内码 → 云端受控表示」只在本类发生：{@code LOCK_STATE} {@code 1→LOCKED}/{@code 2→UNLOCKED}、
 * 车窗 {@code 0..100}、温度 {@code raw/10}（一位小数摄氏度）。转换未命中 →
 * {@code value=null, quality=UNKNOWN, reasonCode=INVALID}（不猜、不透原值）。
 * 车端内码与 0.1℃ 原值<b>禁止</b>出现在对客 JSON / 日志 / 摘录的其它键中。
 *
 * @author hwyz_leo
 */
public class FieldValueCodec {

    /**
     * 编码（车端原始 int → 受控表示字符串）
     *
     * @param code     字段码
     * @param rawValue 车端原始值
     * @return 受控表示；无法映射返回 null
     */
    public String encode(RemoteVehicleFieldCode code, Integer rawValue) {
        if (code == null || rawValue == null) {
            return null;
        }
        return switch (code) {
            case LOCK_STATE -> switch (rawValue) {
                case 1 -> "LOCKED";
                case 2 -> "UNLOCKED";
                default -> null;
            };
            case WINDOW_FRONT_LEFT_POSITION, WINDOW_FRONT_RIGHT_POSITION, WINDOW_REAR_LEFT_POSITION,
                 WINDOW_REAR_RIGHT_POSITION -> rawValue >= 0 && rawValue <= 100 ? Integer.toString(rawValue) : null;
            case CLIMATE_TARGET_TEMP, CLIMATE_CABIN_TEMP -> rawValue >= 160 && rawValue <= 300
                    ? BigDecimal.valueOf(rawValue, 1).stripTrailingZeros().toPlainString() : null;
            // CLIMATE_STATE：枚举以 vss-fields-1 为准，P2 实施前定稿 → 未定稿前一律不可映射
            case CLIMATE_STATE -> null;
        };
    }

    /**
     * 解码（受控表示字符串 → 对客 JSON 值）
     *
     * @param code  字段码
     * @param value 受控表示（可空）
     * @return 对客值（枚举/字符串为 String、INT 为 Integer、DECIMAL 为 BigDecimal）
     */
    public Object decode(RemoteVehicleFieldCode code, String value) {
        if (code == null || value == null || value.isBlank()) {
            return null;
        }
        if (code.getValueType() == VehicleFieldValueType.INT) {
            try {
                return Integer.valueOf(value);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (code.getValueType() == VehicleFieldValueType.DECIMAL) {
            try {
                return new BigDecimal(value);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return value;
    }
}
