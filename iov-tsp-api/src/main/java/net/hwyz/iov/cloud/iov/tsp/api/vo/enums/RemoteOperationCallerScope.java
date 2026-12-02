package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

/**
 * 调用方作用域（幂等作用域第一段，IOV-TSP-DSN-CR-023 §3.8）。
 * <p>
 * 本期固定 {@link #MOBILE}；作用域唯一键为
 * {@code (caller_scope, account_id, vin, operation_type, idempotency_key)}。
 *
 * @author hwyz_leo
 */
public enum RemoteOperationCallerScope {

    /**
     * 手机端 App（经 SGW 可信账号）
     */
    MOBILE
}
