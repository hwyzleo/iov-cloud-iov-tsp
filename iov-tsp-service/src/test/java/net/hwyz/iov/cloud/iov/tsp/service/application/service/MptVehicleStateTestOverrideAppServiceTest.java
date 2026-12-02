package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.MptVehicleStateTestOverrideRequest;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateSnapshotResult;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehicleAuditRecord;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteCapabilityCatalog;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateTestOverride;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.UserVehicleAuditRepository;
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
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * MPT 测试覆盖编辑/清除编排测试（IOV-TSP-DSN-CR-026 TC026-15/16/19/21）。
 * <p>
 * 断言：开关默认关闭时编辑/清除 401206 且零写入；合法批量 upsert + 审计（前后版本/字段数/字段码，
 * 不含字段值/位置）；非法批量整批拒绝零写入且不写审计；清除只删测试数据并记 CLEAR 审计；
 * 全程不创建 RemoteOperation、不写快照日志。
 *
 * @author hwyz_leo
 */
class MptVehicleStateTestOverrideAppServiceTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final String OPERATOR = "mpt-admin";

    private static final Instant NOW = Instant.parse("2026-12-02T09:01:00Z");

    private static final Instant COLLECTED_AT = Instant.parse("2026-12-02T09:00:00Z");

    private TspRemoteOperationProperties properties;

    private VehicleStateSnapshotRepository snapshotRepository;

    private VehicleStateTestOverrideRepository testOverrideRepository;

    private UserVehicleAuditRepository auditRepository;

    private MptVehicleStateTestOverrideAppService service;

    @BeforeEach
    void setUp() {
        properties = new TspRemoteOperationProperties();
        VehicleFieldDictionary dictionary = new VehicleFieldDictionary("vss-fields-2");
        List<String> fields = new ArrayList<>(List.of("LOCK_STATE", "BATTERY_SOC", "GEAR_STATE",
                "LOCATION_LATITUDE"));
        RemoteCapabilityCatalogPolicy catalogPolicy = new RemoteCapabilityCatalogPolicy(
                new RemoteCapabilityCatalog("cap-v2", List.of("STATE_REFRESH", "FIND_VEHICLE"), fields,
                        List.of(), List.of("LOCK_STATE"), "vss-fields-2"), dictionary);
        snapshotRepository = mock(VehicleStateSnapshotRepository.class);
        testOverrideRepository = mock(VehicleStateTestOverrideRepository.class);
        auditRepository = mock(UserVehicleAuditRepository.class);
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(stored("LOCK_STATE", "LOCKED")));
        RemoteOperationClock clock = new RemoteOperationClock(Clock.fixed(NOW, ZoneOffset.UTC));
        VehicleStateSnapshotQueryAppService queryAppService = new VehicleStateSnapshotQueryAppService(
                properties, catalogPolicy, dictionary, new FieldValueCodec(),
                new VehicleStateSnapshotPolicy(dictionary, Duration.ofMinutes(5)),
                new VehicleStateTestOverridePolicy(dictionary, catalogPolicy, Duration.ofMinutes(5)),
                snapshotRepository, testOverrideRepository, clock);
        service = new MptVehicleStateTestOverrideAppService(properties, queryAppService,
                new VehicleStateTestOverridePolicy(dictionary, catalogPolicy, Duration.ofMinutes(5)),
                testOverrideRepository, auditRepository, clock);
    }

    @Test
    @DisplayName("TC026-15 开关关闭（默认 false）→ PATCH/DELETE 均 401206，零写入零审计")
    void switchDisabledRejected() {
        assertThatThrownBy(() -> service.patch(OPERATOR, VIN, request()))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401206"));
        assertThatThrownBy(() -> service.clear(OPERATOR, VIN))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401206"));
        verifyNoInteractions(testOverrideRepository);
        verifyNoInteractions(auditRepository);
    }

    @Test
    @DisplayName("TC026-16/21 合法批量：逐字段 upsert、有效视图生效、审计前后版本且无字段值")
    void patchUpsertsAndAudits() {
        enableTestOverride();
        // 编辑前读：无覆盖；编辑后读：本次两条覆盖生效
        when(testOverrideRepository.findByVin(VIN))
                .thenReturn(List.of())
                .thenReturn(List.of(
                        override("BATTERY_SOC", "88", VehicleFieldQuality.VALID),
                        override("LOCATION_LATITUDE", "31.230416", VehicleFieldQuality.VALID)));

        VehicleStateSnapshotResult result = service.patch(OPERATOR, VIN, request());

        verify(testOverrideRepository, org.mockito.Mockito.times(2)).upsert(any());
        assertThat(result.getTestOverrideActive()).isTrue();
        assertThat(result.getSnapshotVersion()).startsWith("test-");
        ArgumentCaptor<UserVehicleAuditRecord> captor = ArgumentCaptor.forClass(UserVehicleAuditRecord.class);
        verify(auditRepository).insert(captor.capture());
        UserVehicleAuditRecord audit = captor.getValue();
        assertThat(audit.getBizType()).isEqualTo("VEHICLE_STATE_TEST_EDIT");
        assertThat(audit.getBizId()).startsWith("VSE").hasSize(29);
        assertThat(audit.getAccountId()).isEqualTo(OPERATOR);
        assertThat(audit.getOperatorSource()).isEqualTo("MPT");
        assertThat(audit.getVin()).isEqualTo(VIN);
        assertThat(audit.getOccurredAt()).isEqualTo(NOW);
        assertThat(audit.getFactRef()).contains("overriddenFields=2").doesNotContain("BATTERY_SOC");
        // 审计不得包含测试字段值
        assertThat(audit.getFactRef()).doesNotContain("88").doesNotContain("31.230416");
        // 零真实快照写入、零快照日志
        verify(snapshotRepository, never()).insert(any());
        verify(snapshotRepository, never()).updateIfNotOlder(any(), any());
        verify(snapshotRepository, never()).updateSnapshotVersion(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("TC026-17 非法批量：整批拒绝且零写入零审计")
    void invalidBatchZeroWrite() {
        enableTestOverride();
        MptVehicleStateTestOverrideRequest invalid = MptVehicleStateTestOverrideRequest.builder()
                .fields(List.of(
                        MptVehicleStateTestOverrideRequest.Field.builder()
                                .fieldCode("BATTERY_SOC").value(88).quality("VALID")
                                .collectedAt(COLLECTED_AT.toString()).build(),
                        MptVehicleStateTestOverrideRequest.Field.builder()
                                .fieldCode("GEAR_STATE").value("X").quality("VALID")
                                .collectedAt(COLLECTED_AT.toString()).build()))
                .build();

        assertThatThrownBy(() -> service.patch(OPERATOR, VIN, invalid))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401204"));
        verifyNoInteractions(testOverrideRepository);
        verifyNoInteractions(auditRepository);
    }

    @Test
    @DisplayName("TC026-19/21 清除：物理删除本 VIN 测试行 + CLEAR 审计，原始快照与日志不动")
    void clearDeletesOverridesOnly() {
        enableTestOverride();
        when(testOverrideRepository.deleteByVin(VIN)).thenReturn(2);

        VehicleStateSnapshotResult result = service.clear(OPERATOR, VIN);

        verify(testOverrideRepository).deleteByVin(VIN);
        assertThat(result.getTestOverrideActive()).isFalse();
        ArgumentCaptor<UserVehicleAuditRecord> captor = ArgumentCaptor.forClass(UserVehicleAuditRecord.class);
        verify(auditRepository).insert(captor.capture());
        assertThat(captor.getValue().getBizType()).isEqualTo("VEHICLE_STATE_TEST_CLEAR");
        assertThat(captor.getValue().getBizId()).startsWith("VSE");
        verify(snapshotRepository, never()).insert(any());
        verify(snapshotRepository, never()).updateSnapshotVersion(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("TC026-15/17 VIN 非法 → 401112；字段目录外 → 401203；STALE 输入 → 401204")
    void validationContracts() {
        enableTestOverride();
        assertThatThrownBy(() -> service.patch(OPERATOR, "bad-vin", request()))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401112"));

        MptVehicleStateTestOverrideRequest outsideCatalogue = singleField("CLIMATE_STATE", "ON", "VALID", COLLECTED_AT);
        assertThatThrownBy(() -> service.patch(OPERATOR, VIN, outsideCatalogue))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401203"));

        MptVehicleStateTestOverrideRequest staleInput = singleField("BATTERY_SOC", 88, "STALE", COLLECTED_AT);
        assertThatThrownBy(() -> service.patch(OPERATOR, VIN, staleInput))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401204"));
    }

    private void enableTestOverride() {
        properties.getSnapshot().setTestOverrideEnabled(true);
    }

    private MptVehicleStateTestOverrideRequest request() {
        return MptVehicleStateTestOverrideRequest.builder()
                .fields(List.of(
                        MptVehicleStateTestOverrideRequest.Field.builder()
                                .fieldCode("BATTERY_SOC").value(88).quality("VALID")
                                .collectedAt(COLLECTED_AT.toString()).build(),
                        MptVehicleStateTestOverrideRequest.Field.builder()
                                .fieldCode("LOCATION_LATITUDE").value(31.230416).quality("VALID")
                                .collectedAt(COLLECTED_AT.toString()).build()))
                .build();
    }

    private MptVehicleStateTestOverrideRequest singleField(String fieldCode, Object value, String quality,
                                                           Instant collectedAt) {
        return MptVehicleStateTestOverrideRequest.builder()
                .fields(List.of(MptVehicleStateTestOverrideRequest.Field.builder()
                        .fieldCode(fieldCode).value(value).quality(quality)
                        .collectedAt(collectedAt == null ? null : collectedAt.toString()).build()))
                .build();
    }

    private VehicleStateTestOverride override(String fieldCode, String value, VehicleFieldQuality quality) {
        return VehicleStateTestOverride.builder()
                .vin(VIN).fieldCode(fieldCode).value(value).quality(quality)
                .collectedAt(COLLECTED_AT).receivedAt(NOW).cloudTtlSeconds(60).rowVersion(1)
                .build();
    }

    private VehicleStateField stored(String fieldCode, String value) {
        return VehicleStateField.builder()
                .vin(VIN).fieldCode(fieldCode).value(value).valueType(VehicleFieldValueType.ENUM)
                .quality(VehicleFieldQuality.VALID).source(VehicleFieldSource.VEHICLE_REPORT)
                .collectedAt(COLLECTED_AT).receivedAt(COLLECTED_AT).cloudTtlSeconds(60)
                .expiresAt(COLLECTED_AT.plusSeconds(600))
                .snapshotVersion("v-20261202T090000000Z-base0001").rowVersion(1)
                .build();
    }
}
