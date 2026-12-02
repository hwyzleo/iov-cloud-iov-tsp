package net.hwyz.iov.cloud.iov.tsp.service.common.exception;

import lombok.Getter;
import net.hwyz.iov.cloud.framework.common.exception.BusinessException;
import net.hwyz.iov.cloud.framework.common.exception.ErrorCode;

/**
 * 远程操作限流异常（IOV-TSP-DSN-CR-023 §3.7.2）。
 * <p>
 * 与普通业务异常的区别：必须由端点补充 HTTP 200 响应头 {@code Retry-After}
 * （1..60，= 窗口剩余秒数），因此单独携带剩余秒数。
 * <p>
 * 限流是「未受理」语义：不创建操作、不下发、不查业务库、不改状态、不写操作账本、
 * 不消耗幂等键。
 *
 * @author hwyz_leo
 */
@Getter
public class RemoteRateLimitedException extends BusinessException {

    /**
     * 建议重试等待秒数（1..60）
     */
    private final long retryAfterSeconds;

    /**
     * 构造限流异常
     *
     * @param errorCode         限流错误码
     * @param retryAfterSeconds 窗口剩余秒数
     */
    public RemoteRateLimitedException(ErrorCode errorCode, long retryAfterSeconds) {
        super(errorCode);
        this.retryAfterSeconds = Math.max(1L, Math.min(60L, retryAfterSeconds));
    }
}
