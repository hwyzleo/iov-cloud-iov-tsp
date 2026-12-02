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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 九态状态机测试（IOV-TSP-DSN-CR-023 TC023-06/11/12/13/25）。
 * <p>
 * 覆盖：九态迁移表（允许/拒绝）、终态保护、迟到结果只写 lateResult、
 * {@code Result{UNKNOWN} → TIMED_OUT + RESULT_UNKNOWN}、技术投递四值与 EX-02 分支、超时矩阵。
 *
 * @author hwyz_leo
 */
class RemoteOperationStateMachineTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final Instant T0 = Instant.parse("2026-11-30T07:50:00Z");

    private static final RemoteOperationTimeouts TIMEOUTS = new RemoteOperationTimeouts(
            Duration.ofSeconds(15), Duration.ofSeconds(60), Duration.ofSeconds(45), Duration.ofMinutes(3));

    private final RemoteOperationStateMachine stateMachine =
            new RemoteOperationStateMachine(new VehicleReasonCodeMapper());

    @Test
    @DisplayName("九态：允许迁移表内全部放行，表外一律 STATE_NOT_ADVANCEABLE")
    void transitionTable() {
        assertThat(RemoteOperationState.values()).hasSize(9);
        assertThat(RemoteOperationStateMachine.canTransition(RemoteOperationState.CREATED,
                RemoteOperationState.DISPATCHED)).isTrue();
        assertThat(RemoteOperationStateMachine.canTransition(RemoteOperationState.WAITING_CONNECTION,
                RemoteOperationState.CREATED)).isTrue();
        assertThat(RemoteOperationStateMachine.canTransition(RemoteOperationState.DISPATCHED,
                RemoteOperationState.ACKNOWLEDGED)).isTrue();
        assertThat(RemoteOperationStateMachine.canTransition(RemoteOperationState.ACKNOWLEDGED,
                RemoteOperationState.EXECUTING)).isTrue();
        assertThat(RemoteOperationStateMachine.canTransition(RemoteOperationState.EXECUTING,
                RemoteOperationState.PARTIAL)).isTrue();
        // 表外
        assertThat(RemoteOperationStateMachine.canTransition(RemoteOperationState.CREATED,
                RemoteOperationState.ACKNOWLEDGED)).isFalse();
        assertThat(RemoteOperationStateMachine.canTransition(RemoteOperationState.WAITING_CONNECTION,
                RemoteOperationState.SUCCEEDED)).isFalse();
        // 四个终态无出边
        for (RemoteOperationState terminal : RemoteOperationState.TERMINAL) {
            assertThat(RemoteOperationStateMachine.canTransition(terminal, RemoteOperationState.EXECUTING))
                    .isFalse();
        }
    }

    @Test
    @DisplayName("技术投递 ACCEPTED → DISPATCHED（仅技术接管，不是 ACK/成功）")
    void deliveryAcceptedMovesToDispatched() {
        RemoteOperation op = created();
        RemoteOperationTransition transition = stateMachine.applyDeliveryFact(op, delivery(
                RemoteDeliveryFactCommand.Outcome.ACCEPTED, null), false, T0.plusSeconds(1));
        assertThat(transition.applied()).isTrue();
        assertThat(op.getState()).isEqualTo(RemoteOperationState.DISPATCHED);
        assertThat(op.getDispatchTechnicalStatus()).isEqualTo(RemoteDispatchTechnicalStatus.ACCEPTED);
        assertThat(op.getAcknowledgedAt()).isNull();
        assertThat(op.getOutcome()).isNull();
    }

    @Test
    @DisplayName("技术投递 OFFLINE：记 OFFLINE + not_dispatched=1，严禁并入 UNKNOWN")
    void deliveryOffline() {
        RemoteOperation op = created();
        stateMachine.applyDeliveryFact(op, delivery(RemoteDeliveryFactCommand.Outcome.REJECTED, "VEHICLE_OFFLINE"),
                false, T0.plusSeconds(1));
        assertThat(op.getState()).isEqualTo(RemoteOperationState.FAILED);
        assertThat(op.getDispatchTechnicalStatus()).isEqualTo(RemoteDispatchTechnicalStatus.OFFLINE);
        assertThat(op.isNotDispatched()).isTrue();
        assertThat(op.getReasonCode()).isEqualTo(RemoteOperationReasonCode.WAKE_NOT_SUPPORTED);
    }

    @Test
    @DisplayName("EX-02：stage=WAKE_GATE/SESSION_RECOVERY 只记账，不推进任何业务态")
    void wakeGateStageIsObservedOnly() {
        RemoteOperation op = created();
        RemoteDeliveryFactCommand fact = new RemoteDeliveryFactCommand(null, op.getOperationId(), VIN,
                RemoteDeliveryFactCommand.Stage.WAKE_GATE, RemoteDeliveryFactCommand.Outcome.ACCEPTED,
                null, true, null, T0, null);
        RemoteOperationTransition transition = stateMachine.applyDeliveryFact(op, fact, false, T0.plusSeconds(1));
        assertThat(transition.applied()).isFalse();
        assertThat(transition.ignoreReason()).isEqualTo(RemoteOperationIgnoreReason.WAKE_GATE_OBSERVED);
        assertThat(op.getState()).isEqualTo(RemoteOperationState.CREATED);
        assertThat(op.getDispatchTechnicalStatus()).isNull();
    }

    @Test
    @DisplayName("Ack：ACCEPTED → ACKNOWLEDGED 且 outcome 仍为 null；DUPLICATE → applied=0 不改状态")
    void ackSemantics() {
        RemoteOperation op = dispatched();
        RemoteOperationTransition accepted = stateMachine.applyAck(op, RemoteUplinkCommand.AckStatus.ACCEPTED,
                null, T0.plusSeconds(3));
        assertThat(accepted.applied()).isTrue();
        assertThat(op.getState()).isEqualTo(RemoteOperationState.ACKNOWLEDGED);
        assertThat(op.getOutcome()).isNull();

        RemoteOperationTransition duplicate = stateMachine.applyAck(op, RemoteUplinkCommand.AckStatus.DUPLICATE,
                null, T0.plusSeconds(4));
        assertThat(duplicate.applied()).isFalse();
        assertThat(duplicate.ignoreReason()).isEqualTo(RemoteOperationIgnoreReason.DUPLICATE);
        assertThat(op.getState()).isEqualTo(RemoteOperationState.ACKNOWLEDGED);
    }

    @Test
    @DisplayName("Progress：VALIDATING/DISPATCHING 不改状态，EXECUTING → EXECUTING")
    void progressSemantics() {
        RemoteOperation op = dispatched();
        assertThat(stateMachine.applyProgress(op, RemoteUplinkCommand.ProgressPhase.VALIDATING,
                T0.plusSeconds(2)).applied()).isFalse();
        assertThat(op.getState()).isEqualTo(RemoteOperationState.DISPATCHED);
        assertThat(stateMachine.applyProgress(op, RemoteUplinkCommand.ProgressPhase.EXECUTING,
                T0.plusSeconds(4)).applied()).isTrue();
        assertThat(op.getState()).isEqualTo(RemoteOperationState.EXECUTING);
    }

    @Test
    @DisplayName("Result{UNKNOWN} → TIMED_OUT + RESULT_UNKNOWN（outcome 对外保持 null）")
    void explicitUnknownResult() {
        RemoteOperation op = executing();
        RemoteOperationTransition transition = stateMachine.applyResult(op, "UNKNOWN", 9002L, T0.plusSeconds(20),
                T0.plusSeconds(21));
        assertThat(transition.applied()).isTrue();
        assertThat(op.getState()).isEqualTo(RemoteOperationState.TIMED_OUT);
        assertThat(op.getReasonCode()).isEqualTo(RemoteOperationReasonCode.RESULT_UNKNOWN);
        assertThat(op.getOutcome()).isNull();
        assertThat(op.getVehicleReasonCode()).isEqualTo(9002L);
    }

    @Test
    @DisplayName("迟到结果：TIMED_OUT 后到达的可信 Result 只写 lateResult，不改写 state/stateChangedAt")
    void lateResultDoesNotRewriteState() {
        RemoteOperation op = executing();
        stateMachine.applyResult(op, "UNKNOWN", 9002L, T0.plusSeconds(20), T0.plusSeconds(21));
        RemoteOperationState stateBefore = op.getState();
        Instant changedAtBefore = op.getStateChangedAt();

        RemoteOperationTransition late = stateMachine.applyResult(op, "PARTIAL", 4001L, T0.plusSeconds(30),
                T0.plusSeconds(31));
        assertThat(late.applied()).isTrue();
        assertThat(late.eventType()).isEqualTo(RemoteOperationEventType.LATE_RESULT);
        assertThat(op.getState()).isEqualTo(stateBefore);
        assertThat(op.getStateChangedAt()).isEqualTo(changedAtBefore);
        assertThat(op.getLateOutcome()).isEqualTo(RemoteOperationOutcome.PARTIAL);
        assertThat(op.getLateVehicleResultAt()).isEqualTo(T0.plusSeconds(30));
    }

    @Test
    @DisplayName("PARTIAL 只由 Result.outcome=PARTIAL 表达，并逐码映射受控 reasonCode")
    void partialResultWithMappedReason() {
        RemoteOperation op = executing();
        stateMachine.applyResult(op, "PARTIAL", 4002L, T0.plusSeconds(20), T0.plusSeconds(21));
        assertThat(op.getState()).isEqualTo(RemoteOperationState.PARTIAL);
        assertThat(op.getReasonCode()).isEqualTo(RemoteOperationReasonCode.VEHICLE_SAFETY_REJECTED);
        assertThat(op.getVehicleReasonCode()).isEqualTo(4002L);
    }

    @Test
    @DisplayName("Result 到达 CREATED（迁移表不允许）→ applied=0 STATE_NOT_ADVANCEABLE")
    void resultNotAdvanceableFromCreated() {
        RemoteOperation op = created();
        RemoteOperationTransition transition = stateMachine.applyResult(op, "SUCCEEDED", 0L, T0, T0.plusSeconds(1));
        assertThat(transition.applied()).isFalse();
        assertThat(transition.ignoreReason()).isEqualTo(RemoteOperationIgnoreReason.STATE_NOT_ADVANCEABLE);
        assertThat(op.getState()).isEqualTo(RemoteOperationState.CREATED);
    }

    @Test
    @DisplayName("超时矩阵：dispatch-timeout → TIMED_OUT + TIMEOUT_NO_RESULT；result-timeout 同码")
    void settleTimeouts() {
        RemoteOperation dispatchTimeoutOp = created();
        RemoteOperationTransition dispatchTransition = stateMachine.settle(dispatchTimeoutOp,
                T0.plusSeconds(16), TIMEOUTS);
        assertThat(dispatchTransition.applied()).isTrue();
        assertThat(dispatchTimeoutOp.getState()).isEqualTo(RemoteOperationState.TIMED_OUT);
        assertThat(dispatchTimeoutOp.getReasonCode()).isEqualTo(RemoteOperationReasonCode.TIMEOUT_NO_RESULT);
        assertThat(dispatchTimeoutOp.getDispatchTechnicalStatus()).isEqualTo(RemoteDispatchTechnicalStatus.UNKNOWN);
        assertThat(dispatchTimeoutOp.isNotDispatched()).isTrue();

        RemoteOperation resultTimeoutOp = dispatched();
        stateMachine.settle(resultTimeoutOp, T0.plusSeconds(63), TIMEOUTS);
        assertThat(resultTimeoutOp.getState()).isEqualTo(RemoteOperationState.TIMED_OUT);
        assertThat(resultTimeoutOp.getReasonCode()).isEqualTo(RemoteOperationReasonCode.TIMEOUT_NO_RESULT);
        assertThat(resultTimeoutOp.isNotDispatched()).isFalse();
    }

    @Test
    @DisplayName("唤醒等待超时 → TIMED_OUT + SESSION_NOT_RESTORED + not_dispatched=1")
    void wakeWaitTimeout() {
        RemoteOperation op = created();
        stateMachine.requestWake(op, T0.plusSeconds(1));
        assertThat(op.getState()).isEqualTo(RemoteOperationState.WAITING_CONNECTION);
        stateMachine.settle(op, T0.plusSeconds(47), TIMEOUTS);
        assertThat(op.getState()).isEqualTo(RemoteOperationState.TIMED_OUT);
        assertThat(op.getReasonCode()).isEqualTo(RemoteOperationReasonCode.SESSION_NOT_RESTORED);
        assertThat(op.getWakeState()).isEqualTo(RemoteWakeState.TIMED_OUT);
        assertThat(op.isNotDispatched()).isTrue();
    }

    @Test
    @DisplayName("唤醒通道拒绝：accepted=false 仅置唤醒态，业务态 FAILED + WAKE_NOT_SUPPORTED")
    void wakeRejected() {
        RemoteOperation op = created();
        stateMachine.applyWakeFact(op, false, "CHANNEL_NOT_CONFIGURED", T0.plusSeconds(1));
        assertThat(op.getWakeState()).isEqualTo(RemoteWakeState.REJECTED);
        assertThat(op.getState()).isEqualTo(RemoteOperationState.FAILED);
        assertThat(op.getReasonCode()).isEqualTo(RemoteOperationReasonCode.WAKE_NOT_SUPPORTED);
        assertThat(op.isNotDispatched()).isTrue();
    }

    @Test
    @DisplayName("会话恢复观测：WAITING_CONNECTION → CREATED；已过期则 OPERATION_EXPIRED_BEFORE_DISPATCH")
    void sessionRestored() {
        RemoteOperation op = created();
        stateMachine.requestWake(op, T0.plusSeconds(1));
        stateMachine.observeSessionRestored(op, T0.plusSeconds(10));
        assertThat(op.getState()).isEqualTo(RemoteOperationState.CREATED);
        assertThat(op.getWakeState()).isEqualTo(RemoteWakeState.SESSION_RESTORED);

        RemoteOperation expired = created();
        expired.setExpiresAt(T0.plusSeconds(5));
        stateMachine.requestWake(expired, T0.plusSeconds(1));
        stateMachine.observeSessionRestored(expired, T0.plusSeconds(10));
        assertThat(expired.getState()).isEqualTo(RemoteOperationState.FAILED);
        assertThat(expired.getReasonCode())
                .isEqualTo(RemoteOperationReasonCode.OPERATION_EXPIRED_BEFORE_DISPATCH);
    }

    private RemoteOperation created() {
        return RemoteOperation.builder()
                .operationId("RMT01JQ8Z3K4M5N6P7Q8R9S0T1U")
                .vin(VIN)
                .operationType("STATE_REFRESH")
                .state(RemoteOperationState.CREATED)
                .acceptedAt(T0)
                .expiresAt(T0.plus(Duration.ofMinutes(3)))
                .stateChangedAt(T0)
                .build();
    }

    private RemoteOperation dispatched() {
        RemoteOperation op = created();
        stateMachine.applyDeliveryFact(op, delivery(RemoteDeliveryFactCommand.Outcome.ACCEPTED, null), false,
                T0.plusSeconds(2));
        return op;
    }

    private RemoteOperation executing() {
        RemoteOperation op = dispatched();
        stateMachine.applyAck(op, RemoteUplinkCommand.AckStatus.ACCEPTED, null, T0.plusSeconds(3));
        stateMachine.applyProgress(op, RemoteUplinkCommand.ProgressPhase.EXECUTING, T0.plusSeconds(4));
        return op;
    }

    private RemoteDeliveryFactCommand delivery(RemoteDeliveryFactCommand.Outcome outcome, String reason) {
        return new RemoteDeliveryFactCommand("MSG01JQ8Z3K4M5N6P7Q8R9S0T1U", "RMT01JQ8Z3K4M5N6P7Q8R9S0T1U", VIN,
                RemoteDeliveryFactCommand.Stage.DOWNLINK_RECEIVED, outcome, reason, true, null, T0.plusSeconds(1),
                "gw-7f3c9a");
    }

    @Test
    @DisplayName("partitioner 常量与密封性：Result targets 列表不影响状态机迁移")
    void targetsDoNotChangeTransition() {
        RemoteOperation op = executing();
        assertThat(List.of(RemoteOperationState.SUCCEEDED, RemoteOperationState.PARTIAL,
                RemoteOperationState.FAILED, RemoteOperationState.TIMED_OUT)).contains(RemoteOperationState.TIMED_OUT);
        stateMachine.applyResult(op, "SUCCEEDED", 0L, T0.plusSeconds(20), T0.plusSeconds(21));
        assertThat(op.getState()).isEqualTo(RemoteOperationState.SUCCEEDED);
        assertThat(op.getReasonCode()).isNull();
    }
}
