package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationCallerScope;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationTargetState;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldSource;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleSnapshotOverallQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.CreateRemoteOperationRequest;
import net.hwyz.iov.cloud.iov.tsp.api.vo.request.RefreshVehicleStateRequest;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteCapabilityVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationAcceptedVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationDispatchVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationLateResultVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationLinksVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationResultVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationTargetResultVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationTimelineVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteOperationWakeVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.VehicleStateFieldVo;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.VehicleStateSnapshotVo;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.web.support.RemoteRateLimiter;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationErrorCode;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteOperationConflictException;
import net.hwyz.iov.cloud.iov.tsp.service.common.exception.RemoteRateLimitedException;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.DigestUtils;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteIdempotencyKey;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationCanonicalJson;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationDigestInput;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationIdGenerator;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.VinNormalizer;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteFieldReport;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperation;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEvent;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEventSource;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEventType;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationIgnoreReason;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationRequestPayload;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationTransition;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteTargetReport;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.SnapshotWriteDecision;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateCandidate;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationResultPushPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleSessionFactPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleWakePort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationEventRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationTargetRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.UserVehicleRelationRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateSnapshotLogRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateSnapshotRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.FieldValueCodec;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteCapabilityCatalogPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteOperationRequestValidator;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteOperationStateMachine;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleFieldDictionary;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleReasonCodeMapper;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateSnapshotPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 远程车辆操作应用服务（IOV-TSP-DSN-CR-023 §3.2～§3.5、§3.8、§5.7、§7）。
 * <p>
 * 受理校验链（固定顺序，短路返回）：可信身份（端点处）→ VIN → operationType → ACTIVE 关系 →
 * 能力目录 → 参数取值域 → Idempotency-Key → 幂等命中/摘要 → <b>限流</b> → 同 VIN 互斥 → 依赖 → 落库。
 * <p>
 * 业务拒绝一律抛 {@link BusinessException}（端点/全局异常处理器统一转 HTTP 200 + 非 000000 信封）；
 * 车端业务失败<b>绝不</b>映射为 4xx/5xx。
 *
 * @author hwyz_leo
 */
@Slf4j
@Service
public class RemoteVehicleOperationAppService {

    /**
     * 操作级参数白名单（与 §7.12.2 参数字典一致；目标级开度不在其中）
     */
    private static final java.util.Set<String> REMOTE_PARAMETER_KEYS =
            java.util.Set.of("mode", "durationSeconds", "targetTempCelsius", "zone", "durationMinutes");

    private static final ObjectMapper JSON = new ObjectMapper();

    private final TspRemoteOperationProperties properties;
    private final RemoteOperationRequestValidator validator;
    private final RemoteCapabilityCatalogPolicy capabilityPolicy;
    private final RemoteOperationStateMachine stateMachine;
    private final VehicleStateSnapshotPolicy snapshotPolicy;
    private final VehicleFieldDictionary dictionary;
    private final FieldValueCodec codec;
    private final RemoteOperationRepository operationRepository;
    private final RemoteOperationEventRepository eventRepository;
    private final RemoteOperationTargetRepository targetRepository;
    private final VehicleStateSnapshotRepository snapshotRepository;
    private final VehicleStateSnapshotLogRepository snapshotLogRepository;
    private final UserVehicleRelationRepository relationRepository;
    private final VehicleSessionFactPort sessionFactPort;
    private final VehicleWakePort wakePort;
    private final RemoteOperationDispatchPort dispatchPort;
    private final RemoteOperationResultPushPort resultPushPort;
    private final RemoteRateLimiter rateLimiter;
    private final RemoteOperationClock clock;
    private final VehicleReasonCodeMapper reasonCodeMapper;

    public RemoteVehicleOperationAppService(TspRemoteOperationProperties properties,
                                            RemoteOperationRequestValidator validator,
                                            RemoteCapabilityCatalogPolicy capabilityPolicy,
                                            RemoteOperationStateMachine stateMachine,
                                            VehicleStateSnapshotPolicy snapshotPolicy,
                                            VehicleFieldDictionary dictionary,
                                            FieldValueCodec codec,
                                            RemoteOperationRepository operationRepository,
                                            RemoteOperationEventRepository eventRepository,
                                            RemoteOperationTargetRepository targetRepository,
                                            VehicleStateSnapshotRepository snapshotRepository,
                                            VehicleStateSnapshotLogRepository snapshotLogRepository,
                                            UserVehicleRelationRepository relationRepository,
                                            VehicleSessionFactPort sessionFactPort,
                                            VehicleWakePort wakePort,
                                            RemoteOperationDispatchPort dispatchPort,
                                            RemoteOperationResultPushPort resultPushPort,
                                            RemoteRateLimiter rateLimiter,
                                            RemoteOperationClock clock,
                                            VehicleReasonCodeMapper reasonCodeMapper) {
        this.properties = properties;
        this.validator = validator;
        this.capabilityPolicy = capabilityPolicy;
        this.stateMachine = stateMachine;
        this.snapshotPolicy = snapshotPolicy;
        this.dictionary = dictionary;
        this.codec = codec;
        this.operationRepository = operationRepository;
        this.eventRepository = eventRepository;
        this.targetRepository = targetRepository;
        this.snapshotRepository = snapshotRepository;
        this.snapshotLogRepository = snapshotLogRepository;
        this.relationRepository = relationRepository;
        this.sessionFactPort = sessionFactPort;
        this.wakePort = wakePort;
        this.dispatchPort = dispatchPort;
        this.resultPushPort = resultPushPort;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
        this.reasonCodeMapper = reasonCodeMapper;
    }

    // ------------------------------------------------------------------ 受理

    /**
     * 创建操作（{@code POST /operations}）。
     *
     * @param accountId      可信账号
     * @param idempotencyKey Idempotency-Key（必填）
     * @param request        请求体
     * @return 受理响应（202；幂等回放同样 202 且 {@code idempotentReplay=true}）
     */
    public RemoteOperationAcceptedVo accept(String accountId, String idempotencyKey,
                                           CreateRemoteOperationRequest request) {
        requireEnabled();
        Instant now = clock.now();
        String vin = requireVin(request == null ? null : request.getVin());
        // 第 3/5/6 步：operationType 语法 → 能力目录 → 参数与目标取值域
        RemoteOperationRequestValidator.ValidatedOperation validated =
                validator.validate(request == null ? null : request.getOperationType(), request);
        // 第 7 步：Idempotency-Key 格式
        if (!RemoteIdempotencyKey.isValid(idempotencyKey)) {
            throw new BusinessException(RemoteOperationErrorCode.RATE_LIMITED.equals(null)
                    ? RemoteOperationErrorCode.RATE_LIMITED
                    : net.hwyz.iov.cloud.iov.tsp.service.common.exception.UserVehicleBindingErrorCode.INVALID_REQUEST,
                    "Idempotency-Key 缺失或非法");
        }
        // 第 4 步：用户—车辆 ACTIVE 关系（只读）
        if (relationRepository.findActiveByAccountAndVin(accountId, vin).isEmpty()) {
            throw new BusinessException(RemoteOperationErrorCode.VEHICLE_OPERATION_NOT_AUTHORIZED);
        }
        String digest = digest(validated, vin);
        // 第 8 步：幂等命中与摘要比较（回放不计数、不被限流拦截）
        Optional<RemoteOperation> existing = operationRepository.findByIdempotencyScope(
                RemoteOperationCallerScope.MOBILE, accountId, vin, validated.type().name(), idempotencyKey);
        if (existing.isPresent()) {
            RemoteOperation operation = existing.get();
            if (!operation.replayable(digest)) {
                throw new BusinessException(
                        net.hwyz.iov.cloud.iov.tsp.service.common.exception.UserVehicleBindingErrorCode
                                .IDEMPOTENCY_CONFLICT);
            }
            if (retentionExpired(operation, now)) {
                // 已过保留期：视为新请求（旧行由归档任务清理；此处立即释放唯一键）
                operationRepository.deleteById(operation.getId());
            } else {
                return toAcceptedVo(operation, true);
            }
        }
        // 第 8.5 步：限流（固定窗口，命中 → 701003 + Retry-After；不创建操作、不消耗幂等键）
        enforceRateLimit(RemoteRateLimiter.Category.OPERATION_CREATE, accountId, vin, now);
        // 第 9 步：同 VIN 互斥（DB 生成列 + 唯一键为最终防线）
        operationRepository.findInFlightByVin(vin).ifPresent(inflight -> {
            throw new RemoteOperationConflictException(RemoteOperationErrorCode.OPERATION_CONFLICT,
                    inflight.getOperationId());
        });
        // 第 10/11 步：落库 CREATED + 事件 + 目标 PENDING，然后异步投递编排
        RemoteOperation operation = newOperation(accountId, vin, idempotencyKey, digest, validated, now);
        try {
            operationRepository.insert(operation);
        } catch (DuplicateKeyException e) {
            return resolveInsertConflict(accountId, vin, validated.type().name(), idempotencyKey, digest, now);
        }
        if (!validated.targets().isEmpty()) {
            targetRepository.insertPending(operation.getOperationId(),
                    validated.targets().stream().map(RemoteOperationDigestInput.Target::targetKey).toList(), now);
        }
        stateMachine.accept(operation, now);
        recordEvent(operation.getOperationId(), RemoteOperationEventType.ACCEPTED, RemoteOperationEventSource.SYSTEM,
                "accepted:" + operation.getOperationId(), now, now, true, null,
                Map.of("payload_type", "vehicle.rvo.v1.RemoteOperationRequest",
                        "outcome", "ACCEPTED"));
        orchestrateAfterAccept(operation);
        return toAcceptedVo(operation, false);
    }

    /**
     * 主动刷新车况（{@code POST /vehicles/{vin}/status/refresh}）。
     * <p>
     * 等价于 {@code POST /operations} 且 {@code operationType=STATE_REFRESH}、{@code targets} 空，
     * 共用同一受理校验链、同一幂等作用域与同一摘要口径。
     *
     * @param accountId      可信账号
     * @param idempotencyKey Idempotency-Key（必填）
     * @param vin            路径 VIN
     * @param request        刷新请求（可空 body）
     * @return 受理响应
     */
    public RemoteOperationAcceptedVo refresh(String accountId, String idempotencyKey, String vin,
                                             RefreshVehicleStateRequest request) {
        if (request != null && request.getVin() != null) {
            throw new BusinessException(RemoteOperationErrorCode.OPERATION_PARAM_INVALID, "body 不得携带 vin（双来源）");
        }
        CreateRemoteOperationRequest createRequest = CreateRemoteOperationRequest.builder()
                .vin(vin)
                .operationType("STATE_REFRESH")
                .targets(List.of())
                .requestedFields(request == null ? null : request.getRequestedFields())
                .parameters(Map.of())
                .clientOccurredAt(request == null ? null : request.getClientOccurredAt())
                .build();
        return accept(accountId, idempotencyKey, createRequest);
    }

    // ------------------------------------------------------------------ 查询

    /**
     * 查询操作（{@code GET /operations/{operationId}}）。
     *
     * @param accountId   可信账号
     * @param operationId 操作 ID
     * @return 操作详情
     */
    public RemoteOperationVo query(String accountId, String operationId) {
        requireEnabled();
        Instant now = clock.now();
        Optional<RemoteOperation> found = operationRepository.findByOperationId(operationId);
        String vin = found.map(RemoteOperation::getVin).orElse("*");
        enforceRateLimit(RemoteRateLimiter.Category.OPERATION_QUERY, accountId, vin, now);
        RemoteOperation operation = found
                .filter(op -> accountId.equals(op.getAccountId()))
                .orElseThrow(() -> new BusinessException(RemoteOperationErrorCode.OPERATION_NOT_FOUND));
        settle(operation, now);
        return toOperationVo(operation, now);
    }

    /**
     * 查询云端快照（{@code GET /vehicles/{vin}/status}）。
     * <p>
     * <b>不创建操作、不下发、不唤醒</b>（TC023-01）；{@code isRealtime} 恒 false。
     *
     * @param accountId 可信账号
     * @param rawVin    VIN
     * @return 快照
     */
    public VehicleStateSnapshotVo status(String accountId, String rawVin) {
        requireEnabled();
        if (!properties.getSnapshot().isReadEnabled()) {
            throw new BusinessException(RemoteOperationErrorCode.REMOTE_CONTROL_DEPENDENCY_UNAVAILABLE,
                    "快照读取已关闭（snapshot.read-enabled=false）");
        }
        String vin = requireVin(rawVin);
        Instant now = clock.now();
        enforceRateLimit(RemoteRateLimiter.Category.OPERATION_QUERY, accountId, vin, now);
        List<VehicleStateField> fields = snapshotRepository.findByVin(vin);
        return toSnapshotVo(vin, fields, now);
    }

    // ------------------------------------------------------------------ 结算与上行

    /**
     * 超时结算（有界扫描任务 + 查询惰性兜底）。
     *
     * @param limit 批大小
     * @return 已结算条数
     */
    public int settleExpired(int limit) {
        Instant now = clock.now();
        int settled = 0;
        for (RemoteOperation operation : operationRepository.findNonTerminal(limit)) {
            if (settle(operation, now)) {
                settled++;
            }
        }
        return settled;
    }

    /**
     * 应用车端上行（{@code vagw.rvo.uplink}，按 payloadType 分派；同 message_id 幂等）。
     *
     * @param command 上行命令
     * @return 迁移结果
     */
    public RemoteOperationTransition applyUplink(RemoteUplinkCommand command) {
        if (command.getPayloadType() == RemoteUplinkCommand.PayloadType.VEHICLE_STATE_REPORT) {
            // 车况上报与操作状态正交：直接写快照（不关联操作、不入操作账本）
            applyVehicleStateReport(command.getVin(), command.getFields(), null, VehicleFieldSource.VEHICLE_REPORT);
            return RemoteOperationTransition.applied(RemoteOperationEventType.STATE_REPORT, false);
        }
        RemoteOperation operation = operationRepository.findByOperationId(command.getOperationId())
                .orElse(null);
        if (operation == null) {
            log.warn("上行事件无关联操作: messageId={}, operationId={}", command.getMessageId(),
                    command.getOperationId());
            return RemoteOperationTransition.ignored(RemoteOperationEventType.RESULT,
                    RemoteOperationIgnoreReason.CONTRACT_VIOLATION);
        }
        RemoteOperationEventSource source = RemoteOperationEventSource.TBOX;
        if (eventRepository.exists(operation.getOperationId(), source, command.getMessageId())) {
            // 重复投递：唯一键幂等，不再迁移状态
            return RemoteOperationTransition.ignored(RemoteOperationEventType.RESULT,
                    RemoteOperationIgnoreReason.DUPLICATE);
        }
        Instant now = clock.now();
        RemoteOperationTransition transition = switch (command.getPayloadType()) {
            case REMOTE_OPERATION_ACK -> stateMachine.applyAck(operation, command.getAckStatus(),
                    command.getVehicleReasonCode(), now);
            case REMOTE_OPERATION_PROGRESS -> stateMachine.applyProgress(operation, command.getProgressPhase(), now);
            default -> stateMachine.applyResult(operation, command.getOutcome(), command.getVehicleReasonCode(),
                    command.getOccurredAt(), now);
        };
        if (transition.applied()) {
            operationRepository.update(operation);
        }
        recordEvent(operation.getOperationId(), transition.eventType(), source, command.getMessageId(),
                command.getOccurredAt(), now, transition.applied(), transition.ignoreReason(),
                excerpt(command));
        if (command.getPayloadType() == RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_RESULT
                && command.getFields() != null && !command.getFields().isEmpty()) {
            applyVehicleStateReport(operation.getVin(), command.getFields(), operation.getOperationId(),
                    VehicleFieldSource.REFRESH_RESULT);
        }
        applyResultTargets(operation, command, now);
        pushIfNeeded(operation, transition, now);
        return transition;
    }

    /**
     * 应用技术投递事实（{@code vagw.rvo.delivery}，严格 RVO JSON profile）。
     * <p>
     * Adapter 已做全量 profile 校验；此处对直接调用方再做 {@code DOWNLINK_RECEIVED} 非空
     * {@code originalMessageId} 防御性守卫（契约违背 → {@code CONTRACT_VIOLATION}，不查库、不写主表、
     * 不派生 technicalStatus、不推 UMR）。{@code WAKE_GATE/SESSION_RECOVERY} 仅记账不推进业务态。
     *
     * @param fact 投递事实
     * @return 迁移结果
     */
    public RemoteOperationTransition applyDeliveryFact(RemoteDeliveryFactCommand fact) {
        if (fact.stage() == RemoteDeliveryFactCommand.Stage.DOWNLINK_RECEIVED
                && (fact.originalMessageId() == null || fact.originalMessageId().isBlank())) {
            // 防御未来新入口绕过 codec：DOWNLINK 无下行 ID 不得关联推进
            log.warn("投递事实 DOWNLINK_RECEIVED 缺少 original_message_id（契约违背，不推进）: correlationId={}",
                    fact.correlationId());
            return RemoteOperationTransition.ignored(RemoteOperationEventType.DISPATCH_FACT,
                    RemoteOperationIgnoreReason.CONTRACT_VIOLATION);
        }
        RemoteOperation operation = fact.correlationId() == null ? null
                : operationRepository.findByOperationId(fact.correlationId()).orElse(null);
        if (operation == null) {
            log.info("投递事实无关联操作（仅观测）: stage={}, outcome={}, messageId={}", fact.stage(), fact.outcome(),
                    fact.originalMessageId());
            return RemoteOperationTransition.ignored(RemoteOperationEventType.DISPATCH_FACT,
                    fact.stage() == RemoteDeliveryFactCommand.Stage.DOWNLINK_RECEIVED
                            ? RemoteOperationIgnoreReason.CONTRACT_VIOLATION
                            : RemoteOperationIgnoreReason.WAKE_GATE_OBSERVED);
        }
        Instant now = clock.now();
        RemoteOperationTransition transition = stateMachine.applyDeliveryFact(operation,
                fact, properties.getWake().isEnabled(), now);
        if (transition.applied()) {
            operationRepository.update(operation);
        }
        String sourceRef = fact.originalMessageId() != null ? fact.originalMessageId()
                : "delivery:" + fact.stage() + ':' + operation.getOperationId();
        recordEvent(operation.getOperationId(), transition.eventType(), RemoteOperationEventSource.VAGW, sourceRef,
                fact.occurredAt(), now, transition.applied(), transition.ignoreReason(),
                Map.of("payload_type", "vagw.rvo.delivery"));
        pushIfNeeded(operation, transition, now);
        return transition;
    }

    /**
     * 应用唤醒受理事实（{@code vagw.rvo.wake}，§6.2）。
     * <p>
     * {@code accepted=true} <b>仅</b>表示通道受理，不表示已上线/会话恢复/业务成功；会话恢复只认
     * {@code GET /vehicles/{vin}/status} 轮询。拒绝 → 确认未下发（{@code FAILED + WAKE_NOT_SUPPORTED}）。
     *
     * @param wakeRequestId 唤醒幂等键（账本 source_ref）
     * @param operationId   关联操作 ID
     * @param accepted      通道是否受理
     * @param rejectReason  拒绝原因（accepted=true 时忽略）
     * @param occurredAt    事实发生时刻
     * @return 迁移结果
     */
    @Transactional
    public RemoteOperationTransition applyWakeFact(String wakeRequestId, String operationId, boolean accepted,
                                                   String rejectReason, Instant occurredAt) {
        RemoteOperation operation = operationId == null ? null
                : operationRepository.findByOperationId(operationId).orElse(null);
        if (operation == null) {
            log.warn("唤醒事实无关联操作（仅观测）: wakeRequestId={}", wakeRequestId);
            return RemoteOperationTransition.ignored(RemoteOperationEventType.WAKE_ACCEPTED,
                    RemoteOperationIgnoreReason.CONTRACT_VIOLATION);
        }
        String sourceRef = "wake:" + (wakeRequestId != null ? wakeRequestId : operationId);
        if (eventRepository.exists(operation.getOperationId(), RemoteOperationEventSource.VAGW, sourceRef)) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.WAKE_ACCEPTED,
                    RemoteOperationIgnoreReason.DUPLICATE);
        }
        Instant now = clock.now();
        RemoteOperationTransition transition = stateMachine.applyWakeFact(operation, accepted, rejectReason, now);
        if (transition.applied()) {
            operationRepository.update(operation);
        }
        recordEvent(operation.getOperationId(), transition.eventType(), RemoteOperationEventSource.VAGW, sourceRef,
                occurredAt, now, transition.applied(), transition.ignoreReason(),
                Map.of("payload_type", "vagw.rvo.wake"));
        pushIfNeeded(operation, transition, now);
        return transition;
    }

    /**
     * 观测到可信会话恢复（唯一判据 {@code GET /v1/vehicles/{vin}/status} 轮询）。
     *
     * @param operationId 操作 ID
     * @return 迁移结果
     */
    public RemoteOperationTransition observeSessionRestored(String operationId) {
        RemoteOperation operation = operationRepository.findByOperationId(operationId)
                .orElseThrow(() -> new BusinessException(RemoteOperationErrorCode.OPERATION_NOT_FOUND));
        Instant now = clock.now();
        RemoteOperationTransition transition = stateMachine.observeSessionRestored(operation, now);
        if (transition.applied() || operation.getSessionRestoredAt() != null) {
            operationRepository.update(operation);
        }
        recordEvent(operationId, RemoteOperationEventType.SESSION_RESTORED, RemoteOperationEventSource.SYSTEM,
                "session:" + now, now, now, transition.applied(), transition.ignoreReason(), Map.of());
        if (transition.applied() && operation.getState() == RemoteOperationState.CREATED) {
            // 会话恢复复核通过：立即投递（投递前已按 expires_at 复核，过期则直接失败）
            dispatch(operation, now);
        }
        pushIfNeeded(operation, transition, now);
        return transition;
    }

    // ------------------------------------------------------------------ 快照

    /**
     * 快照写入编排（逐字段九条规则 + 历史留痕 + 聚合版本重算）。
     *
     * @param vin           VIN
     * @param reports       车端字段上报
     * @param operationId   来源操作（车况上报为 null）
     * @param source        来源（VEHICLE_REPORT / REFRESH_RESULT）
     */
    @Transactional
    public void applyVehicleStateReport(String vin, List<RemoteFieldReport> reports, String operationId,
                                        VehicleFieldSource source) {
        if (vin == null || reports == null || reports.isEmpty()) {
            return;
        }
        Instant now = clock.now();
        boolean changed = false;
        for (RemoteFieldReport report : reports) {
            changed |= applyField(vin, report, operationId, source, now);
        }
        if (changed) {
            refreshSnapshotVersion(vin, now);
        }
    }

    // ------------------------------------------------------------------ 内部编排

    private boolean applyField(String vin, RemoteFieldReport report, String operationId, VehicleFieldSource source,
                               Instant now) {
        if (report == null || report.fieldCode() == null) {
            return false;
        }
        Optional<net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode> code =
                dictionary.lookup(report.fieldCode());
        VehicleStateSnapshotPolicy.SanitizedQuality sanitized = snapshotPolicy.sanitize(report.quality());
        String reasonCode = sanitized.reasonCode() == null ? null : sanitized.reasonCode().name();
        String value = code.map(fieldCode -> codec.encode(fieldCode, report.rawValue())).orElse(null);
        VehicleFieldQuality quality = sanitized.quality();
        if (code.isPresent() && quality == VehicleFieldQuality.VALID && value == null) {
            // 车端内码无法映射：value=null + UNKNOWN + INVALID（不猜、不透原值）
            quality = VehicleFieldQuality.UNKNOWN;
            reasonCode = net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality.FieldReasonCode.INVALID.name();
        }
        VehicleStateCandidate candidate = new VehicleStateCandidate(vin, report.fieldCode(), value, quality,
                source, report.collectedAt(), report.receivedAt() == null ? now : report.receivedAt(),
                report.sourceVersion(), reasonCode);
        VehicleStateField current = snapshotRepository.findOne(vin, report.fieldCode()).orElse(null);
        SnapshotWriteDecision decision = snapshotPolicy.decide(current, candidate, now);
        int ttlSeconds = properties.cloudTtlSeconds(report.fieldCode());
        boolean applied = false;
        if (decision.applied()) {
            VehicleStateField next = VehicleStateField.builder()
                    .id(current == null ? null : current.getId())
                    .vin(vin)
                    .fieldCode(report.fieldCode())
                    .value(value)
                    .valueType(code.map(net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode::getValueType)
                            .orElse(null))
                    .unit(code.map(net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode::getUnit)
                            .orElse(null))
                    .quality(quality)
                    .source(source)
                    .collectedAt(report.collectedAt())
                    .receivedAt(candidate.receivedAt())
                    .sourceVersion(report.sourceVersion())
                    .cloudTtlSeconds(ttlSeconds)
                    .expiresAt(snapshotPolicy.expiresAt(report.collectedAt(), ttlSeconds))
                    .reasonCode(reasonCode)
                    .rowVersion(current == null ? 1 : current.getRowVersion())
                    .build();
            if (current == null) {
                snapshotRepository.insert(next);
                applied = true;
            } else {
                applied = snapshotRepository.updateIfNotOlder(next, report.collectedAt());
                if (!applied) {
                    decision = SnapshotWriteDecision.discarded(
                            net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateSnapshotLogIgnoreReason
                                    .OUT_OF_ORDER);
                }
            }
        }
        snapshotLogRepository.append(candidate, current, applied,
                applied ? null : decision.ignoreReason(), operationId, now);
        return applied;
    }

    private void refreshSnapshotVersion(String vin, Instant now) {
        List<VehicleStateField> fields = snapshotRepository.findByVin(vin);
        if (fields.isEmpty()) {
            return;
        }
        String version = snapshotPolicy.snapshotVersion(vin, fields, now);
        snapshotRepository.updateSnapshotVersion(vin, version, now);
    }

    private void orchestrateAfterAccept(RemoteOperation operation) {
        Instant now = clock.now();
        VehicleSessionFactPort.SessionFact fact = sessionFactPort.query(operation.getVin());
        if (fact.state() == VehicleSessionFactPort.State.OFFLINE) {
            WakeOutcome outcome = requestWakeIfEnabled(operation, now);
            if (outcome.published()) {
                // 异步唤醒通道：请求已发出 → WAITING_CONNECTION + wake.state=REQUESTED，
                // 受理结论只能由 vagw.rvo.wake 事实（applyWakeFact）给出，禁止在此假装已受理
                operationRepository.update(operation);
                recordEvent(operation.getOperationId(), RemoteOperationEventType.WAKE_REQUESTED,
                        RemoteOperationEventSource.SYSTEM, "wake:" + operation.getOperationId(), now, now, true,
                        null, Map.of("payload_type", "tsp.rvo.wake"));
                return;
            }
            // 通道关闭/发出失败 → 确认未下发：FAILED + WAKE_NOT_SUPPORTED + not_dispatched=1
            RemoteOperationTransition transition = stateMachine.applyWakeFact(operation, false,
                    outcome.rejectReason(), now);
            operationRepository.update(operation);
            recordEvent(operation.getOperationId(), transition.eventType(), RemoteOperationEventSource.SYSTEM,
                    "wake:" + operation.getOperationId(), now, now, transition.applied(),
                    transition.ignoreReason(), Map.of("payload_type", "tsp.rvo.wake"));
            pushIfNeeded(operation, transition, now);
            return;
        }
        dispatch(operation, now);
    }

    /**
     * 发起唤醒（通道关闭 → 直接拒绝；通道可用 → 发出请求并转 WAITING_CONNECTION）
     *
     * @param operation 操作
     * @param now       当前时刻
     * @return 唤醒请求结果
     */
    private WakeOutcome requestWakeIfEnabled(RemoteOperation operation, Instant now) {
        if (!properties.getWake().isEnabled()) {
            return new WakeOutcome(false, "CHANNEL_NOT_CONFIGURED");
        }
        VehicleWakePort.WakeResult result = wakePort.requestWake(operation.getOperationId(), operation.getVin(),
                properties.getWake().getDefaultTimeoutSeconds());
        if (!result.accepted()) {
            // 请求未发出（模式未就绪/通道不可用）：如实拒绝，不进入等待
            return new WakeOutcome(false, result.rejectReason());
        }
        stateMachine.requestWake(operation, now);
        return new WakeOutcome(true, null);
    }

    private void dispatch(RemoteOperation operation, Instant now) {
        RemoteOperationDispatchPort.DownlinkEnvelope envelope = buildEnvelope(operation, now);
        RemoteOperationDispatchPort.DispatchResult result;
        try {
            result = dispatchPort.dispatch(envelope);
        } catch (RuntimeException e) {
            log.error("下行投递异常: operationId={}, error={}", operation.getOperationId(), e.getMessage());
            result = RemoteOperationDispatchPort.DispatchResult.channelNotRegistered(envelope.messageId(), now);
        }
        if (result.accepted()) {
            RemoteDeliveryFactCommand fact = new RemoteDeliveryFactCommand(envelope.messageId(),
                    operation.getOperationId(), operation.getVin(),
                    RemoteDeliveryFactCommand.Stage.DOWNLINK_RECEIVED,
                    RemoteDeliveryFactCommand.Outcome.ACCEPTED, null, true, null, result.occurredAt(),
                    result.gatewayTraceId());
            RemoteOperationTransition transition = stateMachine.applyDeliveryFact(operation, fact,
                    properties.getWake().isEnabled(), now);
            operationRepository.update(operation);
            recordEvent(operation.getOperationId(), transition.eventType(), RemoteOperationEventSource.VAGW,
                    envelope.messageId(), result.occurredAt(), now, transition.applied(),
                    transition.ignoreReason(), Map.of("payload_type", "vagw.rvo.delivery"));
            return;
        }
        // 未确认接管：只记 technicalStatus=UNKNOWN（不推进 DISPATCHED、不伪造成功）
        operation.setDispatchTechnicalStatus(
                net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteDispatchTechnicalStatus.UNKNOWN);
        operationRepository.update(operation);
        recordEvent(operation.getOperationId(), RemoteOperationEventType.DISPATCH_FACT,
                RemoteOperationEventSource.VAGW, envelope.messageId(), result.occurredAt(), now, true, null,
                Map.of("payload_type", "vagw.rvo.delivery"));
    }

    /**
     * 构造下行 Envelope（IOV-TSP-DSN-CR-024 §14.2/§14.4）。
     * <p>
     * {@code message_id} 每次实际传输生成新 ULID（不得由 operationId 固定派生）；{@code request_id}=operationId
     * 全操作不变；{@code idempotency_key=rmt:<operationId>:<attempt>}（P0 attempt 恒 1）。
     */
    private RemoteOperationDispatchPort.DownlinkEnvelope buildEnvelope(RemoteOperation operation, Instant now) {
        return new RemoteOperationDispatchPort.DownlinkEnvelope(
                RemoteOperationIdGenerator.nextMessageId(),
                operation.getOperationId(),
                properties.getDispatch().getService(),
                properties.getDispatch().getProtocolVersion(),
                "rmt:" + operation.getOperationId() + ":1",
                operation.getExpiresAt().toEpochMilli(),
                now.toEpochMilli(),
                operation.getVin(),
                RemoteOperationDispatchPort.PayloadTypes.REMOTE_OPERATION_REQUEST,
                buildRequestPayload(operation));
    }

    private RemoteOperationRequestPayload buildRequestPayload(RemoteOperation operation) {
        return new RemoteOperationRequestPayload(
                operation.getOperationType(),
                buildRequestTargets(parseJsonList(operation.getTargetKeys())),
                buildRequestParameters(parseJsonMap(operation.getOperationParams())),
                parseJsonList(operation.getRequestedFields()),
                operation.getCapabilityVersion());
    }

    /**
     * 平铺 targets：领域账本仅保留 target_key（P1 未解冻，目标级 action/positionPercent 无持久化列）。
     * 缺省不填充：action/positionPercent 保持 null，由车端按操作类型推导。
     */
    private List<RemoteOperationRequestPayload.Target> buildRequestTargets(List<String> targetKeys) {
        if (targetKeys == null || targetKeys.isEmpty()) {
            return List.of();
        }
        List<RemoteOperationRequestPayload.Target> targets = new ArrayList<>(targetKeys.size());
        for (String targetKey : targetKeys) {
            if (targetKey == null || targetKey.isBlank()) {
                continue;
            }
            targets.add(new RemoteOperationRequestPayload.Target(targetKey, null, null));
        }
        return targets;
    }

    /**
     * 操作级参数 → 显式领域参数（未知键 fail-closed，不静默丢弃；不补业务默认值）。
     */
    private RemoteOperationRequestPayload.Parameters buildRequestParameters(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return new RemoteOperationRequestPayload.Parameters(null, null, null, null, null);
        }
        for (String key : raw.keySet()) {
            if (!REMOTE_PARAMETER_KEYS.contains(key)) {
                throw new IllegalArgumentException("未知操作参数键: " + key);
            }
        }
        return new RemoteOperationRequestPayload.Parameters(
                stringParameter(raw, "mode"),
                intParameter(raw, "durationSeconds"),
                decimalParameter(raw, "targetTempCelsius"),
                stringParameter(raw, "zone"),
                intParameter(raw, "durationMinutes"));
    }

    private String stringParameter(Map<String, Object> raw, String key) {
        Object value = raw.get(key);
        return value == null ? null : value.toString();
    }

    private Integer intParameter(Map<String, Object> raw, String key) {
        Object value = raw.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        return Integer.valueOf(value.toString());
    }

    private BigDecimal decimalParameter(Map<String, Object> raw, String key) {
        Object value = raw.get(key);
        if (value == null) {
            return null;
        }
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }

    private void applyResultTargets(RemoteOperation operation, RemoteUplinkCommand command, Instant now) {
        if (command.getTargets() == null || operation.getOperationId() == null) {
            return;
        }
        for (RemoteTargetReport report : command.getTargets()) {
            if (report == null || report.targetKey() == null) {
                continue;
            }
            RemoteOperationTargetState state = parseTargetState(report.state());
            String reason = VehicleReasonCodeMapper.successCode(report.vehicleReasonCode()) ? null
                    : Optional.ofNullable(reasonCodeMapper.map(report.vehicleReasonCode()))
                    .map(Enum::name).orElse(null);
            targetRepository.updateResult(operation.getOperationId(), report.targetKey(), state, reason, now);
        }
    }

    private RemoteOperationTargetState parseTargetState(String state) {
        if (state == null || state.isBlank()) {
            return RemoteOperationTargetState.UNKNOWN;
        }
        try {
            return RemoteOperationTargetState.valueOf(state.trim());
        } catch (IllegalArgumentException e) {
            return RemoteOperationTargetState.UNKNOWN;
        }
    }

    private boolean settle(RemoteOperation operation, Instant now) {
        if (operation.terminal()) {
            return false;
        }
        RemoteOperationTransition transition = stateMachine.settle(operation, now, properties.timeouts());
        if (transition.applied()) {
            operationRepository.update(operation);
            recordEvent(operation.getOperationId(), transition.eventType(), RemoteOperationEventSource.SYSTEM,
                    "settle:" + now, now, now, true, null, Map.of());
            pushIfNeeded(operation, transition, now);
            return true;
        }
        return false;
    }

    private RemoteOperation newOperation(String accountId, String vin, String idempotencyKey, String digest,
                                         RemoteOperationRequestValidator.ValidatedOperation validated, Instant now) {
        return RemoteOperation.builder()
                .operationId(RemoteOperationIdGenerator.nextOperationId())
                .callerScope(RemoteOperationCallerScope.MOBILE)
                .accountId(accountId)
                .vin(vin)
                .operationType(validated.type().name())
                .state(RemoteOperationState.CREATED)
                .idempotencyKey(idempotencyKey)
                .requestDigest(digest)
                .operationParams(toJson(validated.parameters()))
                .requestedFields(toJson(validated.requestedFields()))
                .targetKeys(toJson(validated.targets().stream()
                        .map(RemoteOperationDigestInput.Target::targetKey).toList()))
                .capabilityVersion(capabilityPolicy.catalog().version())
                .fieldDictionaryVersion(dictionary.version())
                .acceptedAt(now)
                .expiresAt(now.plus(properties.getOperation().getTtl()))
                .stateChangedAt(now)
                .rowVersion(1)
                .build();
    }

    private RemoteOperationAcceptedVo resolveInsertConflict(String accountId, String vin, String operationType,
                                                            String idempotencyKey, String digest, Instant now) {
        Optional<RemoteOperation> byScope = operationRepository.findByIdempotencyScope(
                RemoteOperationCallerScope.MOBILE, accountId, vin, operationType, idempotencyKey);
        if (byScope.isPresent()) {
            RemoteOperation operation = byScope.get();
            if (!operation.replayable(digest)) {
                throw new BusinessException(
                        net.hwyz.iov.cloud.iov.tsp.service.common.exception.UserVehicleBindingErrorCode
                                .IDEMPOTENCY_CONFLICT);
            }
            return toAcceptedVo(operation, true);
        }
        Optional<RemoteOperation> inFlight = operationRepository.findInFlightByVin(vin);
        if (inFlight.isPresent()) {
            throw new RemoteOperationConflictException(RemoteOperationErrorCode.OPERATION_CONFLICT,
                    inFlight.get().getOperationId());
        }
        throw new BusinessException(RemoteOperationErrorCode.REMOTE_CONTROL_DEPENDENCY_UNAVAILABLE);
    }

    private void enforceRateLimit(RemoteRateLimiter.Category category, String accountId, String vin, Instant now) {
        RemoteRateLimiter.Decision decision = rateLimiter.check(category, accountId, vin, now);
        if (decision.limited()) {
            throw new RemoteRateLimitedException(RemoteOperationErrorCode.RATE_LIMITED, decision.retryAfterSeconds());
        }
    }

    private void requireEnabled() {
        if (!properties.isEnabled()) {
            // 回滚开关：关闭态不新建操作、不下发（已受理操作按 expires_at 自然收敛）
            throw new BusinessException(RemoteOperationErrorCode.REMOTE_CONTROL_DEPENDENCY_UNAVAILABLE,
                    "远程操作模块已关闭（tsp.remote-operation.enabled=false）");
        }
    }

    private String requireVin(String rawVin) {
        if (!VinNormalizer.isValid(rawVin)) {
            throw new BusinessException(
                    net.hwyz.iov.cloud.iov.tsp.service.common.exception.UserVehicleBindingErrorCode.INVALID_REQUEST,
                    "VIN 非法");
        }
        return VinNormalizer.normalize(rawVin);
    }

    private String digest(RemoteOperationRequestValidator.ValidatedOperation validated, String vin) {
        RemoteOperationDigestInput input = new RemoteOperationDigestInput(validated.type().name(), vin,
                validated.requestedFields(), validated.targets(), validated.parameters());
        return RemoteOperationCanonicalJson.requestDigest(input);
    }

    private boolean retentionExpired(RemoteOperation operation, Instant now) {
        return operation.getAcceptedAt() != null && now.isAfter(operation.getAcceptedAt()
                .plus(properties.getApi().getIdempotencyRetention()));
    }

    // ------------------------------------------------------------------ 结果触达（UMR）

    /**
     * 终态结果触达（IOV-TSP-DSN-CR-023 §6.6 J4，v0.10 本期接入）。
     * <p>
     * 触发条件唯一：迁移已应用（{@code transition.applied()}，即 {@code state} 条件更新命中）且新态∈终态；
     * 四条路径（车端结果、投递事实拒绝、唤醒通道拒绝、超时结算）共用本方法。
     * 以事实账本 {@code event_type=RESULT_PUSH}（{@code source=SYSTEM}、{@code source_ref=push:<operationId>}）
     * 判重，同一操作至多投递一次；<b>TSP 不重试</b>（重试与最终投递状态归 UMR）。
     * 推送失败只记 {@code applied=0} 并告警，<b>绝不</b>改写操作事实、状态机与查询响应。
     *
     * @param operation  操作（已落库）
     * @param transition 迁移结果
     * @param now        当前时刻
     */
    private void pushIfNeeded(RemoteOperation operation, RemoteOperationTransition transition, Instant now) {
        if (operation == null || transition == null || !transition.applied() || !operation.terminal()) {
            return;
        }
        if (!properties.getPush().isEnabled()) {
            return;
        }
        String sourceRef = "push:" + operation.getOperationId();
        if (eventRepository.exists(operation.getOperationId(), RemoteOperationEventSource.SYSTEM, sourceRef)) {
            return;
        }
        Instant occurredAt = operation.getFinishedAt() != null ? operation.getFinishedAt() : now;
        RemoteOperationResultPushPort.PushReceipt receipt;
        try {
            receipt = resultPushPort.push(new RemoteOperationResultPushPort.PushCommand(
                    operation.getOperationId(), operation.getAccountId(), operation.getVin(),
                    operation.getState().name(), occurredAt));
        } catch (RuntimeException e) {
            receipt = RemoteOperationResultPushPort.PushReceipt.ofFailed("PUSH_ADAPTER_ERROR");
        }
        if (!receipt.accepted()) {
            log.warn("结果触达未受理（不影响操作事实）: operationId={}, state={}, reason={}",
                    operation.getOperationId(), operation.getState(), receipt.failReason());
        }
        recordEvent(operation.getOperationId(), RemoteOperationEventType.RESULT_PUSH,
                RemoteOperationEventSource.SYSTEM, sourceRef, occurredAt, now, receipt.accepted(), null,
                Map.of("payload_type", "umr.notification.push"));
    }

    private void recordEvent(String operationId, RemoteOperationEventType type, RemoteOperationEventSource source,
                             String sourceRef, Instant occurredAt, Instant now, boolean applied,
                             RemoteOperationIgnoreReason ignoreReason, Map<String, Object> excerpt) {
        RemoteOperationEvent event = RemoteOperationEvent.builder()
                .operationId(operationId)
                .eventType(type)
                .source(source)
                .sourceRef(sourceRef == null ? type.name() + ':' + now : sourceRef)
                .occurredAt(occurredAt)
                .receivedAt(now)
                .applied(applied)
                .ignoreReason(ignoreReason)
                .payloadDigest(DigestUtils.sha256Hex(String.valueOf(excerpt)))
                .payloadExcerpt(sanitizeExcerpt(excerpt))
                .build();
        eventRepository.append(event);
    }

    /**
     * 摘录白名单（§5.3）：仅六个键，其余丢弃（含 parameters/targets/fields[].value）。
     */
    private Map<String, Object> sanitizeExcerpt(Map<String, Object> excerpt) {
        if (excerpt == null || excerpt.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> filtered = new LinkedHashMap<>();
        for (String key : List.of("payload_type", "message_id", "outcome", "reasonCode", "vehicleReasonCode",
                "fieldCode")) {
            if (excerpt.containsKey(key)) {
                filtered.put(key, excerpt.get(key));
            }
        }
        return filtered;
    }

    private Map<String, Object> excerpt(RemoteUplinkCommand command) {
        Map<String, Object> excerpt = new LinkedHashMap<>();
        excerpt.put("payload_type", command.getPayloadType() == null ? null : command.getPayloadType().name());
        // message_id 仅存 8 位摘要前缀（不存原值）
        excerpt.put("message_id", command.getMessageId() == null ? null
                : DigestUtils.sha256Hex(command.getMessageId()).substring(0, 8));
        excerpt.put("outcome", command.getOutcome());
        excerpt.put("vehicleReasonCode", command.getVehicleReasonCode());
        return excerpt;
    }

    // ------------------------------------------------------------------ VO 装配

    private RemoteOperationAcceptedVo toAcceptedVo(RemoteOperation operation, boolean replay) {
        return RemoteOperationAcceptedVo.builder()
                .operationId(operation.getOperationId())
                .vin(operation.getVin())
                .operationType(operation.getOperationType())
                .state(operation.getState())
                .accepted(true)
                .idempotentReplay(replay)
                .acceptedAt(operation.getAcceptedAt())
                .expiresAt(operation.getExpiresAt())
                .links(RemoteOperationLinksVo.builder()
                        .self("/api/mobile/remote-operation/v1/operations/" + operation.getOperationId()).build())
                .build();
    }

    private RemoteOperationVo toOperationVo(RemoteOperation operation, Instant now) {
        List<RemoteOperationTargetRepository.TargetResult> targets =
                targetRepository.findByOperationId(operation.getOperationId());
        List<RemoteOperationTargetResultVo> targetVos = targets.stream()
                .map(target -> RemoteOperationTargetResultVo.builder()
                        .targetKey(target.targetKey()).state(target.state()).reasonCode(target.reasonCode()).build())
                .toList();
        List<VehicleStateField> snapshotFields = snapshotRepository.findByVin(operation.getVin());
        List<String> missingFields = missingFields(operation, snapshotFields);
        RemoteOperationResultVo result = RemoteOperationResultVo.builder()
                .outcome(operation.getOutcome())
                .reasonCode(operation.getReasonCode() == null ? null : operation.getReasonCode().name())
                .vehicleResultAt(operation.getVehicleResultAt())
                .vehicleStateConfirmed(operation.isVehicleStateConfirmed())
                .targets(targetVos)
                .fields(List.of())
                .missingFields(missingFields)
                .build();
        return RemoteOperationVo.builder()
                .operationId(operation.getOperationId())
                .vin(operation.getVin())
                .operationType(operation.getOperationType())
                .state(operation.getState())
                .stateChangedAt(operation.getStateChangedAt())
                .acceptedAt(operation.getAcceptedAt())
                .expiresAt(operation.getExpiresAt())
                .timeline(RemoteOperationTimelineVo.builder()
                        .dispatchedAt(operation.getDispatchedAt())
                        .acknowledgedAt(operation.getAcknowledgedAt())
                        .executingAt(operation.getExecutingAt())
                        .finishedAt(operation.getFinishedAt())
                        .timedOutAt(operation.getTimedOutAt())
                        .build())
                .dispatch(RemoteOperationDispatchVo.builder()
                        .technicalStatus(operation.getDispatchTechnicalStatus())
                        .gatewayTraceId(operation.getGatewayTraceId())
                        .dispatchedAt(operation.getDispatchedAt())
                        .reason(operation.isNotDispatched() ? "NOT_DISPATCHED" : null)
                        .build())
                .wake(RemoteOperationWakeVo.builder()
                        .requested(operation.isWakeRequired()
                                || operation.getWakeState() != null)
                        .state(operation.getWakeState())
                        .requestedAt(operation.getWakeRequestedAt())
                        .acceptedAt(operation.getWakeAcceptedAt())
                        .sessionRestoredAt(operation.getSessionRestoredAt())
                        .timeoutAt(operation.getWakeTimeoutAt())
                        .reasonCode(operation.getWakeReason())
                        .build())
                .result(result)
                .lateResult(operation.getLateOutcome() == null && operation.getLateVehicleResultAt() == null
                        ? null
                        : RemoteOperationLateResultVo.builder()
                        .outcome(operation.getLateOutcome())
                        .vehicleResultAt(operation.getLateVehicleResultAt())
                        .recordedAt(operation.getStateChangedAt())
                        .build())
                .lastUpdatedAt(now)
                .build();
    }

    private List<String> missingFields(RemoteOperation operation, List<VehicleStateField> snapshotFields) {
        if (!"STATE_REFRESH".equals(operation.getOperationType())) {
            return List.of();
        }
        List<String> requested = parseJsonList(operation.getRequestedFields());
        if (requested.isEmpty()) {
            requested = capabilityPolicy.requiredFields();
        }
        List<String> missing = new ArrayList<>();
        for (String fieldCode : requested) {
            boolean valid = snapshotFields.stream().anyMatch(field -> fieldCode.equals(field.getFieldCode())
                    && field.getQuality() == VehicleFieldQuality.VALID);
            if (!valid) {
                missing.add(fieldCode);
            }
        }
        return missing;
    }

    private VehicleStateSnapshotVo toSnapshotVo(String vin, List<VehicleStateField> fields, Instant now) {
        Map<String, VehicleStateField> byCode = new LinkedHashMap<>();
        fields.stream().sorted(Comparator.comparing(VehicleStateField::getFieldCode))
                .forEach(field -> byCode.put(field.getFieldCode(), field));
        List<String> codes = new ArrayList<>(capabilityPolicy.supportedFields());
        capabilityPolicy.unsupportedFields().stream().filter(code -> !codes.contains(code)).forEach(codes::add);
        byCode.keySet().stream().filter(code -> !codes.contains(code) && dictionary.inDirectory(code))
                .forEach(codes::add);
        List<VehicleStateFieldVo> fieldVos = new ArrayList<>(codes.size());
        for (String code : codes) {
            fieldVos.add(toFieldVo(code, byCode.get(code), now));
        }
        VehicleSnapshotOverallQuality overall = snapshotPolicy.overallQuality(fields,
                capabilityPolicy.requiredFields(), now);
        String version = fields.isEmpty() ? null
                : Optional.ofNullable(fields.get(0).getSnapshotVersion())
                .orElse(snapshotPolicy.snapshotVersion(vin, fields, now));
        return VehicleStateSnapshotVo.builder()
                .vin(vin)
                .snapshotAt(snapshotPolicy.snapshotAt(fields).orElse(null))
                .oldestCollectedAt(snapshotPolicy.oldestCollectedAt(fields).orElse(null))
                .overallQuality(overall)
                .isRealtime(false)
                .snapshotVersion(version)
                .capabilities(RemoteCapabilityVo.builder()
                        .version(capabilityPolicy.catalog().version())
                        .supportedOperations(capabilityPolicy.supportedOperations())
                        .supportedFields(capabilityPolicy.supportedFields())
                        .unsupportedFields(capabilityPolicy.unsupportedFields())
                        .build())
                .fields(fieldVos)
                .build();
    }

    private VehicleStateFieldVo toFieldVo(String fieldCode, VehicleStateField field, Instant now) {
        var code = dictionary.lookup(fieldCode);
        if (field == null) {
            boolean unsupported = capabilityPolicy.unsupportedFields().contains(fieldCode);
            return VehicleStateFieldVo.builder()
                    .fieldCode(fieldCode)
                    .value(null)
                    .valueType(code.map(net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode::getValueType)
                            .orElse(null))
                    .unit(code.map(net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode::getUnit)
                            .orElse(null))
                    .quality(unsupported ? VehicleFieldQuality.UNSUPPORTED : VehicleFieldQuality.UNKNOWN)
                    .source(null)
                    .quality(unsupported ? VehicleFieldQuality.UNSUPPORTED : VehicleFieldQuality.UNKNOWN)
                    .collectedAt(null)
                    .receivedAt(null)
                    .expiresAt(null)
                    .reasonCode(unsupported
                            ? net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality.FieldReasonCode
                            .NOT_SUPPORTED.name()
                            : net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality.FieldReasonCode
                            .NOT_YET_REPORTED.name())
                    .build();
        }
        VehicleFieldQuality displayQuality = snapshotPolicy.displayQuality(field, now);
        return VehicleStateFieldVo.builder()
                .fieldCode(fieldCode)
                .value(code.map(fieldCodeEnum -> codec.decode(fieldCodeEnum, field.getValue())).orElse(field.getValue()))
                .valueType(code.map(net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode::getValueType)
                        .orElse(field.getValueType()))
                .unit(code.map(net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode::getUnit)
                        .orElse(field.getUnit()))
                .quality(displayQuality)
                .source(field.getSource())
                .collectedAt(field.getCollectedAt())
                .receivedAt(field.getReceivedAt())
                .expiresAt(field.getExpiresAt())
                .reasonCode(snapshotPolicy.displayReasonCode(field, now))
                .build();
    }

    // ------------------------------------------------------------------ JSON 辅助

    private String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> parseJsonList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return JSON.readValue(json, List.class);
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * 唤醒结果（内部传递）
     *
     * @param accepted     通道是否受理
     * @param rejectReason 拒绝原因
     * @author hwyz_leo
     */
    private record WakeOutcome(boolean published, String rejectReason) {
    }
}
