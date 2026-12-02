package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 操作内受控业务原因码（IOV-TSP-DSN-CR-023 §3.7 / §7.12.6）。
 * <p>
 * 对外只出受控字符串码；车端 int 内码只进事件摘录与专用列 {@code vehicle_reason_code}，
 * 二者禁止互推。{@code retryable} 由受控码唯一决定。
 *
 * @author hwyz_leo
 */
@Getter
@AllArgsConstructor
public enum RemoteOperationReasonCode {

    /**
     * 车型不支持唤醒或通道未启用（本期离线默认值）
     */
    WAKE_NOT_SUPPORTED(false),

    /**
     * 唤醒通道明确拒绝
     */
    WAKE_REJECTED(false),

    /**
     * 唤醒等待超时，确认未下发
     */
    SESSION_NOT_RESTORED(false),

    /**
     * 复核时已过期或授权失效，未下发
     */
    OPERATION_EXPIRED_BEFORE_DISPATCH(false),

    /**
     * 网关技术拒绝
     */
    DISPATCH_TECHNICAL_REJECTED(false),

    /**
     * 车端安全互锁/工况拒绝
     */
    VEHICLE_SAFETY_REJECTED(false),

    /**
     * 车端忙/互斥（车端码 5001）
     */
    VEHICLE_BUSY(false),

    /**
     * 车端参数校验拒绝（车端码 1004）
     */
    VEHICLE_PARAM_INVALID(false),

    /**
     * 车端幂等/有效期拒绝（车端码 2003）
     */
    VEHICLE_IDEMPOTENCY_REJECTED(false),

    /**
     * 车端判定操作已过期（车端码 2002），需重新发起新操作
     */
    VEHICLE_OPERATION_EXPIRED(false),

    /**
     * 车端能力与云端目录不一致（车端码 3001/3002/3003）
     */
    CAPABILITY_MISMATCH(false),

    /**
     * 车内链路不可用、车端内部错误或契约违背（5003/9001/9003）
     */
    VEHICLE_INTERNAL(false),

    /**
     * 车端执行失败（非安全、非忙，车端码 5002）
     */
    VEHICLE_EXEC_FAILED(false),

    /**
     * 控制器休眠，可重试（车端码 5004）
     */
    VEHICLE_CONTROLLER_SLEEPING(true),

    /**
     * 车端显式返回未知结果（车端码 9002），配合 state=TIMED_OUT
     */
    RESULT_UNKNOWN(false),

    /**
     * 已下发但无任何结果（云端码）
     */
    TIMEOUT_NO_RESULT(false),

    /**
     * 内部依赖故障导致确定不可执行
     */
    DEPENDENCY_UNAVAILABLE(false),

    /**
     * 能力事实缺失，fail-closed
     */
    CAPABILITY_UNKNOWN(false);

    /**
     * 是否可重试（由受控码唯一决定）
     */
    private final boolean retryable;
}
