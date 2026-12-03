package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 字段目录与 wire 编解码测试（IOV-TSP-DSN-CR-026 TC026-01/02/03/04）。
 * <p>
 * 断言：29 个 P0 字段的合法值/0 值/边界/精度/单位；枚举 1..n 映射、0/表外/负数 → null（原始内码不透出）；
 * km/kmh/m 0.1 缩放、经纬度 1e-6、heading 3599→359.9 / 3600 拒绝、altitude 负值合法；既有字段不回归。
 *
 * @author hwyz_leo
 */
class FieldValueCodecTest {

    private final FieldValueCodec codec = new FieldValueCodec();

    @Test
    @DisplayName("TC026-01 目录（CR-027 起）：P0 共 33 项、目录合计 35 项、P2 空调状态/目标温度不解冻")
    void catalogSize() {
        assertThat(RemoteVehicleFieldCode.p0Catalog()).hasSize(33);
        assertThat(RemoteVehicleFieldCode.allCodes()).hasSize(35);
        assertThat(RemoteVehicleFieldCode.CLIMATE_STATE.getPhase().name()).isEqualTo("P2");
        assertThat(RemoteVehicleFieldCode.CLIMATE_TARGET_TEMP.getPhase().name()).isEqualTo("P2");
        // CR-027：座舱温度解冻为 P0
        assertThat(RemoteVehicleFieldCode.CLIMATE_CABIN_TEMP.getPhase().name()).isEqualTo("P0");
        assertThat(RemoteVehicleFieldCode.p0Catalog()).doesNotContainKeys("CLIMATE_STATE", "CLIMATE_TARGET_TEMP");
    }

    @ParameterizedTest(name = "{0}: wire {1} -> {2}")
    @DisplayName("TC026-01/03 数值字段：0 值合法、0.1 缩放、1e-6 经纬度、精度与单位")
    @CsvSource({
            "BATTERY_SOC,0,0",
            "BATTERY_SOC,100,100",
            "FUEL_LEVEL_PERCENT,55,55",
            "TOTAL_RANGE,0,0",
            "TOTAL_RANGE,1234,123.4",
            "EV_RANGE,100,10",
            "ODOMETER,123456,12345.6",
            "VEHICLE_SPEED,0,0",
            "VEHICLE_SPEED,1234,123.4",
            "LOCATION_LATITUDE,31230416,31.230416",
            "LOCATION_LATITUDE,-90000000,-90",
            "LOCATION_LONGITUDE,121473701,121.473701",
            "LOCATION_LONGITUDE,-180000000,-180",
            "LOCATION_ALTITUDE,0,0",
            "LOCATION_ALTITUDE,-125,-12.5",
            "VEHICLE_HEADING,0,0",
            "VEHICLE_HEADING,3599,359.9",
            "TIRE_PRESSURE_FRONT_LEFT,0,0",
            "TIRE_PRESSURE_FRONT_LEFT,1200,1200",
            "TIRE_PRESSURE_REAR_RIGHT,250,250"
    })
    void numericFields(String fieldCode, long raw, String expected) {
        assertThat(codec.encode(RemoteVehicleFieldCode.parse(fieldCode).orElseThrow(), raw))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}: wire {1} -> {2}")
    @DisplayName("TC026-02 枚举字段：1..n 映射，精确受控字面量")
    @CsvSource({
            "LOCK_STATE,1,LOCKED",
            "LOCK_STATE,2,UNLOCKED",
            "DOOR_FRONT_LEFT_LOCK_STATE,1,LOCKED",
            "DOOR_REAR_RIGHT_LOCK_STATE,2,UNLOCKED",
            "DRIVING_STATE,1,STATIONARY",
            "DRIVING_STATE,2,DRIVING",
            "GEAR_STATE,1,P",
            "GEAR_STATE,2,R",
            "GEAR_STATE,3,N",
            "GEAR_STATE,4,D",
            "GEAR_STATE,5,S",
            "POWER_MODE,1,OFF",
            "POWER_MODE,2,ACC",
            "POWER_MODE,3,ON",
            "POWER_MODE,4,READY",
            "CHARGING_STATE,1,NOT_CHARGING",
            "CHARGING_STATE,2,CHARGING",
            "CHARGING_STATE,3,FULL",
            "CHARGING_STATE,4,FAULT",
            "CHARGE_PORT_DOOR_STATE,1,OPEN",
            "CHARGE_PORT_DOOR_STATE,2,CLOSED",
            "FUEL_DOOR_STATE,1,OPEN",
            "FUEL_DOOR_STATE,2,CLOSED"
    })
    void enumFields(String fieldCode, long raw, String expected) {
        assertThat(codec.encode(RemoteVehicleFieldCode.parse(fieldCode).orElseThrow(), raw))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}: wire {1} -> null (INVALID)")
    @DisplayName("TC026-02/03 未知内码/越界一律 null：0/表外/负数/超上限（不截断、不透原始内码）")
    @CsvSource({
            "LOCK_STATE,0",
            "LOCK_STATE,3",
            "LOCK_STATE,-1",
            "DOOR_FRONT_LEFT_LOCK_STATE,0",
            "DOOR_FRONT_RIGHT_LOCK_STATE,3",
            "DRIVING_STATE,0",
            "GEAR_STATE,0",
            "GEAR_STATE,6",
            "POWER_MODE,0",
            "POWER_MODE,5",
            "CHARGING_STATE,0",
            "CHARGING_STATE,5",
            "CHARGE_PORT_DOOR_STATE,0",
            "FUEL_DOOR_STATE,3",
            "BATTERY_SOC,101",
            "BATTERY_SOC,-1",
            "FUEL_LEVEL_PERCENT,101",
            "TOTAL_RANGE,-1",
            "EV_RANGE,-1",
            "ODOMETER,-1",
            "VEHICLE_SPEED,-1",
            "VEHICLE_HEADING,3600",
            "VEHICLE_HEADING,-1",
            "TIRE_PRESSURE_FRONT_LEFT,1201",
            "TIRE_PRESSURE_FRONT_LEFT,-1",
            "LOCATION_LATITUDE,90000001",
            "LOCATION_LATITUDE,-90000001",
            "LOCATION_LONGITUDE,180000001",
            "LOCATION_ALTITUDE,100001",
            "LOCATION_ALTITUDE,-10001",
            "CLIMATE_STATE,1"
    })
    void invalidWireValues(String fieldCode, long raw) {
        assertThat(codec.encode(RemoteVehicleFieldCode.parse(fieldCode).orElseThrow(), raw)).isNull();
    }

    @Test
    @DisplayName("TC026-04 既有字段不回归：四窗 0..100、温度 0.1℃、未知字段/空值")
    void legacyFieldsUnchanged() {
        assertThat(codec.encode(RemoteVehicleFieldCode.WINDOW_FRONT_LEFT_POSITION, 0L)).isEqualTo("0");
        assertThat(codec.encode(RemoteVehicleFieldCode.WINDOW_REAR_RIGHT_POSITION, 100L)).isEqualTo("100");
        assertThat(codec.encode(RemoteVehicleFieldCode.WINDOW_REAR_RIGHT_POSITION, 101L)).isNull();
        assertThat(codec.encode(RemoteVehicleFieldCode.CLIMATE_TARGET_TEMP, 255L)).isEqualTo("25.5");
        // CR-027：座舱温度解冻为 P0（0.1℃、负值合法），目标温度仍为 P2 占位（保持旧编码不对外启用）
        assertThat(codec.encode(RemoteVehicleFieldCode.CLIMATE_CABIN_TEMP, 160L)).isEqualTo("16");
        assertThat(codec.encode(RemoteVehicleFieldCode.CLIMATE_CABIN_TEMP, -235L)).isEqualTo("-23.5");
        // CR-027：目标温度仍为 P2 占位，值域保持 wire 160..300（不随座舱温度解冻放宽）
        assertThat(codec.encode(RemoteVehicleFieldCode.CLIMATE_TARGET_TEMP, 155L)).isNull();
        assertThat(codec.encode(RemoteVehicleFieldCode.LOCK_STATE, null)).isNull();
        assertThat(codec.encode(null, 1L)).isNull();
    }

    @Test
    @DisplayName("TC026-01 对客解码：INT→Integer、DECIMAL→BigDecimal、ENUM→String")
    void decodeTypes() {
        assertThat(codec.decode(RemoteVehicleFieldCode.BATTERY_SOC, "88")).isEqualTo(88);
        assertThat(codec.decode(RemoteVehicleFieldCode.LOCATION_LATITUDE, "31.230416"))
                .isEqualTo(new BigDecimal("31.230416"));
        assertThat(codec.decode(RemoteVehicleFieldCode.TOTAL_RANGE, "123.4")).isEqualTo(new BigDecimal("123.4"));
        // CR-027：环境字段解码仍为 DECIMAL/INT 受控类型，原始 wire 缩放值不透出
        assertThat(codec.decode(RemoteVehicleFieldCode.OUTSIDE_TEMP, "-23.5"))
                .isEqualTo(new BigDecimal("-23.5"));
        assertThat(codec.decode(RemoteVehicleFieldCode.CABIN_AIR_QUALITY, "500")).isEqualTo(500);
        assertThat(codec.decode(RemoteVehicleFieldCode.CLIMATE_CABIN_TEMP, "85"))
                .isEqualTo(new BigDecimal("85"));
        assertThat(codec.decode(RemoteVehicleFieldCode.GEAR_STATE, "D")).isEqualTo("D");
        assertThat(codec.decode(RemoteVehicleFieldCode.BATTERY_SOC, "abc")).isNull();
        assertThat(codec.decode(RemoteVehicleFieldCode.LOCATION_LATITUDE, "")).isNull();
    }

    @Test
    @DisplayName("TC026-03 BigDecimal 定点换算：不允许出现科学计数法或多余尾零")
    void canonicalFormatting() {
        assertThat(codec.encode(RemoteVehicleFieldCode.ODOMETER, 1000L)).isEqualTo("100");
        assertThat(codec.encode(RemoteVehicleFieldCode.LOCATION_LATITUDE, 31000000L)).isEqualTo("31");
        assertThat(codec.encode(RemoteVehicleFieldCode.LOCATION_ALTITUDE, -10L)).isEqualTo("-1");
    }
}
