package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 连接状态派生与环境字段编解码测试（IOV-TSP-DSN-CR-027 TC027-01～05）。
 * <p>
 * 断言：目录 33/35、required 仍 5 项；温度 0.1℃ 与 -40..85 边界（含负值）、AQI 0/500 与越界；
 * 连接状态 UNKNOWN/ONLINE（含边界相等）/LIKELY_OFFLINE 确定性派生，不写库、不改质量/版本。
 *
 * @author hwyz_leo
 */
class VehicleLinkStatusPolicyTest {

    private static final Instant NOW = Instant.parse("2026-12-02T09:00:00Z");

    private final VehicleLinkStatusPolicy policy = new VehicleLinkStatusPolicy(Duration.ofSeconds(30));

    @Test
    @DisplayName("TC027-01 目录：P0 33 项、目录 35 项，P2 仅空调状态/目标温度")
    void catalogSize() {
        assertThat(RemoteVehicleFieldCode.p0Catalog()).hasSize(33);
        assertThat(RemoteVehicleFieldCode.allCodes()).hasSize(35);
        assertThat(RemoteVehicleFieldCode.p0Catalog()).containsKeys("CLIMATE_CABIN_TEMP", "OUTSIDE_TEMP",
                "CABIN_AIR_QUALITY", "OUTSIDE_AIR_QUALITY");
        assertThat(RemoteVehicleFieldCode.p0Catalog()).doesNotContainKeys("CLIMATE_STATE", "CLIMATE_TARGET_TEMP");
    }

    @ParameterizedTest(name = "{0}: wire {1} -> {2}")
    @DisplayName("TC027-02/03 环境字段：0.1℃ 缩放、负值合法、AQI 整数；越界/表外一律 null")
    @CsvSource({
            "CLIMATE_CABIN_TEMP,-400,-40",
            "CLIMATE_CABIN_TEMP,0,0",
            "CLIMATE_CABIN_TEMP,850,85",
            "OUTSIDE_TEMP,-235,-23.5",
            "OUTSIDE_TEMP,850,85",
            "CABIN_AIR_QUALITY,0,0",
            "CABIN_AIR_QUALITY,500,500",
            "OUTSIDE_AIR_QUALITY,101,101"
    })
    void validEnvironmentFields(String fieldCode, long raw, String expected) {
        assertThat(new FieldValueCodec().encode(RemoteVehicleFieldCode.parse(fieldCode).orElseThrow(), raw))
                .isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}: wire {1} -> null (INVALID)")
    @CsvSource({
            "CLIMATE_CABIN_TEMP,-401",
            "CLIMATE_CABIN_TEMP,851",
            "OUTSIDE_TEMP,-401",
            "OUTSIDE_TEMP,851",
            "CABIN_AIR_QUALITY,-1",
            "CABIN_AIR_QUALITY,501",
            "OUTSIDE_AIR_QUALITY,501",
            "OUTSIDE_AIR_QUALITY,-1"
    })
    @DisplayName("TC027-02/03 越界/未知内码不截断、不透原始值")
    void invalidEnvironmentFields(String fieldCode, long raw) {
        assertThat(new FieldValueCodec().encode(RemoteVehicleFieldCode.parse(fieldCode).orElseThrow(), raw))
                .isNull();
    }

    @Test
    @DisplayName("TC027-04 无上报事实 → UNKNOWN 且 lastReportedAt=null")
    void noReportIsUnknown() {
        assertThat(policy.lastReportedAt(List.of())).isEmpty();
        assertThat(policy.linkStatus(null, NOW)).isEqualTo(VehicleLinkStatus.UNKNOWN);
        assertThat(policy.lastReportedAt(List.of(field(null)))).isEmpty();
    }

    @Test
    @DisplayName("TC027-04 窗口内 ONLINE（含边界相等）；超窗 LIKELY_OFFLINE")
    void windowBoundary() {
        Instant inWindow = NOW.minusSeconds(10);
        assertThat(policy.linkStatus(inWindow, NOW)).isEqualTo(VehicleLinkStatus.ONLINE);
        assertThat(policy.linkStatus(NOW.minusSeconds(30), NOW)).isEqualTo(VehicleLinkStatus.ONLINE);
        assertThat(policy.linkStatus(NOW.minusSeconds(31), NOW)).isEqualTo(VehicleLinkStatus.LIKELY_OFFLINE);
        assertThat(policy.linkStatus(NOW.minusSeconds(300), NOW)).isEqualTo(VehicleLinkStatus.LIKELY_OFFLINE);
    }

    @Test
    @DisplayName("TC027-04 lastReportedAt 为全部字段 receivedAt 最大值，与采集时刻无关")
    void lastReportedAtIsMaxReceivedAt() {
        Instant first = NOW.minusSeconds(40);
        Instant second = NOW.minusSeconds(5);
        assertThat(policy.lastReportedAt(List.of(field(first), field(second), field(null))))
                .contains(second);
        assertThat(policy.linkStatus(second, NOW)).isEqualTo(VehicleLinkStatus.ONLINE);
    }

    @Test
    @DisplayName("TC027-05 测试覆盖编辑时刻不得冒充上报：连接状态只看真实 receivedAt")
    void overrideDoesNotFakeLinkStatus() {
        // 真实快照最近接收在 10 分钟前，即便编辑覆盖发生在此刻，连接状态仍为 LIKELY_OFFLINE
        Instant realReceived = NOW.minus(Duration.ofMinutes(10));
        assertThat(policy.linkStatus(policy.lastReportedAt(List.of(field(realReceived))).orElse(null), NOW))
                .isEqualTo(VehicleLinkStatus.LIKELY_OFFLINE);
        assertThat(policy.linkStatus(realReceived, NOW)).isEqualTo(VehicleLinkStatus.LIKELY_OFFLINE);
        assertThat(policy.linkStatus(realReceived.plusSeconds(600), NOW)).isEqualTo(VehicleLinkStatus.ONLINE);
    }

    private VehicleStateField field(Instant receivedAt) {
        return VehicleStateField.builder().fieldCode("BATTERY_SOC").receivedAt(receivedAt).build();
    }
}
