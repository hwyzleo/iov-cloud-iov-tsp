package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.support;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * 远程操作限流器（IOV-TSP-DSN-CR-023 §3.7.2）。
 * <p>
 * 口径：<b>60s 固定窗口</b>（对齐 UTC 分钟边界 {@code windowStart = floor(now/60s)×60s}），
 * 计数键 {@code (accountId, vin, endpointCategory)}（不含 Idempotency-Key、不使用 body 自报账号）。
 * <ul>
 *   <li>{@code OPERATION_CREATE}：{@code POST /operations} 与 {@code POST /vehicles/{vin}/status/refresh}
 *       共享同一计数键（默认 10 次/窗口）；</li>
 *   <li>{@code OPERATION_QUERY}：{@code GET /operations/{operationId}} 与
 *       {@code GET /vehicles/{vin}/status} 共享同一计数键（默认 60 次/窗口）；</li>
 *   <li>幂等回放<b>不计数、不被拦截</b>（由调用方在幂等命中之后才调用本类）；</li>
 *   <li>计数存储不可用 → fail-open 放行并告警（限流是保护性措施，不得使车控不可用）。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteRateLimiter {

    /**
     * Redis 键前缀（限流状态非业务事实，不落库）
     */
    static final String KEY_PREFIX = "tsp:remote-operation:rl:";

    private final TspRemoteOperationProperties properties;

    private final FixedWindowCounterStore counterStore;

    /**
     * 计数并判定（命中超限返回 limited，不抛异常）
     *
     * @param category  端点类别
     * @param accountId 可信账号
     * @param vin       VIN
     * @param now       服务端当前时刻
     * @return 判定结果
     */
    public Decision check(Category category, String accountId, String vin, Instant now) {
        TspRemoteOperationProperties.RateLimit config = properties.getRateLimit();
        if (!config.isEnabled()) {
            return Decision.allowed();
        }
        long windowSeconds = Math.max(1L, config.getWindow().toSeconds());
        long nowEpoch = now.getEpochSecond();
        long windowStart = nowEpoch - Math.floorMod(nowEpoch, windowSeconds);
        String key = KEY_PREFIX + category.name() + ':' + accountId + ':' + vin + ':' + windowStart;
        long count;
        try {
            count = counterStore.increment(key, Duration.ofSeconds(windowSeconds));
        } catch (RuntimeException e) {
            log.warn("限流计数存储不可用，fail-open 放行: category={}, key={}, error={}", category, key, e.getMessage());
            return config.isFailOpenOnStoreError() ? Decision.allowed() : Decision.unavailable();
        }
        long limit = category == Category.OPERATION_CREATE ? config.getCreateLimit() : config.getQueryLimit();
        if (count > limit) {
            long retryAfter = Math.min(60L, Math.max(1L, windowStart + windowSeconds - nowEpoch));
            log.info("远程操作限流命中: category={}, accountId={}, count={}, limit={}, retryAfter={}s",
                    category, accountId, count, limit, retryAfter);
            return new Decision(true, retryAfter);
        }
        return Decision.allowed();
    }

    /**
     * 端点类别
     */
    public enum Category {

        /**
         * 受理类（/operations 与 /status/refresh 共享）
         */
        OPERATION_CREATE,

        /**
         * 查询类（/operations/{id} 与 /vehicles/{vin}/status 共享）
         */
        OPERATION_QUERY
    }

    /**
     * 限流判定
     *
     * @param limited           是否超限
     * @param retryAfterSeconds 建议重试秒数（1..60）
     * @author hwyz_leo
     */
    public record Decision(boolean limited, long retryAfterSeconds) {

        /**
         * 放行
         *
         * @return 判定
         */
        public static Decision allowed() {
            return new Decision(false, 0);
        }

        /**
         * 存储不可用且未配置 fail-open
         *
         * @return 判定
         */
        public static Decision unavailable() {
            return new Decision(true, 30);
        }
    }
}
