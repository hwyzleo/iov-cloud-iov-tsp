package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteWakeState;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.CreateRemoteOperationRequest;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.RefreshVehicleStateRequest;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationAcceptedVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.VehicleStateFieldVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.VehicleStateSnapshotVo;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.web.support.RemoteRateLimiter;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationConflictException;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteRateLimitedException;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationCanonicalJson;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationDigestInput;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation.UserVehicleRelation;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteCapabilityCatalog;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperation;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEvent;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEventType;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationResultPushPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleSessionFactPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleWakePort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationEventRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationTargetRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.PrivacyAuthorizationRepository;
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
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 受理/查询/快照编排测试（IOV-TSP-DSN-CR-023 TC023-01/05/09/11/12）。
 * <p>
 * 覆盖：幂等回放（不新建、不计数）、同键异内容 401110、同 VIN 互斥 401205、
 * 限流 701003（不创建操作）、P1/P2 401203、离线桩 FAILED + WAKE_NOT_SUPPORTED、
 * 快照读取不建操作且 {@code isRealtime=false}。
 *
 * @author hwyz_leo
 */
class RemoteVehicleOperationAppServiceTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final String ACCOUNT = "account-1";

    private static final String KEY = "8f14e45f-ceea-467f-a8d1-1a2b3c4d5e6f";

    private static final Instant NOW = Instant.parse("2026-11-30T07:50:00Z");

    private TspRemoteOperationProperties properties;

    private RemoteOperationRepository operationRepository;

    private RemoteOperationEventRepository eventRepository;

    private RemoteOperationTargetRepository targetRepository;

    private VehicleStateSnapshotRepository snapshotRepository;

    private VehicleStateSnapshotLogRepository snapshotLogRepository;

    private UserVehicleRelationRepository relationRepository;

    private VehicleSessionFactPort sessionFactPort;

    private VehicleWakePort wakePort;

    private RemoteOperationDispatchPort dispatchPort;

    private RemoteOperationResultPushPort resultPushPort;

    private RemoteRateLimiter rateLimiter;

    private VehicleStateTestOverrideRepository testOverrideRepository;

    private PrivacyAuthorizationRepository privacyAuthorizationRepository;

    private RemoteVehicleOperationAppService service;

    @BeforeEach
    void setUp() {
        properties = new TspRemoteOperationProperties();
        VehicleFieldDictionary dictionary = new VehicleFieldDictionary("vss-fields-1");
        RemoteCapabilityCatalogPolicy catalogPolicy = new RemoteCapabilityCatalogPolicy(
                new RemoteCapabilityCatalog("cap-v1", List.of("STATE_REFRESH", "FIND_VEHICLE"),
                        List.of("LOCK_STATE", "WINDOW_FRONT_LEFT_POSITION", "WINDOW_FRONT_RIGHT_POSITION",
                                "WINDOW_REAR_LEFT_POSITION", "WINDOW_REAR_RIGHT_POSITION"),
                        List.of(), List.of("LOCK_STATE", "WINDOW_FRONT_LEFT_POSITION",
                        "WINDOW_FRONT_RIGHT_POSITION", "WINDOW_REAR_LEFT_POSITION",
                        "WINDOW_REAR_RIGHT_POSITION"), "vss-fields-1"), dictionary);
        operationRepository = mock(RemoteOperationRepository.class);
        eventRepository = mock(RemoteOperationEventRepository.class);
        targetRepository = mock(RemoteOperationTargetRepository.class);
        snapshotRepository = mock(VehicleStateSnapshotRepository.class);
        snapshotLogRepository = mock(VehicleStateSnapshotLogRepository.class);
        relationRepository = mock(UserVehicleRelationRepository.class);
        sessionFactPort = mock(VehicleSessionFactPort.class);
        wakePort = mock(VehicleWakePort.class);
        dispatchPort = mock(RemoteOperationDispatchPort.class);
        resultPushPort = mock(RemoteOperationResultPushPort.class);
        when(resultPushPort.push(any())).thenReturn(RemoteOperationResultPushPort.PushReceipt.ofAccepted());
        rateLimiter = mock(RemoteRateLimiter.class);
        when(rateLimiter.check(any(), anyString(), anyString(), any()))
                .thenReturn(RemoteRateLimiter.Decision.allowed());
        when(relationRepository.findActiveByAccountAndVin(anyString(), anyString()))
                .thenReturn(Optional.of(UserVehicleRelation.builder().accountId(ACCOUNT).vin(VIN).build()));
        when(sessionFactPort.query(anyString())).thenReturn(VehicleSessionFactPort.SessionFact.unknown());
        when(dispatchPort.dispatch(any())).thenReturn(RemoteOperationDispatchPort.DispatchResult
                .channelNotRegistered("MSG-X", NOW));
        testOverrideRepository = mock(VehicleStateTestOverrideRepository.class);
        privacyAuthorizationRepository = mock(PrivacyAuthorizationRepository.class);
        doAnswer(invocation -> {
            RemoteOperation operation = invocation.getArgument(0);
            operation.setId(1L);
            return null;
        }).when(operationRepository).insert(any());
        VehicleStateSnapshotPolicy snapshotPolicy = new VehicleStateSnapshotPolicy(dictionary, Duration.ofMinutes(5));
        RemoteOperationClock clock = new RemoteOperationClock(Clock.fixed(NOW, ZoneOffset.UTC));
        FieldValueCodec codec = new FieldValueCodec();
        VehicleStateSnapshotQueryAppService snapshotQueryAppService = new VehicleStateSnapshotQueryAppService(
                properties, catalogPolicy, dictionary, codec, snapshotPolicy,
                new VehicleStateTestOverridePolicy(dictionary, catalogPolicy, Duration.ofMinutes(5)),
                snapshotRepository, testOverrideRepository, clock);
        service = new RemoteVehicleOperationAppService(properties,
                new RemoteOperationRequestValidator(catalogPolicy, 8, 32), catalogPolicy,
                new RemoteOperationStateMachine(new VehicleReasonCodeMapper()),
                snapshotPolicy, dictionary,
                codec, operationRepository, eventRepository, targetRepository,
                snapshotRepository, snapshotLogRepository, relationRepository, sessionFactPort, wakePort,
                dispatchPort, resultPushPort, rateLimiter,
                clock, new VehicleReasonCodeMapper(), snapshotQueryAppService,
                privacyAuthorizationRepository);
    }

    @Test
    @DisplayName("受理成功：202 语义、落库 CREATED、写 ACCEPTED 事件；未确认接管只记 technicalStatus=UNKNOWN")
    void acceptCreatesOperation() {
        RemoteOperationAcceptedVo vo = service.accept(ACCOUNT, KEY, createRequest("STATE_REFRESH"));

        assertThat(vo.getAccepted()).isTrue();
        assertThat(vo.getIdempotentReplay()).isFalse();
        assertThat(vo.getState()).isEqualTo(RemoteOperationState.CREATED);
        assertThat(vo.getOperationId()).startsWith("RMT").hasSize(29);
        assertThat(vo.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(3)));
        assertThat(vo.getLinks().getSelf()).contains(vo.getOperationId());

        ArgumentCaptor<RemoteOperation> captor = ArgumentCaptor.forClass(RemoteOperation.class);
        verify(operationRepository).insert(captor.capture());
        RemoteOperation saved = captor.getValue();
        assertThat(saved.getRequestDigest()).hasSize(64);
        assertThat(saved.getCapabilityVersion()).isEqualTo("cap-v1");
        assertThat(saved.getFieldDictionaryVersion()).isEqualTo("vss-fields-1");
        verify(eventRepository, org.mockito.Mockito.atLeastOnce()).append(any());
    }

    @Test
    @DisplayName("幂等回放：同键同摘要 → idempotentReplay=true，不新建、不计数、不受限流拦截")
    void idempotentReplay() {
        RemoteOperation existing = existingOperation();
        existing.setRequestDigest(RemoteOperationCanonicalJson.requestDigest(new RemoteOperationDigestInput(
                "STATE_REFRESH", VIN, List.of(), List.of(), Map.of())));
        when(operationRepository.findByIdempotencyScope(any(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(existing));

        RemoteOperationAcceptedVo vo = service.accept(ACCOUNT, KEY, createRequest("STATE_REFRESH"));
        assertThat(vo.getIdempotentReplay()).isTrue();
        assertThat(vo.getState()).isEqualTo(existing.getState());
        verify(operationRepository, never()).insert(any());
        // 幂等回放不计数、不被限流拦截
        verifyNoInteractions(rateLimiter);
    }

    @Test
    @DisplayName("同键异内容 → 401110（不新建、不下发）")
    void sameKeyDifferentContent() {
        RemoteOperation existing = existingOperation();
        existing.setRequestDigest("another-digest");
        when(operationRepository.findByIdempotencyScope(any(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.accept(ACCOUNT, KEY, createRequest("STATE_REFRESH")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo("401110"));
        verify(operationRepository, never()).insert(any());
    }

    @Test
    @DisplayName("同 VIN 互斥 → 401205 + inFlightOperationId（不覆盖、不排队）")
    void vinMutexConflict() {
        when(operationRepository.findInFlightByVin(VIN))
                .thenReturn(Optional.of(RemoteOperation.builder().operationId("RMT-INFLIGHT")
                        .vin(VIN).state(RemoteOperationState.DISPATCHED).build()));

        assertThatThrownBy(() -> service.accept(ACCOUNT, KEY, createRequest("FIND_VEHICLE")))
                .isInstanceOf(RemoteOperationConflictException.class)
                .satisfies(e -> assertThat(((RemoteOperationConflictException) e).getInFlightOperationId())
                        .isEqualTo("RMT-INFLIGHT"));
        verify(operationRepository, never()).insert(any());
    }

    @Test
    @DisplayName("限流命中 → 701003 + Retry-After；不创建操作、不写账本、不消耗幂等键")
    void rateLimited() {
        when(rateLimiter.check(any(), anyString(), anyString(), any()))
                .thenReturn(new RemoteRateLimiter.Decision(true, 37));

        assertThatThrownBy(() -> service.accept(ACCOUNT, KEY, createRequest("FIND_VEHICLE")))
                .isInstanceOf(RemoteRateLimitedException.class)
                .satisfies(e -> assertThat(((RemoteRateLimitedException) e).getRetryAfterSeconds())
                        .isEqualTo(37));
        verify(operationRepository, never()).insert(any());
        verifyNoInteractions(eventRepository);
    }

    @Test
    @DisplayName("P1 操作：401203 + TBD-P12（不落库）；别名 401204")
    void p1Rejected() {
        assertThatThrownBy(() -> service.accept(ACCOUNT, KEY, createRequest("LOCK")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> {
                    assertThat(((BusinessException) e).getErrorCode().getCode()).isEqualTo("401203");
                    assertThat(e.getMessage()).contains("TBD-P12");
                });
        assertThatThrownBy(() -> service.accept(ACCOUNT, KEY, createRequest("DOOR_LOCK")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo("401204"));
        verify(operationRepository, never()).insert(any());
    }

    @Test
    @DisplayName("Idempotency-Key 缺失/非法 → 401112")
    void missingIdempotencyKey() {
        assertThatThrownBy(() -> service.accept(ACCOUNT, null, createRequest("STATE_REFRESH")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo("401112"));
        assertThatThrownBy(() -> service.accept(ACCOUNT, "bad key with space", createRequest("STATE_REFRESH")))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("VIN 非法 / 无 ACTIVE 关系 → 401112 / 401202（均不落库）")
    void vinAndRelationGuards() {
        assertThatThrownBy(() -> service.accept(ACCOUNT, KEY, createRequestForVin("VIN-TASK-0001",
                "STATE_REFRESH")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo("401112"));

        when(relationRepository.findActiveByAccountAndVin(anyString(), anyString()))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.accept(ACCOUNT, KEY, createRequest("STATE_REFRESH")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo("401202"));
        verify(operationRepository, never()).insert(any());
    }

    @Test
    @DisplayName("离线 + 唤醒关闭：FAILED + WAKE_NOT_SUPPORTED + not_dispatched（无下行消息）")
    void offlineWithWakeDisabled() {
        when(sessionFactPort.query(anyString()))
                .thenReturn(new VehicleSessionFactPort.SessionFact(VehicleSessionFactPort.State.OFFLINE, null));
        service.accept(ACCOUNT, KEY, createRequest("FIND_VEHICLE"));

        ArgumentCaptor<RemoteOperation> captor = ArgumentCaptor.forClass(RemoteOperation.class);
        verify(operationRepository).insert(captor.capture());
        RemoteOperation saved = captor.getValue();
        assertThat(saved.getState()).isEqualTo(RemoteOperationState.FAILED);
        assertThat(saved.getReasonCode().name()).isEqualTo("WAKE_NOT_SUPPORTED");
        assertThat(saved.isNotDispatched()).isTrue();
        verifyNoInteractions(dispatchPort);
        verifyNoInteractions(wakePort);
    }

    @Test
    @DisplayName("唤醒开启但通道桩拒绝：不进入 WAITING_CONNECTION，如实 FAILED")
    void offlineWithWakeEnabledStubRejected() {
        properties.getWake().setEnabled(true);
        when(sessionFactPort.query(anyString()))
                .thenReturn(new VehicleSessionFactPort.SessionFact(VehicleSessionFactPort.State.OFFLINE, null));
        when(wakePort.requestWake(anyString(), anyString(), anyInt()))
                .thenReturn(VehicleWakePort.WakeResult.channelNotConfigured());

        service.accept(ACCOUNT, KEY, createRequest("FIND_VEHICLE"));
        ArgumentCaptor<RemoteOperation> captor = ArgumentCaptor.forClass(RemoteOperation.class);
        verify(operationRepository).insert(captor.capture());
        assertThat(captor.getValue().getState()).isEqualTo(RemoteOperationState.FAILED);
        assertThat(captor.getValue().getWakeReason()).isEqualTo("CHANNEL_NOT_CONFIGURED");
    }

    @Test
    @DisplayName("快照读取：不建操作、不下发、不唤醒；isRealtime=false；无快照 → UNKNOWN + NOT_YET_REPORTED")
    void statusReadsSnapshotOnly() {
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of());

        VehicleStateSnapshotVo vo = service.status(ACCOUNT, "lsgja52u1nh000001");

        assertThat(vo.getVin()).isEqualTo(VIN);
        assertThat(vo.getIsRealtime()).isFalse();
        assertThat(vo.getOverallQuality()).isEqualTo(VehicleSnapshotOverallQuality.UNKNOWN);
        assertThat(vo.getSnapshotAt()).isNull();
        assertThat(vo.getFields()).hasSize(5);
        VehicleStateFieldVo lockState = vo.getFields().stream()
                .filter(field -> "LOCK_STATE".equals(field.getFieldCode())).findFirst().orElseThrow();
        assertThat(lockState.getValue()).isNull();
        assertThat(lockState.getQuality()).isEqualTo(VehicleFieldQuality.UNKNOWN);
        assertThat(lockState.getReasonCode()).isEqualTo("NOT_YET_REPORTED");
        assertThat(vo.getCapabilities().getSupportedOperations()).containsExactly("STATE_REFRESH",
                "FIND_VEHICLE");
        verifyNoInteractions(operationRepository);
        verifyNoInteractions(targetRepository);
        verifyNoInteractions(dispatchPort);
        verifyNoInteractions(wakePort);
    }

    @Test
    @DisplayName("刷新端点 body 带 vin → 401204（避免双来源）")
    void refreshRejectsBodyVin() {
        RefreshVehicleStateRequest request = RefreshVehicleStateRequest.builder().vin(VIN).build();
        assertThatThrownBy(() -> service.refresh(ACCOUNT, KEY, VIN, request))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo("401204"));
    }

    @Test
    @DisplayName("刷新端点等价 STATE_REFRESH：共用幂等作用域与摘要口径")
    void refreshEqualsStateRefresh() {
        RemoteOperationAcceptedVo vo = service.refresh(ACCOUNT, KEY, VIN,
                RefreshVehicleStateRequest.builder().requestedFields(List.of("LOCK_STATE")).build());
        assertThat(vo.getOperationType()).isEqualTo("STATE_REFRESH");
        assertThat(vo.getState()).isEqualTo(RemoteOperationState.CREATED);
    }

    @Test
    @DisplayName("查询非终态操作：惰性结算超时 → TIMED_OUT + TIMEOUT_NO_RESULT")
    void querySettlesTimeout() {
        RemoteOperation stale = existingOperation();
        stale.setState(RemoteOperationState.CREATED);
        stale.setAcceptedAt(NOW.minus(Duration.ofMinutes(5)));
        stale.setExpiresAt(NOW.minus(Duration.ofMinutes(2)));
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(stale));
        when(targetRepository.findByOperationId("RMT-1")).thenReturn(List.of());
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of());

        RemoteOperationVo vo = service.query(ACCOUNT, "RMT-1");
        assertThat(vo.getState()).isEqualTo(RemoteOperationState.TIMED_OUT);
        assertThat(vo.getResult().getReasonCode()).isEqualTo("TIMEOUT_NO_RESULT");
        assertThat(vo.getTimeline().getTimedOutAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("查询他人操作 → 401201（不区分不存在，防枚举）")
    void queryNotOwned() {
        RemoteOperation other = existingOperation();
        other.setAccountId("account-2");
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service.query(ACCOUNT, "RMT-1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo("401201"));
    }

    @Test
    @DisplayName("模块关闭（回滚开关）→ 401206，不新建操作")
    void moduleDisabled() {
        properties.setEnabled(false);
        assertThatThrownBy(() -> service.accept(ACCOUNT, KEY, createRequest("STATE_REFRESH")))
                .isInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e).getErrorCode().getCode())
                        .isEqualTo("401206"));
        verify(operationRepository, never()).insert(any());
    }

    @Test
    @DisplayName("上行重复投递：唯一键幂等 → applied=0 DUPLICATE，不重复迁移状态")
    void uplinkDuplicateIgnored() {
        RemoteOperation op = existingOperation();
        op.setState(RemoteOperationState.DISPATCHED);
        op.setDispatchedAt(NOW);
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(eq("RMT-1"), any(), eq("MSG-1"))).thenReturn(true);

        var transition = service.applyUplink(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote
                .RemoteUplinkCommand.builder()
                .messageId("MSG-1").operationId("RMT-1").vin(VIN)
                .payloadType(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote
                        .RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_ACK)
                .ackStatus(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote
                        .RemoteUplinkCommand.AckStatus.ACCEPTED)
                .occurredAt(NOW).receivedAt(NOW).build());

        assertThat(transition.applied()).isFalse();
        assertThat(transition.ignoreReason().name()).isEqualTo("DUPLICATE");
        verify(operationRepository, never()).update(any());
    }

    @Test
    @DisplayName("上行 Result{UNKNOWN} → TIMED_OUT + RESULT_UNKNOWN；随后迟到 Result 只写 lateResult")
    void uplinkUnknownAndLateResult() {
        RemoteOperation op = existingOperation();
        op.setState(RemoteOperationState.EXECUTING);
        op.setDispatchedAt(NOW);
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);
        when(targetRepository.findByOperationId("RMT-1")).thenReturn(List.of());
        when(snapshotRepository.findByVin(VIN)).thenReturn(List.of());

        service.applyUplink(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand.builder()
                .messageId("MSG-1").operationId("RMT-1").vin(VIN)
                .payloadType(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote
                        .RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_RESULT)
                .outcome("UNKNOWN").vehicleReasonCode(9002L).occurredAt(NOW).receivedAt(NOW).build());
        assertThat(op.getState()).isEqualTo(RemoteOperationState.TIMED_OUT);
        assertThat(op.getReasonCode().name()).isEqualTo("RESULT_UNKNOWN");

        RemoteOperationVo afterUnknown = service.query(ACCOUNT, "RMT-1");
        assertThat(afterUnknown.getResult().getOutcome()).isNull();
        assertThat(afterUnknown.getResult().getReasonCode()).isEqualTo("RESULT_UNKNOWN");
        assertThat(afterUnknown.getLateResult()).isNull();

        service.applyUplink(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand.builder()
                .messageId("MSG-2").operationId("RMT-1").vin(VIN)
                .payloadType(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote
                        .RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_RESULT)
                .outcome("SUCCEEDED").vehicleReasonCode(0L).occurredAt(NOW.plusSeconds(30))
                .receivedAt(NOW.plusSeconds(31)).build());

        RemoteOperationVo afterLate = service.query(ACCOUNT, "RMT-1");
        assertThat(afterLate.getState()).isEqualTo(RemoteOperationState.TIMED_OUT);
        assertThat(afterLate.getLateResult()).isNotNull();
        assertThat(afterLate.getLateResult().getOutcome().name()).isEqualTo("SUCCEEDED");
    }

    private CreateRemoteOperationRequest createRequest(String operationType) {
        return createRequestForVin(VIN, operationType);
    }

    private CreateRemoteOperationRequest createRequestForVin(String vin, String operationType) {
        return CreateRemoteOperationRequest.builder()
                .vin(vin)
                .operationType(operationType)
                .targets(List.of())
                .requestedFields(List.of())
                .parameters(Map.of())
                .build();
    }


    @Test
    @DisplayName("结果触达：终态落库后投递一次并记 RESULT_PUSH（applied=true）")
    void pushOnceOnTerminal() {
        RemoteOperation op = existingOperation();
        op.setState(RemoteOperationState.EXECUTING);
        op.setDispatchedAt(NOW);
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);
        when(targetRepository.findByOperationId("RMT-1")).thenReturn(List.of());

        service.applyUplink(resultCommand("MSG-1", "SUCCEEDED", 0L, NOW));

        ArgumentCaptor<RemoteOperationResultPushPort.PushCommand> push =
                ArgumentCaptor.forClass(RemoteOperationResultPushPort.PushCommand.class);
        verify(resultPushPort, times(1)).push(push.capture());
        assertThat(push.getValue().operationId()).isEqualTo("RMT-1");
        assertThat(push.getValue().state()).isEqualTo("SUCCEEDED");
        assertThat(push.getValue().occurredAt()).isNotNull();

        ArgumentCaptor<RemoteOperationEvent> events = ArgumentCaptor.forClass(RemoteOperationEvent.class);
        verify(eventRepository, atLeastOnce()).append(events.capture());
        assertThat(events.getAllValues()).anyMatch(e ->
                e.getEventType() == RemoteOperationEventType.RESULT_PUSH && e.isApplied());
    }

    @Test
    @DisplayName("结果触达：非终态（Ack）零调用")
    void pushSkippedForNonTerminal() {
        RemoteOperation op = existingOperation();
        op.setState(RemoteOperationState.DISPATCHED);
        op.setDispatchedAt(NOW);
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);

        service.applyUplink(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand.builder()
                .messageId("MSG-1").operationId("RMT-1").vin(VIN)
                .payloadType(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote
                        .RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_ACK)
                .ackStatus(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote
                        .RemoteUplinkCommand.AckStatus.ACCEPTED)
                .occurredAt(NOW).receivedAt(NOW).build());

        verify(resultPushPort, never()).push(any());
    }

    @Test
    @DisplayName("结果触达：push.enabled=false → 终态零调用、零记账（RESULT_PUSH 不落）")
    void pushDisabled() {
        properties.getPush().setEnabled(false);
        RemoteOperation op = existingOperation();
        op.setState(RemoteOperationState.EXECUTING);
        op.setDispatchedAt(NOW);
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);
        when(targetRepository.findByOperationId("RMT-1")).thenReturn(List.of());

        service.applyUplink(resultCommand("MSG-1", "SUCCEEDED", 0L, NOW));

        assertThat(op.getState()).isEqualTo(RemoteOperationState.SUCCEEDED);
        verify(resultPushPort, never()).push(any());
        ArgumentCaptor<RemoteOperationEvent> events = ArgumentCaptor.forClass(RemoteOperationEvent.class);
        verify(eventRepository, atLeastOnce()).append(events.capture());
        assertThat(events.getAllValues()).noneMatch(e -> e.getEventType() == RemoteOperationEventType.RESULT_PUSH);
    }

    @Test
    @DisplayName("结果触达：UMR 异常不改写操作事实，只记 RESULT_PUSH applied=false")
    void pushFailureDoesNotAffectFact() {
        when(resultPushPort.push(any())).thenThrow(new IllegalStateException("UMR down"));
        RemoteOperation op = existingOperation();
        op.setState(RemoteOperationState.EXECUTING);
        op.setDispatchedAt(NOW);
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);
        when(targetRepository.findByOperationId("RMT-1")).thenReturn(List.of());

        service.applyUplink(resultCommand("MSG-1", "SUCCEEDED", 0L, NOW));

        assertThat(op.getState()).isEqualTo(RemoteOperationState.SUCCEEDED);
        ArgumentCaptor<RemoteOperationEvent> events = ArgumentCaptor.forClass(RemoteOperationEvent.class);
        verify(eventRepository, atLeastOnce()).append(events.capture());
        assertThat(events.getAllValues()).anyMatch(e ->
                e.getEventType() == RemoteOperationEventType.RESULT_PUSH && !e.isApplied());
    }

    @Test
    @DisplayName("结果触达：同一操作仅投递一次（账本已存在 → 不再调用）")
    void pushIdempotentByLedger() {
        RemoteOperation op = existingOperation();
        op.setState(RemoteOperationState.EXECUTING);
        op.setDispatchedAt(NOW);
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(eq("RMT-1"), any(), eq("push:RMT-1"))).thenReturn(true);
        when(eventRepository.exists(eq("RMT-1"), any(), eq("MSG-1"))).thenReturn(false);
        when(targetRepository.findByOperationId("RMT-1")).thenReturn(List.of());

        service.applyUplink(resultCommand("MSG-1", "SUCCEEDED", 0L, NOW));

        verify(resultPushPort, never()).push(any());
    }


    @Test
    @DisplayName("会话恢复：复核通过后回到 CREATED 并立即投递；未确认接管只记 technicalStatus=UNKNOWN")
    void sessionRestoredTriggersDispatch() {
        RemoteOperation op = existingOperation();
        op.setState(RemoteOperationState.WAITING_CONNECTION);
        op.setWakeState(RemoteWakeState.REQUESTED);
        op.setWakeRequestedAt(NOW.minusSeconds(10));
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);

        var transition = service.observeSessionRestored("RMT-1");

        assertThat(transition.applied()).isTrue();
        assertThat(op.getState()).isEqualTo(RemoteOperationState.CREATED);
        assertThat(op.getWakeState()).isEqualTo(RemoteWakeState.SESSION_RESTORED);
        verify(dispatchPort, times(1)).dispatch(any());
        verify(resultPushPort, never()).push(any());
    }


    @Test
    @DisplayName("TC024-04/07 下行：显式领域载荷、message_id 每传输唯一、request_id=operationId、参数逐值映射")
    void dispatchBuildsExplicitDomainPayload() {
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);
        CreateRemoteOperationRequest findRequest = CreateRemoteOperationRequest.builder()
                .vin(VIN)
                .operationType("FIND_VEHICLE")
                .targets(List.of())
                .requestedFields(List.of())
                .parameters(Map.of("mode", "LIGHT_ONLY", "durationSeconds", 15))
                .build();

        service.accept(ACCOUNT, "key-find", findRequest);
        service.accept(ACCOUNT, "key-refresh", createRequest("STATE_REFRESH"));

        ArgumentCaptor<RemoteOperationDispatchPort.DownlinkEnvelope> captor =
                ArgumentCaptor.forClass(RemoteOperationDispatchPort.DownlinkEnvelope.class);
        verify(dispatchPort, times(2)).dispatch(captor.capture());
        RemoteOperationDispatchPort.DownlinkEnvelope find = captor.getAllValues().get(0);
        RemoteOperationDispatchPort.DownlinkEnvelope refresh = captor.getAllValues().get(1);

        assertThat(find.requestId()).startsWith("RMT").hasSize(29);
        assertThat(find.messageId()).startsWith("MSG").hasSize(29);
        assertThat(find.messageId()).isNotEqualTo(find.requestId());
        assertThat(find.messageId()).isNotEqualTo(refresh.messageId());
        assertThat(find.requestId()).isNotEqualTo(refresh.requestId());
        assertThat(find.idempotencyKey()).isEqualTo("rmt:" + find.requestId() + ":1");
        assertThat(find.service()).isEqualTo("vehicle.rvo");
        assertThat(find.protocolVersion()).isEqualTo("rvo-v1");
        assertThat(find.timestampMs()).isEqualTo(NOW.toEpochMilli());
        assertThat(find.payloadType())
                .isEqualTo(RemoteOperationDispatchPort.PayloadTypes.REMOTE_OPERATION_REQUEST);
        assertThat(find.payload().operationType()).isEqualTo("FIND_VEHICLE");
        assertThat(find.payload().parameters().mode()).isEqualTo("LIGHT_ONLY");
        assertThat(find.payload().parameters().durationSeconds()).isEqualTo(15);
        assertThat(find.payload().capabilityVersion()).isEqualTo("cap-v1");
        assertThat(refresh.payload().operationType()).isEqualTo("STATE_REFRESH");
        assertThat(refresh.payload().parameters().mode()).isNull();
    }

    @Test
    @DisplayName("离线 + 唤醒通道开启：请求发出后进入 WAITING_CONNECTION（不伪造受理），等待 vagw.rvo.wake")
    void wakeRequestedKeepsWaiting() {
        properties.getWake().setEnabled(true);
        when(wakePort.requestWake(anyString(), anyString(), anyInt()))
                .thenReturn(new VehicleWakePort.WakeResult(true, "KAFKA", null));
        when(sessionFactPort.query(anyString()))
                .thenReturn(new VehicleSessionFactPort.SessionFact(VehicleSessionFactPort.State.OFFLINE, NOW));
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);

        service.accept(ACCOUNT, KEY, createRequest("FIND_VEHICLE"));

        ArgumentCaptor<RemoteOperation> captor = ArgumentCaptor.forClass(RemoteOperation.class);
        verify(operationRepository).insert(captor.capture());
        RemoteOperation saved = captor.getValue();
        assertThat(saved.getState()).isEqualTo(RemoteOperationState.WAITING_CONNECTION);
        assertThat(saved.getWakeState()).isEqualTo(RemoteWakeState.REQUESTED);
        assertThat(saved.getWakeRequestedAt()).isEqualTo(NOW);
        // 未确认受理：不得写 WAKE_ACCEPTED 事实、不得终态推送
        verify(resultPushPort, never()).push(any());
    }

    @Test
    @DisplayName("唤醒事实 accepted=true：仅置通道受理，仍为 WAITING_CONNECTION（不当作已上线）")
    void wakeFactAcceptedKeepsWaiting() {
        RemoteOperation op = waitingOperation();
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);

        var transition = service.applyWakeFact("WAKE-1", "RMT-1", true, null, NOW);

        assertThat(transition.applied()).isTrue();
        assertThat(op.getWakeState()).isEqualTo(RemoteWakeState.ACCEPTED);
        assertThat(op.getState()).isEqualTo(RemoteOperationState.WAITING_CONNECTION);
        verify(resultPushPort, never()).push(any());
    }

    @Test
    @DisplayName("唤醒事实 accepted=false：确认未下发 → FAILED + WAKE_NOT_SUPPORTED + 终态推送一次")
    void wakeFactRejectedFails() {
        RemoteOperation op = waitingOperation();
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(anyString(), any(), anyString())).thenReturn(false);

        service.applyWakeFact("WAKE-1", "RMT-1", false, "CHANNEL_NOT_CONFIGURED", NOW);

        assertThat(op.getState()).isEqualTo(RemoteOperationState.FAILED);
        assertThat(op.getReasonCode().name()).isEqualTo("WAKE_NOT_SUPPORTED");
        verify(resultPushPort, times(1)).push(any());
    }

    @Test
    @DisplayName("唤醒事实重复投递：账本已存在 → applied=0 DUPLICATE，不重复迁移")
    void wakeFactDuplicateIgnored() {
        RemoteOperation op = waitingOperation();
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));
        when(eventRepository.exists(eq("RMT-1"), any(), eq("wake:WAKE-1"))).thenReturn(true);

        var transition = service.applyWakeFact("WAKE-1", "RMT-1", false, "CHANNEL_NOT_CONFIGURED", NOW);

        assertThat(transition.applied()).isFalse();
        assertThat(transition.ignoreReason().name()).isEqualTo("DUPLICATE");
        verify(operationRepository, never()).update(any());
    }

    // ------------------------------------------------------------------ delivery profile（TC025-04～06）

    @Test
    @DisplayName("TC025-04 DOWNLINK 缺/空/null original_message_id + 合法 correlation_id：不查库、不写主表、不派生 technicalStatus、不推 UMR")
    void downlinkWithoutOriginalMessageIdIsContractViolation() {
        for (String id : java.util.Arrays.asList(null, "", "   ")) {
            var transition = service.applyDeliveryFact(deliveryFact(id, "RMT-1",
                    net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand.Stage
                            .DOWNLINK_RECEIVED, "trace-1"));

            assertThat(transition.applied()).isFalse();
            assertThat(transition.eventType()).isEqualTo(RemoteOperationEventType.DISPATCH_FACT);
            assertThat(transition.ignoreReason().name()).isEqualTo("CONTRACT_VIOLATION");
        }
        verify(operationRepository, never()).findByOperationId(anyString());
        verify(operationRepository, never()).update(any());
        verify(eventRepository, never()).append(any());
        verify(resultPushPort, never()).push(any());
    }

    @Test
    @DisplayName("TC025-05 WAKE/SESSION 省键 ID 仅 applied=0；不改 state/wake.state/technicalStatus、不置 SESSION_RESTORED")
    void observationStagesDoNotAdvanceState() {
        RemoteOperation op = existingOperation();
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));

        for (net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand.Stage stage
                : net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand.Stage.values()) {
            if (stage == net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand.Stage
                    .DOWNLINK_RECEIVED) {
                continue;
            }
            var transition = service.applyDeliveryFact(deliveryFact(null, "RMT-1", stage, "tr-1"));
            assertThat(transition.applied()).as(stage.name()).isFalse();
            assertThat(transition.ignoreReason().name()).as(stage.name()).isEqualTo("WAKE_GATE_OBSERVED");
        }

        assertThat(op.getState()).isEqualTo(RemoteOperationState.CREATED);
        assertThat(op.getDispatchTechnicalStatus()).isNull();
        assertThat(op.getWakeState()).isNull();
        assertThat(op.getSessionRestoredAt()).isNull();
        // gateway_trace_id 仅对 DOWNLINK 写入既有运维字段
        assertThat(op.getGatewayTraceId()).isNull();
        verify(operationRepository, never()).update(any());
        verify(resultPushPort, never()).push(any());
        // 观测事实仍入账（applied=0），但 eventType 不是 SESSION_RESTORED
        ArgumentCaptor<RemoteOperationEvent> captor = ArgumentCaptor.forClass(RemoteOperationEvent.class);
        verify(eventRepository, times(2)).append(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(event -> {
            assertThat(event.getEventType()).isEqualTo(RemoteOperationEventType.DISPATCH_FACT);
            assertThat(event.isApplied()).isFalse();
        });
    }

    @Test
    @DisplayName("TC025-06 gateway_trace_id 写既有运维字段，但不参与 source_ref/关联/幂等/业务状态")
    void gatewayTraceIdIsObservationalOnly() {
        RemoteOperation op = existingOperation();
        when(operationRepository.findByOperationId("RMT-1")).thenReturn(Optional.of(op));

        var transition = service.applyDeliveryFact(deliveryFact("MSG-1", "RMT-1",
                net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand.Stage
                        .DOWNLINK_RECEIVED, "trace-9"));

        assertThat(transition.applied()).isTrue();
        assertThat(op.getGatewayTraceId()).isEqualTo("trace-9");
        assertThat(op.getState()).isEqualTo(RemoteOperationState.DISPATCHED);
        assertThat(op.getDispatchTechnicalStatus().name()).isEqualTo("ACCEPTED");
        ArgumentCaptor<RemoteOperationEvent> captor = ArgumentCaptor.forClass(RemoteOperationEvent.class);
        verify(eventRepository).append(captor.capture());
        assertThat(captor.getValue().getSourceRef()).isEqualTo("MSG-1");
        assertThat(captor.getValue().getPayloadExcerpt()).doesNotContainKey("gateway_trace_id");
        verify(operationRepository, times(1)).update(op);
    }

    private net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand deliveryFact(
            String originalMessageId, String correlationId,
            net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand.Stage stage,
            String gatewayTraceId) {
        return new net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand(
                originalMessageId, correlationId, VIN, stage,
                net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand.Outcome.ACCEPTED,
                null, false, null, NOW, gatewayTraceId);
    }

    private RemoteOperation waitingOperation() {
        RemoteOperation op = existingOperation();
        op.setState(RemoteOperationState.WAITING_CONNECTION);
        op.setWakeState(RemoteWakeState.REQUESTED);
        op.setWakeRequestedAt(NOW.minusSeconds(5));
        return op;
    }

    private net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand resultCommand(
            String messageId, String outcome, Long reasonCode, java.time.Instant occurredAt) {
        return net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand.builder()
                .messageId(messageId).operationId("RMT-1").vin(VIN)
                .payloadType(net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote
                        .RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_RESULT)
                .outcome(outcome).vehicleReasonCode(reasonCode)
                .occurredAt(occurredAt).receivedAt(occurredAt.plusSeconds(1)).build();
    }

    private RemoteOperation existingOperation() {
        return RemoteOperation.builder()
                .id(1L)
                .operationId("RMT-1")
                .accountId(ACCOUNT)
                .vin(VIN)
                .operationType("STATE_REFRESH")
                .state(RemoteOperationState.CREATED)
                .acceptedAt(NOW)
                .expiresAt(NOW.plus(Duration.ofMinutes(3)))
                .stateChangedAt(NOW)
                .rowVersion(1)
                .build();
    }
}
