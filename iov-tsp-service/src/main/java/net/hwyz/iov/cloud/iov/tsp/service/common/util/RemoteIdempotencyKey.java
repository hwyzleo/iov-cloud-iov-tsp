package net.hwyz.iov.cloud.iov.tsp.service.common.util;

import java.util.regex.Pattern;

/**
 * 幂等键格式校验（IOV-TSP-DSN-CR-023 §3.1）。
 * <p>
 * {@code Idempotency-Key} 必填：长度 1..128，字符集 {@code [A-Za-z0-9_.:-]}；
 * 缺失或非法 → 401112（与「可信上下文缺失/VIN 非法」同码）。
 *
 * @author hwyz_leo
 */
public final class RemoteIdempotencyKey {

    /**
     * 请求头名
     */
    public static final String HEADER = "Idempotency-Key";

    /**
     * 最大长度
     */
    public static final int MAX_LENGTH = 128;

    private static final Pattern PATTERN = Pattern.compile("^[A-Za-z0-9_.:-]{1," + MAX_LENGTH + "}$");

    private RemoteIdempotencyKey() {
    }

    /**
     * 判断键是否合法（不 trim；带空白即非法，避免同一意图被两个键表达）。
     *
     * @param key 幂等键
     * @return 是否合法
     */
    public static boolean isValid(String key) {
        return key != null && PATTERN.matcher(key).matches();
    }
}
