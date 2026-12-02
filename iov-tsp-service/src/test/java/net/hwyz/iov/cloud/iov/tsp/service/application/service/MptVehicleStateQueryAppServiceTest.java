package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateSnapshotResult;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehicleAuditRecord;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteCapabilityCatalog;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * MPT 快照查询编排测试（IOV-TSP-DSN-CR-026 TC026-06/08）。
 * <p>
 * 断言：只读（不落库、不新建操作）；VIN 非法 401112；审计含操作人/VIN/版本/字段数与位置返回标记，
 * 且<b>不含任何字段值或位置值</b>。
 *
 * @author hwyz_leo
 */
class MptVehicleStateQueryAppServiceTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final String OPERATOR = "mpt-admin";

    private static final Instant NOW = Instant.parse("2026-12-02T09:01:00Z");

    private static final Instant COLLECTED_AT = Instant.parse("2026-12-02T09:00:50Z");

    private VehicleStateSnapshotRepository snapshotRepository;

    private UserVehicleAuditRepository auditRepository;

    private MptVehicleStateQueryAppService service;

    @BeforeEach
    void setUp() {
        TspRemoteOperationProperties properties = new TspRemoteOperationProperties();
        VehicleFieldDictionary dictionary = new VehicleFieldDictionary("vss-fields-2");
        List<String> fields = List.of("LOCK_STATE", "LOCATION_LATITUDE", "BATTERY_SOC");
        RemoteCapabilityCatalogPolicy catalogPolicy = new RemoteCapabilityCatalogPolicy(
                new RemoteCapabilityCatalog("cap-v2", List.of("STATE_REFRESH", "FIND_VEHICLE"), fields,
                        List.of(), List.of("LOCK_STATE"), "vss-fields-2"), dictionary);
        snapshotRepository = mock(VehicleStateSnapshotRepository.class);
        auditRepository = mock(UserVehicleAuditRepository.class);
        RemoteOperationClock clock = new RemoteOperationClock(Clock.fixed(NOW, ZoneOffset.UTC));
        VehicleStateSnapshotQueryAppService queryAppService = new VehicleStateSnapshotQueryAppService(
                properties, catalogPolicy, dictionary, new FieldValueCodec(),
                new VehicleStateSnapshotPolicy(dictionary, Duration.ofMinutes(5)),
                new VehicleStateTestOverridePolicy(dictionary, catalogPolicy, Duration.ofMinutes(5)),
                snapshotRepository, mock(VehicleStateTestOverrideRepository.class), clock);
        service = new MptVehicleStateQueryAppService(queryAppService, auditRepository, clock);
    }

    @Test
    @DisplayName("TC026-08 MPT 查询审计：VSQ + 操作人/VIN/质量/位置标记/版本+字段数，无字段值")
    void auditContainsNoLocationValues() {
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID),
                stored("LOCATION_LATITUDE", "31.230416", VehicleFieldQuality.VALID)));

        VehicleStateSnapshotResult result = service.query(VIN, OPERATOR);

        assertThat(result.getOverallQuality()).isEqualTo(VehicleSnapshotOverallQuality.FRESH);
        ArgumentCaptor<UserVehicleAuditRecord> captor = ArgumentCaptor.forClass(UserVehicleAuditRecord.class);
        verify(auditRepository).insert(captor.capture());
        UserVehicleAuditRecord audit = captor.getValue();
        assertThat(audit.getAuditId()).startsWith("VSQ").hasSize(29);
        assertThat(audit.getBizType()).isEqualTo("VEHICLE_STATE_QUERY");
        assertThat(audit.getBizId()).isEqualTo(audit.getAuditId());
        assertThat(audit.getVin()).isEqualTo(VIN);
        assertThat(audit.getAccountId()).isEqualTo(OPERATOR);
        assertThat(audit.getOperatorSource()).isEqualTo("MPT");
        assertThat(audit.getReason()).isEqualTo("LOCATION_RETURNED");
        assertThat(audit.getToState()).isEqualTo("FRESH");
        assertThat(audit.getOccurredAt()).isEqualTo(NOW);
        assertThat(audit.getFactRef()).isEqualTo("snapshotVersion=v-20261202T090050000Z-base0001;fieldCount=3");
        assertThat(audit.getFactRef()).doesNotContain("31.230416").doesNotContain("LOCKED");
        verify(snapshotRepository, never()).insert(any());
        verify(snapshotRepository, never()).updateIfNotOlder(any(), any());
        verify(snapshotRepository, never()).updateSnapshotVersion(any(), any(), any());
    }

    @Test
    @DisplayName("TC026-08 无位置值：原因记 LOCATION_NOT_RETURNED（仍不记录字段值）")
    void auditWithoutLocation() {
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of(
                stored("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID)));

        service.query(VIN, OPERATOR);

        ArgumentCaptor<UserVehicleAuditRecord> captor = ArgumentCaptor.forClass(UserVehicleAuditRecord.class);
        verify(auditRepository).insert(captor.capture());
        assertThat(captor.getValue().getReason()).isEqualTo("LOCATION_NOT_RETURNED");
    }

    @Test
    @DisplayName("TC026-06 VIN 非法 → 401112，不查询、不写审计")
    void invalidVinRejected() {
        assertThatThrownBy(() -> service.query("bad-vin", OPERATOR))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401112"));
        verifyNoInteractions(snapshotRepository);
        verifyNoInteractions(auditRepository);
    }

    private VehicleStateField stored(String fieldCode, String value, VehicleFieldQuality quality) {
        return VehicleStateField.builder()
                .vin(VIN).fieldCode(fieldCode).value(value)
                .valueType("LOCK_STATE".equals(fieldCode) ? VehicleFieldValueType.ENUM
                        : "BATTERY_SOC".equals(fieldCode) ? VehicleFieldValueType.INT
                        : VehicleFieldValueType.DECIMAL)
                .quality(quality).source(VehicleFieldSource.VEHICLE_REPORT)
                .collectedAt(COLLECTED_AT).receivedAt(COLLECTED_AT).cloudTtlSeconds(60)
                .expiresAt(COLLECTED_AT.plusSeconds(60))
                .snapshotVersion("v-20261202T090050000Z-base0001").rowVersion(1)
                .build();
    }
}
