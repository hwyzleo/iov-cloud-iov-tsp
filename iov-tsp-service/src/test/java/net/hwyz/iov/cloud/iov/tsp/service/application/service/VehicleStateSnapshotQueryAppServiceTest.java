package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateFieldResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateSnapshotResult;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteCapabilityCatalog;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateTestOverride;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateSnapshotRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateTestOverrideRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.FieldValueCodec;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteCapabilityCatalogPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleFieldDictionary;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateSnapshotPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateTestOverridePolicy;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 共享快照读模型测试（IOV-TSP-DSN-CR-026 TC026-05/16/18/19）。
 * <p>
 * 覆盖：required 最小集与 FRESH/PARTIAL/UNKNOWN 派生；V23 覆盖按开关合并（关闭不查表）；
 * 覆盖字段 source=MPT_TEST 且整字段替换；旧 collectedAt 读侧派生 STALE；有效版本确定性；
 * 合并/投影不写 V22 主表与日志。
 *
 * @author hwyz_leo
 */
class VehicleStateSnapshotQueryAppServiceTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final Instant NOW = Instant.parse("2026-12-02T09:01:00Z");

    private static final Instant COLLECTED_AT = Instant.parse("2026-12-02T09:00:50Z");

    private TspRemoteOperationProperties properties;

    private VehicleStateSnapshotRepository snapshotRepository;

    private VehicleStateTestOverrideRepository testOverrideRepository;

    private VehicleStateSnapshotQueryAppService service;

    @BeforeEach
    void setUp() {
        properties = new TspRemoteOperationProperties();
        VehicleFieldDictionary dictionary = new VehicleFieldDictionary("vss-fields-2");
        List<String> fields = List.of("LOCK_STATE", "WINDOW_FRONT_LEFT_POSITION", "BATTERY_SOC", "GEAR_STATE",
                "LOCATION_LATITUDE", "VEHICLE_SPEED");
        RemoteCapabilityCatalogPolicy catalogPolicy = new RemoteCapabilityCatalogPolicy(
                new RemoteCapabilityCatalog("cap-v2", List.of("STATE_REFRESH", "FIND_VEHICLE"), fields,
                        List.of("FUEL_DOOR_STATE"),
                        List.of("LOCK_STATE", "WINDOW_FRONT_LEFT_POSITION"), "vss-fields-2"), dictionary);
        snapshotRepository = mock(VehicleStateSnapshotRepository.class);
        testOverrideRepository = mock(VehicleStateTestOverrideRepository.class);
        VehicleStateSnapshotPolicy snapshotPolicy = new VehicleStateSnapshotPolicy(dictionary, Duration.ofMinutes(5));
        service = new VehicleStateSnapshotQueryAppService(properties, catalogPolicy, dictionary,
                new FieldValueCodec(), snapshotPolicy,
                new VehicleStateTestOverridePolicy(dictionary, catalogPolicy, Duration.ofMinutes(5)),
                snapshotRepository, testOverrideRepository,
                new RemoteOperationClock(Clock.fixed(NOW, ZoneOffset.UTC)));
    }

    @Test
    @DisplayName("TC026-05 空快照：200 语义下 UNKNOWN + NOT_YET_REPORTED；不适用字段 UNSUPPORTED/NOT_SUPPORTED")
    void emptySnapshot() {
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of());
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of());

        VehicleStateSnapshotResult result = service.read(VIN);

        // CR-027：空快照连接状态 UNKNOWN、无最近上报时刻
        assertThat(result.getLinkStatus()).isEqualTo(VehicleLinkStatus.UNKNOWN);
        assertThat(result.getLastReportedAt()).isNull();
        assertThat(result.getOverallQuality()).isEqualTo(VehicleSnapshotOverallQuality.UNKNOWN);
        assertThat(result.getSnapshotVersion()).isNull();
        assertThat(result.getSnapshotAt()).isNull();
        assertThat(result.getIsRealtime()).isFalse();
        assertThat(result.getFields()).hasSize(7);
        assertThat(field(result, "BATTERY_SOC").getQuality()).isEqualTo(VehicleFieldQuality.UNKNOWN);
        assertThat(field(result, "BATTERY_SOC").getReasonCode()).isEqualTo("NOT_YET_REPORTED");
        assertThat(field(result, "FUEL_DOOR_STATE").getQuality()).isEqualTo(VehicleFieldQuality.UNSUPPORTED);
        assertThat(field(result, "FUEL_DOOR_STATE").getReasonCode()).isEqualTo("NOT_SUPPORTED");
        assertThat(result.getTestOverrideActive()).isFalse();
        assertThat(result.getTestOverrideEnabled()).isFalse();
    }

    @Test
    @DisplayName("TC026-05 required 最小集：全部 required VALID 且未过期 → FRESH；缺一项 → PARTIAL")
    void requiredMinimumSetDerivation() {
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of());
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID, COLLECTED_AT),
                stored("WINDOW_FRONT_LEFT_POSITION", "0", VehicleFieldQuality.VALID, COLLECTED_AT)));
        assertThat(service.read(VIN).getOverallQuality()).isEqualTo(VehicleSnapshotOverallQuality.FRESH);

        // 新增可选字段缺失不影响 FRESH（required 未被扩成 29 项）
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID, COLLECTED_AT),
                stored("WINDOW_FRONT_LEFT_POSITION", "0", VehicleFieldQuality.VALID, COLLECTED_AT),
                stored("BATTERY_SOC", "88", VehicleFieldQuality.VALID, COLLECTED_AT)));
        assertThat(service.read(VIN).getOverallQuality()).isEqualTo(VehicleSnapshotOverallQuality.FRESH);

        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID, COLLECTED_AT),
                stored("WINDOW_FRONT_LEFT_POSITION", "0", VehicleFieldQuality.UNKNOWN, COLLECTED_AT)));
        assertThat(service.read(VIN).getOverallQuality()).isEqualTo(VehicleSnapshotOverallQuality.PARTIAL);
    }

    @Test
    @DisplayName("TC026-16/18 覆盖合并：source=MPT_TEST、值/时间整字段替换、有效版本 test-、V22 零写入")
    void mergeOverrideIntoEffectiveView() {
        properties.getSnapshot().setTestOverrideEnabled(true);
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID, COLLECTED_AT),
                stored("WINDOW_FRONT_LEFT_POSITION", "0", VehicleFieldQuality.VALID, COLLECTED_AT),
                stored("BATTERY_SOC", "55", VehicleFieldQuality.VALID, COLLECTED_AT)));
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of(
                override("BATTERY_SOC", "88", VehicleFieldQuality.VALID, COLLECTED_AT, 60)));

        VehicleStateSnapshotResult result = service.read(VIN);

        VehicleStateFieldResult battery = field(result, "BATTERY_SOC");
        assertThat(battery.getValue()).isEqualTo(88);
        assertThat(battery.getSource()).isEqualTo(VehicleFieldSource.MPT_TEST);
        assertThat(battery.getQuality()).isEqualTo(VehicleFieldQuality.VALID);
        assertThat(battery.getExpiresAt()).isEqualTo(COLLECTED_AT.plusSeconds(60));
        assertThat(result.getTestOverrideActive()).isTrue();
        assertThat(result.getTestOverrideEnabled()).isTrue();
        assertThat(result.getSnapshotVersion()).startsWith("test-");
        // 未覆盖字段仍为真实来源
        assertThat(field(result, "LOCK_STATE").getSource()).isEqualTo(VehicleFieldSource.VEHICLE_REPORT);
        // 覆盖只影响有效视图，不写 V22 主表/日志
        verify(snapshotRepository, never()).insert(any());
        verify(snapshotRepository, never()).updateIfNotOlder(any(), any());
        verify(snapshotRepository, never()).updateSnapshotVersion(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("TC026-18 VALID+旧 collectedAt 派生 STALE/STALE_BEYOND_TTL；非 VALID 空值与原因码")
    void overrideQualityDerivation() {
        properties.getSnapshot().setTestOverrideEnabled(true);
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of());
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of(
                override("BATTERY_SOC", "88", VehicleFieldQuality.VALID,
                        Instant.parse("2026-12-02T08:00:00Z"), 60),
                override("GEAR_STATE", null, VehicleFieldQuality.INVALID, null, 60)));

        VehicleStateSnapshotResult result = service.read(VIN);

        VehicleStateFieldResult battery = field(result, "BATTERY_SOC");
        assertThat(battery.getQuality()).isEqualTo(VehicleFieldQuality.STALE);
        assertThat(battery.getReasonCode()).isEqualTo("STALE_BEYOND_TTL");
        VehicleStateFieldResult gear = field(result, "GEAR_STATE");
        assertThat(gear.getValue()).isNull();
        assertThat(gear.getQuality()).isEqualTo(VehicleFieldQuality.INVALID);
        assertThat(gear.getReasonCode()).isEqualTo("INVALID");
        // 有 VALID 事实但存在非 VALID 字段 → PARTIAL（字段级 STALE 已单独断言）
        assertThat(result.getOverallQuality()).isEqualTo(VehicleSnapshotOverallQuality.PARTIAL);
    }

    @Test
    @DisplayName("TC026-15 开关关闭：读取完全忽略 V23（不查表）、无覆盖元数据、版本为基础版本")
    void disabledSwitchIgnoresOverrides() {
        properties.getSnapshot().setTestOverrideEnabled(false);
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID, COLLECTED_AT)));
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of(
                override("BATTERY_SOC", "88", VehicleFieldQuality.VALID, COLLECTED_AT, 60)));

        VehicleStateSnapshotResult result = service.read(VIN);

        verifyNoInteractions(testOverrideRepository);
        assertThat(result.getTestOverrideActive()).isFalse();
        assertThat(result.getTestOverrideEnabled()).isFalse();
        assertThat(field(result, "BATTERY_SOC").getQuality()).isEqualTo(VehicleFieldQuality.UNKNOWN);
        assertThat(result.getSnapshotVersion()).isEqualTo("v-20261202T090050000Z-base0001");
    }

    @Test
    @DisplayName("TC026-19 覆盖期间真实上报推进基础版本：有效版本随基础版本变化；清除后立即回到真实值")
    void baseVersionAdvancesUnderOverride() {
        properties.getSnapshot().setTestOverrideEnabled(true);
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of(
                override("BATTERY_SOC", "88", VehicleFieldQuality.VALID, COLLECTED_AT, 60)));
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID, COLLECTED_AT)));
        String first = service.read(VIN).getSnapshotVersion();

        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "UNLOCKED", VehicleFieldQuality.VALID, COLLECTED_AT.plusSeconds(5),
                        "v-20261202T090055000Z-base0002")));
        String second = service.read(VIN).getSnapshotVersion();
        assertThat(second).startsWith("test-").isNotEqualTo(first);

        // 清除覆盖（V23 空）→ 展示最新真实值，原始历史未删除
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of());
        VehicleStateSnapshotResult cleared = service.read(VIN);
        assertThat(cleared.getTestOverrideActive()).isFalse();
        assertThat(cleared.getSnapshotVersion()).isEqualTo("v-20261202T090055000Z-base0002");
        assertThat(field(cleared, "LOCK_STATE").getValue()).isEqualTo("UNLOCKED");
        // CR-027：覆盖不伪造连接状态——真实 receivedAt（09:00:55Z）仍在窗口内 → ONLINE；清除后保持一致
        assertThat(cleared.getLinkStatus()).isEqualTo(VehicleLinkStatus.ONLINE);
        assertThat(cleared.getLastReportedAt()).isEqualTo(COLLECTED_AT.plusSeconds(5));
    }

    @Test
    @DisplayName("TC027-04 连接状态随最近上报时刻派生，不写库、不影响版本与质量")
    void linkStatusDerivedFromLastReceivedAt() {
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of());
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                        Instant.parse("2026-12-02T09:00:20Z")),
                stored("BATTERY_SOC", "88", VehicleFieldQuality.VALID, COLLECTED_AT)));
        VehicleStateSnapshotResult online = service.read(VIN);
        assertThat(online.getLinkStatus()).isEqualTo(VehicleLinkStatus.ONLINE);
        assertThat(online.getLastReportedAt()).isEqualTo(Instant.parse("2026-12-02T09:00:50Z"));

        // 同一快照重复读取：连接状态派生不改写质量与版本（确定性）
        VehicleStateSnapshotResult onlineAgain = service.read(VIN);
        assertThat(onlineAgain.getOverallQuality()).isEqualTo(online.getOverallQuality());
        assertThat(onlineAgain.getSnapshotVersion()).isEqualTo(online.getSnapshotVersion());

        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                        Instant.parse("2026-12-02T08:00:00Z")),
                stored("BATTERY_SOC", "88", VehicleFieldQuality.VALID,
                        Instant.parse("2026-12-02T08:00:00Z"))));
        VehicleStateSnapshotResult offline = service.read(VIN);
        assertThat(offline.getLinkStatus()).isEqualTo(VehicleLinkStatus.LIKELY_OFFLINE);
        assertThat(offline.getLastReportedAt()).isEqualTo(Instant.parse("2026-12-02T08:00:00Z"));
        // 连接状态是读侧元数据，不写库、不触发版本回写
        verify(snapshotRepository, never()).updateSnapshotVersion(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("TC027-05 覆盖开启时：编辑时刻不被当成上报，连接状态按真实快照 receivedAt 派生")
    void overrideDoesNotChangeLinkStatus() {
        properties.getSnapshot().setTestOverrideEnabled(true);
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID,
                        Instant.parse("2026-12-02T08:00:00Z"))));
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of(
                override("BATTERY_SOC", "88", VehicleFieldQuality.VALID, NOW, 60)));

        VehicleStateSnapshotResult result = service.read(VIN);

        assertThat(result.getLinkStatus()).isEqualTo(VehicleLinkStatus.LIKELY_OFFLINE);
        assertThat(result.getLastReportedAt()).isEqualTo(Instant.parse("2026-12-02T08:00:00Z"));
    }

    @Test
    @DisplayName("TC026-10/11 位置投影：仅四字段被裁剪，聚合质量/版本/时间不变；授权时原样返回")
    void locationPrivacyProjection() {
        when(testOverrideRepository.findByVin(VIN)).thenReturn(List.of());
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID, COLLECTED_AT),
                stored("WINDOW_FRONT_LEFT_POSITION", "0", VehicleFieldQuality.VALID, COLLECTED_AT),
                locationField("LOCATION_LATITUDE", "31.230416")));

        VehicleStateSnapshotResult granted = service.read(VIN);
        VehicleStateSnapshotResult masked = service.withLocationPrivacy(granted, false);

        assertThat(service.locationReturned(granted)).isTrue();
        assertThat(service.locationReturned(masked)).isFalse();
        VehicleStateFieldResult latitude = field(masked, "LOCATION_LATITUDE");
        assertThat(latitude.getValue()).isNull();
        assertThat(latitude.getQuality()).isEqualTo(VehicleFieldQuality.UNKNOWN);
        assertThat(latitude.getReasonCode()).isEqualTo("PRIVACY_NOT_GRANTED");
        assertThat(latitude.getValueType()).isEqualTo(VehicleFieldValueType.DECIMAL);
        assertThat(latitude.getUnit()).isEqualTo("DEGREE");
        assertThat(field(masked, "LOCK_STATE").getValue()).isEqualTo("LOCKED");
        assertThat(masked.getOverallQuality()).isEqualTo(granted.getOverallQuality());
        assertThat(masked.getSnapshotVersion()).isEqualTo(granted.getSnapshotVersion());
        assertThat(masked.getSnapshotAt()).isEqualTo(granted.getSnapshotAt());
        // 授权时原样返回
        assertThat(service.withLocationPrivacy(granted, true)).isSameAs(granted);
        verify(snapshotRepository, never()).updateSnapshotVersion(anyString(), anyString(), any());
    }

    private VehicleStateFieldResult field(VehicleStateSnapshotResult result, String fieldCode) {
        return result.getFields().stream().filter(field -> fieldCode.equals(field.getFieldCode()))
                .findFirst().orElseThrow();
    }

    private VehicleStateField stored(String fieldCode, String value, VehicleFieldQuality quality,
                                     Instant collectedAt) {
        return stored(fieldCode, value, quality, collectedAt, "v-20261202T090050000Z-base0001");
    }

    private VehicleStateField stored(String fieldCode, String value, VehicleFieldQuality quality,
                                     Instant collectedAt, String snapshotVersion) {
        return VehicleStateField.builder()
                .vin(VIN).fieldCode(fieldCode).value(value)
                .valueType(valueType(fieldCode)).quality(quality).source(VehicleFieldSource.VEHICLE_REPORT)
                .collectedAt(collectedAt).receivedAt(collectedAt).cloudTtlSeconds(60)
                .expiresAt(collectedAt.plusSeconds(60))
                .snapshotVersion(snapshotVersion).rowVersion(1)
                .build();
    }

    private VehicleStateField locationField(String fieldCode, String value) {
        return VehicleStateField.builder()
                .vin(VIN).fieldCode(fieldCode).value(value).valueType(VehicleFieldValueType.DECIMAL)
                .unit("DEGREE").quality(VehicleFieldQuality.VALID).source(VehicleFieldSource.VEHICLE_REPORT)
                .collectedAt(COLLECTED_AT).receivedAt(COLLECTED_AT).cloudTtlSeconds(60)
                .expiresAt(COLLECTED_AT.plusSeconds(60))
                .snapshotVersion("v-20261202T090050000Z-base0001").rowVersion(1)
                .build();
    }

    private VehicleFieldValueType valueType(String fieldCode) {
        if ("LOCK_STATE".equals(fieldCode) || "GEAR_STATE".equals(fieldCode)) {
            return VehicleFieldValueType.ENUM;
        }
        if ("BATTERY_SOC".equals(fieldCode) || "WINDOW_FRONT_LEFT_POSITION".equals(fieldCode)) {
            return VehicleFieldValueType.INT;
        }
        return VehicleFieldValueType.DECIMAL;
    }

    private VehicleStateTestOverride override(String fieldCode, String value, VehicleFieldQuality quality,
                                              Instant collectedAt, int ttlSeconds) {
        return VehicleStateTestOverride.builder()
                .vin(VIN).fieldCode(fieldCode).value(value).quality(quality)
                .collectedAt(collectedAt).receivedAt(NOW).cloudTtlSeconds(ttlSeconds).rowVersion(1)
                .build();
    }
}
