package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;

import java.math.BigDecimal;

/**
 * 字段值编解码（IOV-TSP-DSN-CR-023 §3.4 / §6.4 + IOV-TSP-DSN-CR-026 D026-03，<b>单点</b>转换）。
 * <p>
 * 「车端内码 → 云端受控表示」只在本类发生：{@code LOCK_STATE} {@code 1→LOCKED}/{@code 2→UNLOCKED}、
 * 四窗 {@code 0..100}、续航/里程/车速/海拔/朝向 {@code raw/10} 一位小数、经纬度 {@code raw/1e6}
 * 最多六位小数、枚举按 {@code 1..n} 映射（0/表外/负值为未知内码）。转换未命中 →
 * {@code value=null, quality=UNKNOWN, reasonCode=INVALID}（不猜、不透原值）。
 * <p>
 * 取值域（枚举字面量、小数位、上下限）统一登记在 {@link VehicleFieldValueDomain}，
 * 车端上报与 MPT 测试覆盖校验共用，禁止两处各写一套。
 * 车端内码与缩放整数<b>禁止</b>出现在对客 JSON / 日志 / 摘录的其它键中。
 *
 * @author hwyz_leo
 */
public class FieldValueCodec {

    /**
     * 编码（车端原始 int64 → 受控表示字符串）
     *
     * @param code     字段码
     * @param rawValue 车端原始值（int64 原值）
     * @return 受控表示；无法映射返回 null
     */
    public String encode(RemoteVehicleFieldCode code, Long rawValue) {
        if (code == null || rawValue == null) {
            return null;
        }
        return VehicleFieldValueDomain.encodeWire(code, rawValue);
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
