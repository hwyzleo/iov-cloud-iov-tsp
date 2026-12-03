package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.MptVehicleStateTestOverrideRequest;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteCapabilityCatalog;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateTestOverride;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 测试覆盖策略测试（IOV-TSP-DSN-CR-026 TC026-17/18）。
 * <p>
 * 覆盖：全字段值域校验（字符串数字/浮点/精度/枚举大小写/越界/未来时间/重复字段/P2/目录外）
 * 整批拒绝零写入；VALID+旧 collectedAt 派生 STALE；三种非 VALID 空值与原因码；有效版本确定性重算。
 *
 * @author hwyz_leo
 */
class VehicleStateTestOverridePolicyTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final Instant NOW = Instant.parse("2026-12-02T09:00:00Z");

    private static final String COLLECTED = "2026-12-02T08:59:00Z";

    private VehicleStateTestOverridePolicy policy;

    @BeforeEach
    void setUp() {
        VehicleFieldDictionary dictionary = new VehicleFieldDictionary("vss-fields-2");
        List<String> fields = new ArrayList<>(RemoteVehicleFieldCode.p0Catalog().keySet());
        RemoteCapabilityCatalogPolicy catalogPolicy = new RemoteCapabilityCatalogPolicy(
                new RemoteCapabilityCatalog("cap-v2", List.of("STATE_REFRESH", "FIND_VEHICLE"), fields,
                        List.of("FUEL_DOOR_STATE"), List.of("LOCK_STATE", "WINDOW_FRONT_LEFT_POSITION",
                        "WINDOW_FRONT_RIGHT_POSITION", "WINDOW_REAR_LEFT_POSITION",
                        "WINDOW_REAR_RIGHT_POSITION"), "vss-fields-2"), dictionary);
        policy = new VehicleStateTestOverridePolicy(dictionary, catalogPolicy, Duration.ofMinutes(5));
    }

    @Test
    @DisplayName("TC026-17 合法批量：受控值规范化、TTL 固定、receivedAt 取编辑时刻")
    void validBatch() {
        List<VehicleStateTestOverride> overrides = policy.validate(VIN, List.of(
                field("BATTERY_SOC", 88, "VALID", COLLECTED),
                field("GEAR_STATE", "D", "VALID", COLLECTED),
                field("LOCATION_LATITUDE", 31.230416, "VALID", COLLECTED),
                field("TOTAL_RANGE", 1234, "VALID", COLLECTED),
                field("WINDOW_FRONT_LEFT_POSITION", null, "UNKNOWN", null)
        ), NOW, code -> 60);

        assertThat(overrides).hasSize(5);
        assertThat(overrides.get(0).getValue()).isEqualTo("88");
        assertThat(overrides.get(0).getReceivedAt()).isEqualTo(NOW);
        assertThat(overrides.get(0).getCloudTtlSeconds()).isEqualTo(60);
        assertThat(overrides.get(1).getValue()).isEqualTo("D");
        assertThat(overrides.get(2).getValue()).isEqualTo("31.230416");
        // 整数 1234 视为 1234.0 km（一位小数），不丢精度
        assertThat(overrides.get(3).getValue()).isEqualTo("1234");
        assertThat(overrides.get(4).getQuality()).isEqualTo(VehicleFieldQuality.UNKNOWN);
        assertThat(overrides.get(4).getValue()).isNull();
    }

    @Test
    @DisplayName("TC026-17 字符串数字/浮点/枚举大小写/精度/越界/未来时间/重复/P2/目录外 → 整批拒绝")
    void invalidBatchRejected() {
        assertParamInvalid(field("BATTERY_SOC", "88", "VALID", COLLECTED));
        assertParamInvalid(field("BATTERY_SOC", 88.0, "VALID", COLLECTED));
        assertParamInvalid(field("GEAR_STATE", "d", "VALID", COLLECTED));
        assertParamInvalid(field("TOTAL_RANGE", 12.34, "VALID", COLLECTED));
        assertParamInvalid(field("LOCATION_LATITUDE", 31.1234567, "VALID", COLLECTED));
        assertParamInvalid(field("BATTERY_SOC", 101, "VALID", COLLECTED));
        assertParamInvalid(field("BATTERY_SOC", -1, "VALID", COLLECTED));
        assertParamInvalid(field("BATTERY_SOC", 88, "VALID", "2026-12-02T09:10:00Z"));
        assertParamInvalid(field("BATTERY_SOC", 88, "VALID", "2026-12-02T09:00:00"));
        assertParamInvalid(field("BATTERY_SOC", 88, "STALE", COLLECTED));
        assertParamInvalid(field("BATTERY_SOC", 88, "UNKNOWN", COLLECTED));
        assertParamInvalid(field("BATTERY_SOC", null, "VALID", COLLECTED));
        assertParamInvalid(field("BATTERY_SOC", 88, "INVALID", COLLECTED));
        assertParamInvalid(field("BATTERY_SOC", 88, "UNKNOWN", null));
    }

    @Test
    @DisplayName("TC026-17 P2 占位/目录外/重复/空批次 → 401203 或 401204")
    void catalogueBoundaries() {
        assertError(field("CLIMATE_STATE", "ON", "VALID", COLLECTED), "401203");
        assertError(field("TIRE_TEMPERATURE_FL", 30, "VALID", COLLECTED), "401203");
        assertError(field("BATTERY_SOC", 88, "VALID", COLLECTED),
                field("BATTERY_SOC", 90, "UNKNOWN", null), "401204");
        assertThatThrownBy(() -> policy.validate(VIN, List.of(), NOW, code -> 60))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401204"));
        assertThatThrownBy(() -> policy.validate(VIN, null, NOW, code -> 60))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401204"));
    }

    @Test
    @DisplayName("TC027-08 环境字段值域：温度 -40.0..85.0、AQI 整数 0..500；越界/小数整批拒绝")
    void environmentFieldRange() {
        List<VehicleStateTestOverride> accepted = policy.validate(VIN, List.of(
                field("CLIMATE_CABIN_TEMP", -40.0, "VALID", COLLECTED),
                field("OUTSIDE_TEMP", 85.0, "VALID", COLLECTED),
                field("CABIN_AIR_QUALITY", 0, "VALID", COLLECTED),
                field("OUTSIDE_AIR_QUALITY", 500, "VALID", COLLECTED)), NOW, code -> 60);
        assertThat(accepted).hasSize(4);
        assertThat(new BigDecimal(accepted.get(0).getValue())).isEqualByComparingTo("-40.0");
        assertThat(new BigDecimal(accepted.get(1).getValue())).isEqualByComparingTo("85.0");
        assertThat(accepted.get(2).getValue()).isEqualTo("0");
        assertThat(accepted.get(3).getValue()).isEqualTo("500");

        // 越界、AQI 小数/负数一律 401204（与后端 FieldValueCodec 同值域）
        assertParamInvalid(field("CLIMATE_CABIN_TEMP", -40.1, "VALID", COLLECTED));
        assertParamInvalid(field("CLIMATE_CABIN_TEMP", 85.1, "VALID", COLLECTED));
        assertParamInvalid(field("OUTSIDE_TEMP", -40.1, "VALID", COLLECTED));
        assertParamInvalid(field("OUTSIDE_TEMP", 85.1, "VALID", COLLECTED));
        assertParamInvalid(field("CABIN_AIR_QUALITY", -1, "VALID", COLLECTED));
        assertParamInvalid(field("CABIN_AIR_QUALITY", 501, "VALID", COLLECTED));
        assertParamInvalid(field("OUTSIDE_AIR_QUALITY", 501, "VALID", COLLECTED));
        assertParamInvalid(field("OUTSIDE_AIR_QUALITY", 1.5, "VALID", COLLECTED));
    }

    @Test
    @DisplayName("TC026-17 能力不支持字段只允许 UNSUPPORTED；请求 VALID → 401203")
    void unsupportedCapabilityField() {
        List<VehicleStateTestOverride> overrides = policy.validate(VIN, List.of(
                field("FUEL_DOOR_STATE", null, "UNSUPPORTED", null)), NOW, code -> 60);
        assertThat(overrides.get(0).getQuality()).isEqualTo(VehicleFieldQuality.UNSUPPORTED);

        assertError(field("FUEL_DOOR_STATE", "OPEN", "VALID", COLLECTED), "401203");
        assertError(field("FUEL_DOOR_STATE", null, "UNKNOWN", null), "401203");
    }

    @Test
    @DisplayName("TC026-18 非 VALID 原因码：INVALID/UNSUPPORTED/UNKNOWN → 对应字段级原因")
    void reasonCodes() {
        assertThat(policy.reasonCode(VehicleFieldQuality.INVALID)).isEqualTo("INVALID");
        assertThat(policy.reasonCode(VehicleFieldQuality.UNSUPPORTED)).isEqualTo("NOT_SUPPORTED");
        assertThat(policy.reasonCode(VehicleFieldQuality.UNKNOWN)).isEqualTo("NOT_YET_REPORTED");
        assertThat(policy.reasonCode(VehicleFieldQuality.VALID)).isNull();
    }

    @Test
    @DisplayName("TC026-18 有效字段：source=MPT_TEST、expiresAt=collectedAt+固定TTL、旧值读侧派生 STALE")
    void effectiveFieldProjection() {
        VehicleStateTestOverride override = override("BATTERY_SOC", "88", VehicleFieldQuality.VALID,
                Instant.parse("2026-12-02T08:50:00Z"), 60);
        VehicleStateField field = policy.toEffectiveField(override, NOW);

        assertThat(field.getSource()).isEqualTo(VehicleFieldSource.MPT_TEST);
        assertThat(field.getExpiresAt()).isEqualTo(Instant.parse("2026-12-02T08:51:00Z"));
        assertThat(field.getQuality()).isEqualTo(VehicleFieldQuality.VALID);
        assertThat(field.displayQuality(NOW)).isEqualTo(VehicleFieldQuality.STALE);

        VehicleStateField invalid = policy.toEffectiveField(
                override("BATTERY_SOC", null, VehicleFieldQuality.INVALID, null, 60), NOW);
        assertThat(invalid.getExpiresAt()).isNull();
        assertThat(invalid.getReasonCode()).isEqualTo("INVALID");
    }

    @Test
    @DisplayName("TC026-18 有效版本：无覆盖等于基础版本；有覆盖 test-+16位、随值/时间变化且可重复")
    void effectiveVersion() {
        assertThat(policy.effectiveVersion(VIN, "v-1", List.of())).isEqualTo("v-1");
        assertThat(policy.effectiveVersion(VIN, null, List.of())).isNull();

        VehicleStateTestOverride first = override("BATTERY_SOC", "88", VehicleFieldQuality.VALID,
                Instant.parse("2026-12-02T08:59:00Z"), 60);
        String version = policy.effectiveVersion(VIN, "v-1", List.of(first));
        assertThat(version).startsWith("test-").hasSize("test-".length() + 16);
        assertThat(policy.effectiveVersion(VIN, "v-1", List.of(first))).isEqualTo(version);

        VehicleStateTestOverride changed = override("BATTERY_SOC", "87", VehicleFieldQuality.VALID,
                Instant.parse("2026-12-02T08:59:00Z"), 60);
        assertThat(policy.effectiveVersion(VIN, "v-1", List.of(changed))).isNotEqualTo(version);
        // 字段顺序不影响确定性
        VehicleStateTestOverride second = override("GEAR_STATE", "D", VehicleFieldQuality.VALID,
                Instant.parse("2026-12-02T08:59:00Z"), 60);
        assertThat(policy.effectiveVersion(VIN, "v-1", List.of(first, second)))
                .isEqualTo(policy.effectiveVersion(VIN, "v-1", List.of(second, first)));
    }

    private void assertParamInvalid(MptVehicleStateTestOverrideRequest.Field field) {
        assertError(field, "401204");
    }

    private void assertError(MptVehicleStateTestOverrideRequest.Field field, String expectedCode) {
        assertThatThrownBy(() -> policy.validate(VIN, List.of(field), NOW, code -> 60))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo(expectedCode));
    }

    private void assertError(MptVehicleStateTestOverrideRequest.Field first,
                             MptVehicleStateTestOverrideRequest.Field second, String expectedCode) {
        assertThatThrownBy(() -> policy.validate(VIN, List.of(first, second), NOW, code -> 60))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo(expectedCode));
    }

    private MptVehicleStateTestOverrideRequest.Field field(String fieldCode, Object value, String quality,
                                                           String collectedAt) {
        return MptVehicleStateTestOverrideRequest.Field.builder()
                .fieldCode(fieldCode).value(value).quality(quality).collectedAt(collectedAt).build();
    }

    private VehicleStateTestOverride override(String fieldCode, String value, VehicleFieldQuality quality,
                                              Instant collectedAt, int ttlSeconds) {
        return VehicleStateTestOverride.builder()
                .vin(VIN).fieldCode(fieldCode).value(value).quality(quality)
                .collectedAt(collectedAt).receivedAt(NOW).cloudTtlSeconds(ttlSeconds).rowVersion(1)
                .build();
    }
}
