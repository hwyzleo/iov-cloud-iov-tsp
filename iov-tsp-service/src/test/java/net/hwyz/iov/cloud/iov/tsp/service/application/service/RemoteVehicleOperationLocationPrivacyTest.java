package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.PrivacyAuthorizationState;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldValueType;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.VehicleStateFieldVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.VehicleStateSnapshotVo;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.web.support.RemoteRateLimiter;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.PrivacyAuthorization;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehicleRelation;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteCapabilityCatalog;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationResultPushPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleSessionFactPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleWakePort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.PrivacyAuthorizationRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationEventRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationTargetRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.UserVehicleRelationRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateSnapshotLogRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateSnapshotRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateTestOverrideRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.FieldValueCodec;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteCapabilityCatalogPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteOperationRequestValidator;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteOperationStateMachine;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleFieldDictionary;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleReasonCodeMapper;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateSnapshotPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateTestOverridePolicy;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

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
 * 手机端同源返回与位置隐私投影测试（IOV-TSP-DSN-CR-026 TC026-09/10/11）。
 * <p>
 * 断言：无 ACTIVE 关系 → 401202 且不读快照；当前关系周期 {@code GPS_LOCATION=GRANTED} 才返回位置；
 * 缺失/DENIED/旧 relationId → 四位置字段 {@code value=null + UNKNOWN + PRIVACY_NOT_GRANTED} 且其他字段
 * 与聚合质量/版本不变；授权仓储异常 → 401206 fail-closed（不返回位置、不伪装未授权）。
 *
 * @author hwyz_leo
 */
class RemoteVehicleOperationLocationPrivacyTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final String ACCOUNT = "account-1";

    private static final String RELATION_ID = "REL-CURRENT";

    private static final Instant NOW = Instant.parse("2026-12-02T09:00:30Z");

    private static final Instant COLLECTED_AT = Instant.parse("2026-12-02T09:00:00Z");

    private TspRemoteOperationProperties properties;

    private VehicleStateSnapshotRepository snapshotRepository;

    private UserVehicleRelationRepository relationRepository;

    private PrivacyAuthorizationRepository privacyAuthorizationRepository;

    private VehicleStateTestOverrideRepository testOverrideRepository;

    private RemoteVehicleOperationAppService service;

    @BeforeEach
    void setUp() {
        properties = new TspRemoteOperationProperties();
        VehicleFieldDictionary dictionary = new VehicleFieldDictionary("vss-fields-2");
        List<String> fields = List.of("LOCK_STATE", "BATTERY_SOC", "LOCATION_LATITUDE", "LOCATION_LONGITUDE",
                "LOCATION_ALTITUDE", "VEHICLE_HEADING");
        RemoteCapabilityCatalogPolicy catalogPolicy = new RemoteCapabilityCatalogPolicy(
                new RemoteCapabilityCatalog("cap-v2", List.of("STATE_REFRESH", "FIND_VEHICLE"), fields,
                        List.of(), List.of("LOCK_STATE"), "vss-fields-2"), dictionary);
        snapshotRepository = mock(VehicleStateSnapshotRepository.class);
        relationRepository = mock(UserVehicleRelationRepository.class);
        privacyAuthorizationRepository = mock(PrivacyAuthorizationRepository.class);
        RemoteRateLimiter rateLimiter = mock(RemoteRateLimiter.class);
        when(rateLimiter.check(any(), anyString(), anyString(), any()))
                .thenReturn(RemoteRateLimiter.Decision.allowed());
        when(relationRepository.findActiveByAccountAndVin(ACCOUNT, VIN)).thenReturn(Optional.of(
                UserVehicleRelation.builder().accountId(ACCOUNT).vin(VIN).relationId(RELATION_ID)
                        .state("ACTIVE").build()));
        when(snapshotRepository.findByVin(VIN)).thenReturn(snapshotFields());

        RemoteOperationClock clock = new RemoteOperationClock(Clock.fixed(NOW, ZoneOffset.UTC));
        VehicleStateSnapshotPolicy snapshotPolicy = new VehicleStateSnapshotPolicy(dictionary, Duration.ofMinutes(5));
        testOverrideRepository = mock(VehicleStateTestOverrideRepository.class);
        VehicleStateSnapshotQueryAppService queryAppService = new VehicleStateSnapshotQueryAppService(
                properties, catalogPolicy, dictionary, new FieldValueCodec(), snapshotPolicy,
                new VehicleStateTestOverridePolicy(dictionary, catalogPolicy, Duration.ofMinutes(5)),
                snapshotRepository, testOverrideRepository, clock);
        service = new RemoteVehicleOperationAppService(properties,
                new RemoteOperationRequestValidator(catalogPolicy, 8, 32), catalogPolicy,
                new RemoteOperationStateMachine(new VehicleReasonCodeMapper()), snapshotPolicy, dictionary,
                new FieldValueCodec(), mock(RemoteOperationRepository.class),
                mock(RemoteOperationEventRepository.class), mock(RemoteOperationTargetRepository.class),
                snapshotRepository, mock(VehicleStateSnapshotLogRepository.class), relationRepository,
                mock(VehicleSessionFactPort.class), mock(VehicleWakePort.class),
                mock(RemoteOperationDispatchPort.class), mock(RemoteOperationResultPushPort.class),
                rateLimiter, clock, new VehicleReasonCodeMapper(), queryAppService,
                privacyAuthorizationRepository);
    }

    @Test
    @DisplayName("无 ACTIVE 关系 → 401202，且不查询、不返回任何快照")
    void noActiveRelationRejected() {
        when(relationRepository.findActiveByAccountAndVin(ACCOUNT, VIN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.status(ACCOUNT, VIN))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401202"));
        verify(snapshotRepository, never()).findByVin(anyString());
    }

    @Test
    @DisplayName("当前关系周期 GPS_LOCATION=GRANTED → 返回位置四字段实际值，聚合质量 FRESH")
    void grantedReturnsLocation() {
        when(privacyAuthorizationRepository.find(ACCOUNT, VIN, RELATION_ID, "GPS_LOCATION"))
                .thenReturn(Optional.of(authorization(PrivacyAuthorizationState.GRANTED)));

        VehicleStateSnapshotVo vo = service.status(ACCOUNT, VIN);

        assertThat(vo.getOverallQuality()).isEqualTo(VehicleSnapshotOverallQuality.FRESH);
        assertThat(vo.getIsRealtime()).isFalse();
        // CR-027：mobile 元数据为 Instant（ISO-8601 带 Z），最近上报取 receivedAt 最大值
        assertThat(vo.getLinkStatus()).isEqualTo(
                net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus.ONLINE);
        assertThat(vo.getLastReportedAt()).isEqualTo(COLLECTED_AT);
        assertThat(location(vo, "LOCATION_LATITUDE").getValue()).isEqualTo(new BigDecimal("31.230416"));
        assertThat(location(vo, "LOCATION_LONGITUDE").getValue()).isEqualTo(new BigDecimal("121.473701"));
        assertThat(location(vo, "LOCATION_ALTITUDE").getValue()).isEqualTo(new BigDecimal("12.5"));
        assertThat(location(vo, "VEHICLE_HEADING").getValue()).isEqualTo(new BigDecimal("359.9"));
        assertThat(location(vo, "LOCATION_LATITUDE").getQuality()).isEqualTo(VehicleFieldQuality.VALID);
        assertThat(location(vo, "LOCATION_LATITUDE").getSource()).isEqualTo(VehicleFieldSource.VEHICLE_REPORT);
    }

    @Test
    @DisplayName("未授权/DENIED/旧关系周期 → 位置四字段隐私投影，其他字段与质量/版本不变且不落库")
    void deniedProjectsLocationOnly() {
        when(privacyAuthorizationRepository.find(ACCOUNT, VIN, RELATION_ID, "GPS_LOCATION"))
                .thenReturn(Optional.of(authorization(PrivacyAuthorizationState.GRANTED)));
        VehicleStateSnapshotVo granted = service.status(ACCOUNT, VIN);

        when(privacyAuthorizationRepository.find(ACCOUNT, VIN, RELATION_ID, "GPS_LOCATION"))
                .thenReturn(Optional.of(authorization(PrivacyAuthorizationState.DENIED)));
        VehicleStateSnapshotVo denied = service.status(ACCOUNT, VIN);

        for (String fieldCode : List.of("LOCATION_LATITUDE", "LOCATION_LONGITUDE", "LOCATION_ALTITUDE",
                "VEHICLE_HEADING")) {
            VehicleStateFieldVo field = location(denied, fieldCode);
            assertThat(field.getValue()).isNull();
            assertThat(field.getSource()).isNull();
            assertThat(field.getCollectedAt()).isNull();
            assertThat(field.getReceivedAt()).isNull();
            assertThat(field.getExpiresAt()).isNull();
            assertThat(field.getQuality()).isEqualTo(VehicleFieldQuality.UNKNOWN);
            assertThat(field.getReasonCode()).isEqualTo("PRIVACY_NOT_GRANTED");
            // 权限不等于车型不支持：字段码/类型/单位保留
            assertThat(field.getValueType()).isEqualTo(VehicleFieldValueType.DECIMAL);
        }
        assertThat(find(denied, "LOCK_STATE").getValue()).isEqualTo("LOCKED");
        assertThat(find(denied, "BATTERY_SOC").getValue()).isEqualTo(88);
        // 聚合质量/版本/时间基于裁剪前的车端事实，不随授权变化
        assertThat(denied.getOverallQuality()).isEqualTo(granted.getOverallQuality());
        assertThat(denied.getSnapshotVersion()).isEqualTo(granted.getSnapshotVersion());
        assertThat(denied.getSnapshotAt()).isEqualTo(granted.getSnapshotAt());
        assertThat(denied.getOldestCollectedAt()).isEqualTo(granted.getOldestCollectedAt());
        // 裁剪不是写入：不落库、不改版本
        verify(snapshotRepository, never()).updateSnapshotVersion(anyString(), anyString(), any());
        verify(snapshotRepository, never()).insert(any());
        verify(snapshotRepository, never()).updateIfNotOlder(any(), any());
    }

    @Test
    @DisplayName("旧 relationId 授权不泄露新关系位置：按当前 relationId 查不到视为未授权")
    void legacyRelationAuthorizationNotUsed() {
        when(privacyAuthorizationRepository.find(ACCOUNT, VIN, RELATION_ID, "GPS_LOCATION"))
                .thenReturn(Optional.empty());
        when(privacyAuthorizationRepository.find(ACCOUNT, VIN, "REL-OLD", "GPS_LOCATION"))
                .thenReturn(Optional.of(authorization(PrivacyAuthorizationState.GRANTED)));

        VehicleStateSnapshotVo vo = service.status(ACCOUNT, VIN);

        assertThat(location(vo, "LOCATION_LATITUDE").getValue()).isNull();
        assertThat(location(vo, "LOCATION_LATITUDE").getReasonCode()).isEqualTo("PRIVACY_NOT_GRANTED");
    }

    @Test
    @DisplayName("授权仓储异常 → 401206 fail-closed：不返回位置，也不伪记为未授权")
    void authorizationFailureFailsClosed() {
        when(privacyAuthorizationRepository.find(ACCOUNT, VIN, RELATION_ID, "GPS_LOCATION"))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> service.status(ACCOUNT, VIN))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401206"));
    }

    @Test
    @DisplayName("测试覆盖关闭时读模型不得查询 V23 覆盖表")
    void testOverrideDisabledDoesNotReadV23() {
        properties.getSnapshot().setTestOverrideEnabled(false);
        when(privacyAuthorizationRepository.find(ACCOUNT, VIN, RELATION_ID, "GPS_LOCATION"))
                .thenReturn(Optional.of(authorization(PrivacyAuthorizationState.GRANTED)));

        service.status(ACCOUNT, VIN);

        verifyNoInteractions(testOverrideRepository);
    }

    private PrivacyAuthorization authorization(PrivacyAuthorizationState state) {
        return PrivacyAuthorization.builder()
                .accountId(ACCOUNT).vin(VIN).relationId(RELATION_ID)
                .authorizationItem("GPS_LOCATION").state(state).build();
    }

    private List<VehicleStateField> snapshotFields() {
        return List.of(
                field("LOCK_STATE", "LOCKED", VehicleFieldQuality.VALID, VehicleFieldValueType.ENUM, null),
                field("BATTERY_SOC", "88", VehicleFieldQuality.VALID, VehicleFieldValueType.INT, "PERCENT"),
                field("LOCATION_LATITUDE", "31.230416", VehicleFieldQuality.VALID,
                        VehicleFieldValueType.DECIMAL, "DEGREE"),
                field("LOCATION_LONGITUDE", "121.473701", VehicleFieldQuality.VALID,
                        VehicleFieldValueType.DECIMAL, "DEGREE"),
                field("LOCATION_ALTITUDE", "12.5", VehicleFieldQuality.VALID,
                        VehicleFieldValueType.DECIMAL, "METER"),
                field("VEHICLE_HEADING", "359.9", VehicleFieldQuality.VALID,
                        VehicleFieldValueType.DECIMAL, "DEGREE"));
    }

    private VehicleStateField field(String fieldCode, String value, VehicleFieldQuality quality,
                                    VehicleFieldValueType valueType, String unit) {
        return VehicleStateField.builder()
                .vin(VIN).fieldCode(fieldCode).value(value).valueType(valueType).unit(unit)
                .quality(quality).source(VehicleFieldSource.VEHICLE_REPORT)
                .collectedAt(COLLECTED_AT).receivedAt(COLLECTED_AT)
                .cloudTtlSeconds(60).expiresAt(COLLECTED_AT.plusSeconds(60))
                .snapshotVersion("v-20261202T090000000Z-abcdef12").rowVersion(1)
                .build();
    }

    private VehicleStateFieldVo find(VehicleStateSnapshotVo vo, String fieldCode) {
        return vo.getFields().stream().filter(field -> fieldCode.equals(field.getFieldCode()))
                .findFirst().orElseThrow();
    }

    private VehicleStateFieldVo location(VehicleStateSnapshotVo vo, String fieldCode) {
        return find(vo, fieldCode);
    }
}
