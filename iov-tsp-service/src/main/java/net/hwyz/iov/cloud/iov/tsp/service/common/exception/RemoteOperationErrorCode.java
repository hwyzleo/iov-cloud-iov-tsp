package net.hwyz.iov.cloud.iov.tsp.service.common.exception;

import lombok.AllArgsConstructor;
import lombok.Getter;
import net.hwyz.iov.cloud.framework.common.exception.ErrorCode;

/**
 * 远程车辆操作错误码（IOV-TSP-DSN-CR-023 §3.7 / §7.12.6）。
 * <p>
 * 新增 4012xx 段（与 4011xx 用户车辆关系段并列不重叠）；<b>复用</b>既有
 * {@code 401110 IDEMPOTENCY_CONFLICT}、{@code 401112 INVALID_REQUEST}（见
 * {@link UserVehicleBindingErrorCode}）与 {@code 701003 RATE_LIMITED}，不新占号。
 * <p>
 * 业务拒绝一律 HTTP 200 + 非 {@code 000000} 信封（沿用 TSP 既有框架行为），
 * 车端业务失败绝不映射为 4xx/5xx。
 *
 * @author hwyz_leo
 */
@Getter
@AllArgsConstructor
public enum RemoteOperationErrorCode implements ErrorCode {

    /**
     * 操作不存在/不属当前账号/不属于该 VIN（不区分原因，防枚举）
     */
    OPERATION_NOT_FOUND("401201", "操作不存在"),

    /**
     * 无该 VIN 的 ACTIVE 用户车辆关系
     */
    VEHICLE_OPERATION_NOT_AUTHORIZED("401202", "无该车辆的远程操作授权"),

    /**
     * 能力目录不支持该 operationType/target/field（能力未知 fail-closed）
     */
    CAPABILITY_NOT_SUPPORTED("401203", "当前车辆不支持该操作或能力未知"),

    /**
     * 参数/目标/字段/结构非法
     */
    OPERATION_PARAM_INVALID("401204", "操作参数非法"),

    /**
     * 同 VIN 存在进行中下发类操作（响应 data.inFlightOperationId 给出既有操作）
     */
    OPERATION_CONFLICT("401205", "该车辆存在进行中的远程操作"),

    /**
     * VAGW/DB/MQ 依赖不可用（fail-closed，不伪造受理）
     */
    REMOTE_CONTROL_DEPENDENCY_UNAVAILABLE("401206", "远程操作依赖暂不可用，请稍后重试"),

    /**
     * 限流（固定窗口；HTTP 200 + Retry-After 头）
     */
    RATE_LIMITED("701003", "请求过于频繁，请稍后重试");

    private final String code;
    private final String message;
}
