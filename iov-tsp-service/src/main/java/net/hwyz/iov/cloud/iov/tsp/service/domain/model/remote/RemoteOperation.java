package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteDispatchTechnicalStatus;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationCallerScope;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationOutcome;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationReasonCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteWakeState;

import java.time.Instant;

/**
 * 远程操作聚合（IOV-TSP-DSN-CR-023 §5.2 主表「当前态」的领域投影）。
 * <p>
 * 只表达事实，不承载 I/O；状态推进一律经 {@link net.hwyz.iov.cloud.iov.tsp.service.domain.service
 * .RemoteOperationStateMachine}，禁止在应用层直接赋值 {@code state}。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperation {

    /**
     * 主键
     */
    private Long id;

    /**
     * 操作业务 ID（RMT + ULID）
     */
    private String operationId;

    /**
     * 调用方作用域（本期固定 MOBILE）
     */
    private RemoteOperationCallerScope callerScope;

    /**
     * 可信账号
     */
    private String accountId;

    /**
     * 归一后 VIN
     */
    private String vin;

    /**
     * 操作类型字面量
     */
    private String operationType;

    /**
     * 九态
     */
    private RemoteOperationState state;

    /**
     * 幂等键
     */
    private String idempotencyKey;

    /**
     * 请求内容摘要（SHA-256 canonical JSON）
     */
    private String requestDigest;

    /**
     * 参数规范化快照 JSON
     */
    private String operationParams;

    /**
     * 请求字段集合 JSON（升序）
     */
    private String requestedFields;

    /**
     * 目标集合 JSON（升序）
     */
    private String targetKeys;

    /**
     * 受理时能力目录版本
     */
    private String capabilityVersion;

    /**
     * 受理时车端字段字典版本
     */
    private String fieldDictionaryVersion;

    /**
     * 受理时刻
     */
    private Instant acceptedAt;

    /**
     * 操作有效期截止
     */
    private Instant expiresAt;

    /**
     * 最近状态迁移时刻
     */
    private Instant stateChangedAt;

    /**
     * 技术接管时刻
     */
    private Instant dispatchedAt;

    /**
     * 车端 Ack 时刻
     */
    private Instant acknowledgedAt;

    /**
     * 执行开始时刻
     */
    private Instant executingAt;

    /**
     * 终态形成时刻
     */
    private Instant finishedAt;

    /**
     * 超时判定时刻
     */
    private Instant timedOutAt;

    /**
     * 技术投递状态（四值派生，非 wire）
     */
    private RemoteDispatchTechnicalStatus dispatchTechnicalStatus;

    /**
     * 网关技术追踪号（EX-01，可空）
     */
    private String gatewayTraceId;

    /**
     * 受控业务结果
     */
    private RemoteOperationOutcome outcome;

    /**
     * 受控原因码
     */
    private RemoteOperationReasonCode reasonCode;

    /**
     * 车端原始数字码（原值保留）
     */
    private Long vehicleReasonCode;

    /**
     * 车端结果事实时刻
     */
    private Instant vehicleResultAt;

    /**
     * 车况是否已被有效事实确认
     */
    private boolean vehicleStateConfirmed;

    /**
     * 是否可确认未下发
     */
    private boolean notDispatched;

    /**
     * 超时后迟到结果 outcome（不改写 state）
     */
    private RemoteOperationOutcome lateOutcome;

    /**
     * 迟到结果事实时刻
     */
    private Instant lateVehicleResultAt;

    /**
     * 是否需要唤醒
     */
    private boolean wakeRequired;

    /**
     * 唤醒状态
     */
    private RemoteWakeState wakeState;

    /**
     * 唤醒请求时刻
     */
    private Instant wakeRequestedAt;

    /**
     * 唤醒通道受理时刻
     */
    private Instant wakeAcceptedAt;

    /**
     * 可信会话恢复时刻
     */
    private Instant sessionRestoredAt;

    /**
     * 唤醒等待超时时刻
     */
    private Instant wakeTimeoutAt;

    /**
     * 唤醒相关原因码
     */
    private String wakeReason;

    /**
     * 同操作下发重试次数（P0 恒 0）
     */
    private int retryCount;

    /**
     * 乐观锁版本
     */
    private int rowVersion;

    /**
     * 是否终态
     *
     * @return true 表示终态
     */
    public boolean terminal() {
        return state != null && state.isTerminal();
    }

    /**
     * 是否进行中（同 VIN 互斥）
     *
     * @return true 表示进行中
     */
    public boolean inFlight() {
        return state != null && state.inFlight();
    }

    /**
     * 是否幂等回放命中（同键同摘要）
     *
     * @param digest 本次请求摘要
     * @return true 表示回放
     */
    public boolean replayable(String digest) {
        return requestDigest != null && requestDigest.equals(digest);
    }
}
