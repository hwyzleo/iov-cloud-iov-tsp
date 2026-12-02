package net.hwyz.iov.cloud.iov.tsp.service.domain.service;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteDispatchTechnicalStatus;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationOutcome;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationReasonCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteWakeState;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperation;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEventType;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationIgnoreReason;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationTimeouts;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationTransition;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand;

import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 远程操作九态状态机（IOV-TSP-DSN-CR-023 §3.6 / §7.12.3，无 I/O）。
 * <p>
 * 职责边界：
 * <ul>
 *   <li><b>只</b>按允许迁移表推进状态，其余一律返回 {@code applied=false}（记
 *       {@code STATE_NOT_ADVANCEABLE}），不静默纠正；</li>
 *   <li>四个终态受保护：迟到可信终态只写 {@code lateOutcome/lateVehicleResultAt}，
 *       <b>不改写 {@code state}/{@code stateChangedAt}</b>；</li>
 *   <li>{@code Result{outcome=UNKNOWN}} → {@code TIMED_OUT + RESULT_UNKNOWN}（区别于无结果的
 *       {@code TIMEOUT_NO_RESULT}），且 {@code result.outcome} 保持 null；</li>
 *   <li>三条正交事实（业务状态 / 技术投递 / 唤醒）互不替代。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
public class RemoteOperationStateMachine {

    /**
     * 允许迁移表（其余一律拒绝）
     */
    private static final Map<RemoteOperationState, Set<RemoteOperationState>> ALLOWED =
            new EnumMap<>(RemoteOperationState.class);

    static {
        ALLOWED.put(RemoteOperationState.CREATED, EnumSet.of(RemoteOperationState.WAITING_CONNECTION,
                RemoteOperationState.DISPATCHED, RemoteOperationState.FAILED, RemoteOperationState.TIMED_OUT));
        ALLOWED.put(RemoteOperationState.WAITING_CONNECTION, EnumSet.of(RemoteOperationState.CREATED,
                RemoteOperationState.FAILED, RemoteOperationState.TIMED_OUT));
        ALLOWED.put(RemoteOperationState.DISPATCHED, EnumSet.of(RemoteOperationState.ACKNOWLEDGED,
                RemoteOperationState.EXECUTING, RemoteOperationState.SUCCEEDED, RemoteOperationState.PARTIAL,
                RemoteOperationState.FAILED, RemoteOperationState.TIMED_OUT));
        ALLOWED.put(RemoteOperationState.ACKNOWLEDGED, EnumSet.of(RemoteOperationState.EXECUTING,
                RemoteOperationState.SUCCEEDED, RemoteOperationState.PARTIAL, RemoteOperationState.FAILED,
                RemoteOperationState.TIMED_OUT));
        ALLOWED.put(RemoteOperationState.EXECUTING, EnumSet.of(RemoteOperationState.SUCCEEDED,
                RemoteOperationState.PARTIAL, RemoteOperationState.FAILED, RemoteOperationState.TIMED_OUT));
        // 四个终态无出边
    }

    private final VehicleReasonCodeMapper reasonCodeMapper;

    public RemoteOperationStateMachine(VehicleReasonCodeMapper reasonCodeMapper) {
        this.reasonCodeMapper = reasonCodeMapper;
    }

    /**
     * 迁移是否被允许
     *
     * @param from 当前状态
     * @param to   目标状态
     * @return true 表示允许
     */
    public static boolean canTransition(RemoteOperationState from, RemoteOperationState to) {
        if (from == null || to == null) {
            return false;
        }
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    /**
     * 受理：落库 CREATED。
     *
     * @param operation 操作
     * @param now       受理时刻
     * @return 迁移结果
     */
    public RemoteOperationTransition accept(RemoteOperation operation, Instant now) {
        operation.setState(RemoteOperationState.CREATED);
        operation.setStateChangedAt(now);
        return RemoteOperationTransition.applied(RemoteOperationEventType.ACCEPTED, true);
    }

    /**
     * 技术投递事实（§6.3.2 四值派生；EX-02 分支只记账）。
     * <p>
     * 禁止映射：OFFLINE→UNKNOWN、REJECTED→OFFLINE、UNKNOWN→ACCEPTED、任一技术事实→业务终态。
     *
     * @param operation   操作
     * @param fact        投递事实
     * @param wakeEnabled 唤醒通道是否启用（决定 OFFLINE 的受控原因码）
     * @param now         当前时刻
     * @return 迁移结果
     */
    public RemoteOperationTransition applyDeliveryFact(RemoteOperation operation, RemoteDeliveryFactCommand fact,
                                                      boolean wakeEnabled, Instant now) {
        if (fact.stage() != RemoteDeliveryFactCommand.Stage.DOWNLINK_RECEIVED) {
            // EX-02：WAKE_GATE / SESSION_RECOVERY 仅观测，不推进任何业务态、不写 technical_status
            return RemoteOperationTransition.ignored(RemoteOperationEventType.DISPATCH_FACT,
                    RemoteOperationIgnoreReason.WAKE_GATE_OBSERVED);
        }
        if (operation.terminal()) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.DISPATCH_FACT,
                    RemoteOperationIgnoreReason.TERMINAL_PROTECTED);
        }
        operation.setGatewayTraceId(fact.gatewayTraceId());
        switch (fact.outcome()) {
            case ACCEPTED -> {
                operation.setDispatchTechnicalStatus(RemoteDispatchTechnicalStatus.ACCEPTED);
                operation.setDispatchedAt(now);
                if (transition(operation, RemoteOperationState.DISPATCHED, now)) {
                    return RemoteOperationTransition.applied(RemoteOperationEventType.DISPATCH_FACT, true);
                }
                return RemoteOperationTransition.ignored(RemoteOperationEventType.DISPATCH_FACT,
                        RemoteOperationIgnoreReason.DUPLICATE);
            }
            case REJECTED -> {
                boolean offline = "VEHICLE_OFFLINE".equalsIgnoreCase(fact.reason());
                operation.setDispatchTechnicalStatus(offline ? RemoteDispatchTechnicalStatus.OFFLINE
                        : RemoteDispatchTechnicalStatus.REJECTED);
                operation.setNotDispatched(true);
                RemoteOperationReasonCode reason = offline && !wakeEnabled
                        ? RemoteOperationReasonCode.WAKE_NOT_SUPPORTED
                        : RemoteOperationReasonCode.DISPATCH_TECHNICAL_REJECTED;
                return finishFailed(operation, reason, now);
            }
            default -> {
                // OUTCOME_UNKNOWN：结果未知，不得提升为成功、不得记为 OFFLINE
                operation.setDispatchTechnicalStatus(RemoteDispatchTechnicalStatus.UNKNOWN);
                if (transition(operation, RemoteOperationState.TIMED_OUT, now)) {
                    operation.setTimedOutAt(now);
                    operation.setFinishedAt(now);
                    operation.setOutcome(null);
                    operation.setReasonCode(RemoteOperationReasonCode.TIMEOUT_NO_RESULT);
                    return RemoteOperationTransition.applied(RemoteOperationEventType.DISPATCH_FACT, true);
                }
                return RemoteOperationTransition.ignored(RemoteOperationEventType.DISPATCH_FACT,
                        RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
            }
        }
    }

    /**
     * 车端 Ack（§3.6 上行映射）。
     *
     * @param operation         操作
     * @param ackStatus         回执状态
     * @param vehicleReasonCode 车端原始数字码（可空）
     * @param now               当前时刻
     * @return 迁移结果
     */
    public RemoteOperationTransition applyAck(RemoteOperation operation, RemoteUplinkCommand.AckStatus ackStatus,
                                              Integer vehicleReasonCode, Instant now) {
        if (operation.terminal()) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.TBOX_ACK,
                    RemoteOperationIgnoreReason.TERMINAL_PROTECTED);
        }
        switch (ackStatus) {
            case ACCEPTED -> {
                operation.setAcknowledgedAt(now);
                if (transition(operation, RemoteOperationState.ACKNOWLEDGED, now)) {
                    return RemoteOperationTransition.applied(RemoteOperationEventType.TBOX_ACK, true);
                }
                return RemoteOperationTransition.ignored(RemoteOperationEventType.TBOX_ACK,
                        RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
            }
            case REJECTED -> {
                operation.setAcknowledgedAt(now);
                retainVehicleCode(operation, vehicleReasonCode);
                RemoteOperationReasonCode reason = reasonCodeMapper.map(vehicleReasonCode,
                        RemoteOperationReasonCode.VEHICLE_INTERNAL);
                return finishFailed(operation, reason, now);
            }
            default -> {
                // DUPLICATE：不改状态，applied=0
                return RemoteOperationTransition.ignored(RemoteOperationEventType.TBOX_ACK,
                        RemoteOperationIgnoreReason.DUPLICATE);
            }
        }
    }

    /**
     * 车端进度（可选能力；VALIDATING/DISPATCHING 仅记时间线）。
     *
     * @param operation 操作
     * @param phase     进度阶段
     * @param now       当前时刻
     * @return 迁移结果
     */
    public RemoteOperationTransition applyProgress(RemoteOperation operation,
                                                   RemoteUplinkCommand.ProgressPhase phase, Instant now) {
        if (operation.terminal()) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.PROGRESS,
                    RemoteOperationIgnoreReason.TERMINAL_PROTECTED);
        }
        if (phase != RemoteUplinkCommand.ProgressPhase.EXECUTING) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.PROGRESS,
                    RemoteOperationIgnoreReason.DUPLICATE);
        }
        operation.setExecutingAt(now);
        if (transition(operation, RemoteOperationState.EXECUTING, now)) {
            return RemoteOperationTransition.applied(RemoteOperationEventType.PROGRESS, true);
        }
        return RemoteOperationTransition.ignored(RemoteOperationEventType.PROGRESS,
                RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
    }

    /**
     * 车端结果（含迟到结果与显式未知）。
     *
     * @param operation         操作
     * @param outcome           车端 outcome 字面量
     * @param vehicleReasonCode 车端原始数字码
     * @param occurredAt        车端事实时刻
     * @param now               当前时刻
     * @return 迁移结果
     */
    public RemoteOperationTransition applyResult(RemoteOperation operation, String outcome, Integer vehicleReasonCode,
                                                 Instant occurredAt, Instant now) {
        RemoteOperationOutcome parsed = parseOutcome(outcome);
        if (parsed == null) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.RESULT,
                    RemoteOperationIgnoreReason.CONTRACT_VIOLATION);
        }
        if (operation.terminal()) {
            // 迟到结果：只写 late_result_*，不改写 state / stateChangedAt
            operation.setLateVehicleResultAt(occurredAt);
            operation.setLateOutcome(parsed.externalTerminal() ? parsed : RemoteOperationOutcome.FAILED);
            retainVehicleCode(operation, vehicleReasonCode);
            return RemoteOperationTransition.applied(RemoteOperationEventType.LATE_RESULT, false);
        }
        if (parsed == RemoteOperationOutcome.UNKNOWN) {
            // 车端显式未知：TIMED_OUT + RESULT_UNKNOWN（outcome 对外保持 null）
            retainVehicleCode(operation, vehicleReasonCode);
            operation.setVehicleResultAt(occurredAt);
            if (transition(operation, RemoteOperationState.TIMED_OUT, now)) {
                operation.setTimedOutAt(now);
                operation.setFinishedAt(now);
                operation.setOutcome(null);
                operation.setReasonCode(RemoteOperationReasonCode.RESULT_UNKNOWN);
                ensureNotDispatched(operation);
                return RemoteOperationTransition.applied(RemoteOperationEventType.RESULT, true);
            }
            return RemoteOperationTransition.ignored(RemoteOperationEventType.RESULT,
                    RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
        }
        RemoteOperationState target = switch (parsed) {
            case SUCCEEDED -> RemoteOperationState.SUCCEEDED;
            case PARTIAL -> RemoteOperationState.PARTIAL;
            default -> RemoteOperationState.FAILED;
        };
        if (!transition(operation, target, now)) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.RESULT,
                    RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
        }
        retainVehicleCode(operation, vehicleReasonCode);
        operation.setVehicleResultAt(occurredAt);
        operation.setOutcome(parsed);
        operation.setFinishedAt(now);
        operation.setReasonCode(resolveResultReason(parsed, vehicleReasonCode));
        return RemoteOperationTransition.applied(RemoteOperationEventType.RESULT, true);
    }

    /**
     * 唤醒请求（仅记录唤醒事实，不推进业务状态）。
     *
     * @param operation 操作
     * @param now       请求时刻
     * @return 迁移结果
     */
    public RemoteOperationTransition requestWake(RemoteOperation operation, Instant now) {
        operation.setWakeRequired(true);
        operation.setWakeState(RemoteWakeState.REQUESTED);
        operation.setWakeRequestedAt(now);
        if (transition(operation, RemoteOperationState.WAITING_CONNECTION, now)) {
            return RemoteOperationTransition.applied(RemoteOperationEventType.WAKE_REQUESTED, true);
        }
        return RemoteOperationTransition.ignored(RemoteOperationEventType.WAKE_REQUESTED,
                RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
    }

    /**
     * 唤醒通道事实（{@code vagw.rvo.wake}）：只置唤醒态，不推进业务态、不推断会话恢复。
     *
     * @param operation    操作
     * @param accepted     通道是否受理（仅通道受理语义）
     * @param rejectReason 拒绝原因（通道词表原值）
     * @param now          当前时刻
     * @return 迁移结果
     */
    public RemoteOperationTransition applyWakeFact(RemoteOperation operation, boolean accepted,
                                                   String rejectReason, Instant now) {
        if (accepted) {
            operation.setWakeState(RemoteWakeState.ACCEPTED);
            operation.setWakeAcceptedAt(now);
            return RemoteOperationTransition.applied(RemoteOperationEventType.WAKE_ACCEPTED, false);
        }
        operation.setWakeState(RemoteWakeState.REJECTED);
        operation.setWakeReason(rejectReason);
        // 唤醒通道未配置/拒绝 = 确认未下发（不得进入 WAITING_CONNECTION 假装等待）
        operation.setNotDispatched(true);
        if (operation.terminal()) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.WAKE_ACCEPTED,
                    RemoteOperationIgnoreReason.TERMINAL_PROTECTED);
        }
        // 唤醒通道未配置/拒绝：确认未下发 → FAILED + WAKE_NOT_SUPPORTED（本期离线默认）
        return finishFailed(operation, RemoteOperationReasonCode.WAKE_NOT_SUPPORTED, now);
    }

    /**
     * 会话恢复观测（唯一判据为 {@code GET /v1/vehicles/{vin}/status} 轮询）。
     * <p>
     * 复核通过后由 WAITING_CONNECTION 回到 CREATED 以便投递；复核不通过（已过期）直接失败。
     *
     * @param operation 操作
     * @param now       当前时刻
     * @return 迁移结果
     */
    public RemoteOperationTransition observeSessionRestored(RemoteOperation operation, Instant now) {
        operation.setSessionRestoredAt(now);
        if (operation.terminal()) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.SESSION_RESTORED,
                    RemoteOperationIgnoreReason.TERMINAL_PROTECTED);
        }
        if (operation.getExpiresAt() != null && !now.isBefore(operation.getExpiresAt())) {
            return finishFailed(operation, RemoteOperationReasonCode.OPERATION_EXPIRED_BEFORE_DISPATCH, now);
        }
        operation.setWakeState(RemoteWakeState.SESSION_RESTORED);
        if (transition(operation, RemoteOperationState.CREATED, now)) {
            return RemoteOperationTransition.applied(RemoteOperationEventType.SESSION_RESTORED, true);
        }
        return RemoteOperationTransition.ignored(RemoteOperationEventType.SESSION_RESTORED,
                RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
    }

    /**
     * 超时结算（有界扫描 + 查询惰性兜底共用）。
     * <p>
     * 顺序：唤醒等待 → 技术投递接管 → 车端结果 → 操作硬过期；Ack 超时<b>不</b>单独判终态。
     *
     * @param operation 操作
     * @param now       当前时刻
     * @param timeouts  超时矩阵
     * @return 迁移结果
     */
    public RemoteOperationTransition settle(RemoteOperation operation, Instant now, RemoteOperationTimeouts timeouts) {
        if (operation.terminal()) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.TIMEOUT,
                    RemoteOperationIgnoreReason.TERMINAL_PROTECTED);
        }
        if (operation.getWakeState() == RemoteWakeState.REQUESTED && operation.getWakeRequestedAt() != null
                && !now.isBefore(operation.getWakeRequestedAt().plus(timeouts.wakeWaitTimeout()))) {
            operation.setWakeState(RemoteWakeState.TIMED_OUT);
            operation.setWakeTimeoutAt(now);
            operation.setWakeReason(RemoteOperationReasonCode.SESSION_NOT_RESTORED.name());
            operation.setNotDispatched(true);
            return timeout(operation, RemoteOperationReasonCode.SESSION_NOT_RESTORED, now,
                    RemoteOperationEventType.WAKE_TIMEOUT);
        }
        if (operation.getDispatchedAt() == null && operation.getDispatchTechnicalStatus() == null
                && operation.getAcceptedAt() != null
                && !now.isBefore(operation.getAcceptedAt().plus(timeouts.dispatchTimeout()))) {
            // 无技术投递事实且 dispatch-timeout 到期 → UNKNOWN → TIMED_OUT
            operation.setDispatchTechnicalStatus(RemoteDispatchTechnicalStatus.UNKNOWN);
            return timeout(operation, RemoteOperationReasonCode.TIMEOUT_NO_RESULT, now,
                    RemoteOperationEventType.TIMEOUT);
        }
        if (operation.getDispatchedAt() != null
                && !now.isBefore(operation.getDispatchedAt().plus(timeouts.resultTimeout()))) {
            return timeout(operation, RemoteOperationReasonCode.TIMEOUT_NO_RESULT, now,
                    RemoteOperationEventType.TIMEOUT);
        }
        if (operation.getExpiresAt() != null && !now.isBefore(operation.getExpiresAt())) {
            return timeout(operation, RemoteOperationReasonCode.TIMEOUT_NO_RESULT, now,
                    RemoteOperationEventType.TIMEOUT);
        }
        return RemoteOperationTransition.ignored(RemoteOperationEventType.TIMEOUT,
                RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
    }

    /**
     * 原子迁移：仅当迁移表允许时改写 state/stateChangedAt。
     */
    private boolean transition(RemoteOperation operation, RemoteOperationState target, Instant now) {
        if (!canTransition(operation.getState(), target)) {
            return false;
        }
        operation.setState(target);
        operation.setStateChangedAt(now);
        return true;
    }

    private RemoteOperationTransition finishFailed(RemoteOperation operation, RemoteOperationReasonCode reason,
                                                   Instant now) {
        if (!transition(operation, RemoteOperationState.FAILED, now)) {
            return RemoteOperationTransition.ignored(RemoteOperationEventType.RESULT,
                    RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
        }
        operation.setOutcome(RemoteOperationOutcome.FAILED);
        operation.setReasonCode(reason);
        operation.setFinishedAt(now);
        return RemoteOperationTransition.applied(RemoteOperationEventType.RESULT, true);
    }

    private RemoteOperationTransition timeout(RemoteOperation operation, RemoteOperationReasonCode reason,
                                              Instant now, RemoteOperationEventType eventType) {
        if (!transition(operation, RemoteOperationState.TIMED_OUT, now)) {
            return RemoteOperationTransition.ignored(eventType, RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
        }
        operation.setTimedOutAt(now);
        operation.setFinishedAt(now);
        operation.setOutcome(null);
        operation.setReasonCode(reason);
        ensureNotDispatched(operation);
        return RemoteOperationTransition.applied(eventType, true);
    }

    /**
     * 「可确认未下发」：仅当从未产生技术接管事实。
     */
    private void ensureNotDispatched(RemoteOperation operation) {
        if (operation.getDispatchedAt() == null) {
            operation.setNotDispatched(true);
        }
    }

    private void retainVehicleCode(RemoteOperation operation, Integer vehicleReasonCode) {
        if (vehicleReasonCode != null) {
            operation.setVehicleReasonCode(vehicleReasonCode.longValue());
        }
    }

    private RemoteOperationReasonCode resolveResultReason(RemoteOperationOutcome outcome, Integer vehicleReasonCode) {
        if (outcome == RemoteOperationOutcome.SUCCEEDED) {
            return null;
        }
        return reasonCodeMapper.map(vehicleReasonCode, RemoteOperationReasonCode.VEHICLE_INTERNAL);
    }

    private RemoteOperationOutcome parseOutcome(String outcome) {
        if (outcome == null || outcome.isBlank()) {
            return null;
        }
        try {
            return RemoteOperationOutcome.valueOf(outcome.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
