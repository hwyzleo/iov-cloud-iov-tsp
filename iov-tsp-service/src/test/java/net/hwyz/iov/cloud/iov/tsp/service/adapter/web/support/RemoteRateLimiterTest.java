package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.support;

import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 限流口径测试（IOV-TSP-DSN-CR-023 TC023-11、§3.7.2）。
 * <p>
 * 固定 60s 窗口（对齐 UTC 分钟边界）、计数键 {@code (accountId, vin, category)}、
 * 超限 {@code Retry-After} 为窗口剩余秒数（1..60）、存储故障 fail-open。
 *
 * @author hwyz_leo
 */
class RemoteRateLimiterTest {

    private TspRemoteOperationProperties properties;

    private InMemoryCounterStore store;

    private RemoteRateLimiter limiter;

    @BeforeEach
    void setUp() {
        properties = new TspRemoteOperationProperties();
        properties.getRateLimit().setCreateLimit(10);
        properties.getRateLimit().setQueryLimit(60);
        properties.getRateLimit().setWindow(Duration.ofSeconds(60));
        store = new InMemoryCounterStore();
        limiter = new RemoteRateLimiter(properties, store);
    }

    @Test
    @DisplayName("CREATE 类别超过 10 次/窗口即限流，Retry-After = 窗口剩余秒数")
    void createCategoryLimitedInFixedWindow() {
        Instant now = Instant.parse("2026-11-30T07:50:00Z");
        for (int i = 0; i < 10; i++) {
            assertThat(limiter.check(RemoteRateLimiter.Category.OPERATION_CREATE, "account-1",
                    "LSGJA52U1NH000001", now).limited()).isFalse();
        }
        RemoteRateLimiter.Decision decision = limiter.check(RemoteRateLimiter.Category.OPERATION_CREATE,
                "account-1", "LSGJA52U1NH000001", now);
        assertThat(decision.limited()).isTrue();
        // windowStart=07:50:00，now=07:50:00 → 剩余 60s
        assertThat(decision.retryAfterSeconds()).isEqualTo(60);
    }

    @Test
    @DisplayName("窗口边界切换后重新计数；不同 VIN / 不同账号互不影响")
    void windowAndScopeIsolation() {
        Instant firstWindow = Instant.parse("2026-11-30T07:50:30Z");
        for (int i = 0; i < 10; i++) {
            limiter.check(RemoteRateLimiter.Category.OPERATION_CREATE, "account-1", "LSGJA52U1NH000001", firstWindow);
        }
        RemoteRateLimiter.Decision inSameWindow = limiter.check(RemoteRateLimiter.Category.OPERATION_CREATE,
                "account-1", "LSGJA52U1NH000001", firstWindow.plusSeconds(10));
        assertThat(inSameWindow.limited()).isTrue();
        assertThat(inSameWindow.retryAfterSeconds()).isEqualTo(20);

        // 下一分钟窗口
        Instant nextWindow = Instant.parse("2026-11-30T07:51:00Z");
        assertThat(limiter.check(RemoteRateLimiter.Category.OPERATION_CREATE, "account-1",
                "LSGJA52U1NH000001", nextWindow).limited()).isFalse();
        // 不同 VIN
        assertThat(limiter.check(RemoteRateLimiter.Category.OPERATION_CREATE, "account-1",
                "LSGJA52U1NH000002", firstWindow).limited()).isFalse();
        // 不同账号
        assertThat(limiter.check(RemoteRateLimiter.Category.OPERATION_CREATE, "account-2",
                "LSGJA52U1NH000001", firstWindow).limited()).isFalse();
        // QUERY 类别独立（60 次）
        assertThat(limiter.check(RemoteRateLimiter.Category.OPERATION_QUERY, "account-1",
                "LSGJA52U1NH000001", firstWindow).limited()).isFalse();
    }

    @Test
    @DisplayName("QUERY 类别 60 次后限流；enabled=false 时不计数")
    void queryCategoryAndDisabled() {
        Instant now = Instant.parse("2026-11-30T07:50:00Z");
        for (int i = 0; i < 60; i++) {
            limiter.check(RemoteRateLimiter.Category.OPERATION_QUERY, "account-1", "LSGJA52U1NH000001", now);
        }
        assertThat(limiter.check(RemoteRateLimiter.Category.OPERATION_QUERY, "account-1",
                "LSGJA52U1NH000001", now).limited()).isTrue();

        properties.getRateLimit().setEnabled(false);
        assertThat(limiter.check(RemoteRateLimiter.Category.OPERATION_QUERY, "account-1",
                "LSGJA52U1NH000001", now).limited()).isFalse();
    }

    @Test
    @DisplayName("计数存储不可用 → fail-open 放行（配置 true）")
    void storeFailureFailsOpen() {
        RemoteRateLimiter failing = new RemoteRateLimiter(properties, (key, window) -> {
            throw new IllegalStateException("redis down");
        });
        assertThat(failing.check(RemoteRateLimiter.Category.OPERATION_CREATE, "account-1",
                "LSGJA52U1NH000001", Instant.now()).limited()).isFalse();

        properties.getRateLimit().setFailOpenOnStoreError(false);
        assertThat(failing.check(RemoteRateLimiter.Category.OPERATION_CREATE, "account-1",
                "LSGJA52U1NH000001", Instant.now()).limited()).isTrue();
    }

    /**
     * 内存计数器（仅测试用；生产为 Redis INCR + TTL）。
     */
    static final class InMemoryCounterStore implements FixedWindowCounterStore {

        private final Map<String, Long> counters = new ConcurrentHashMap<>();

        @Override
        public long increment(String key, Duration window) {
            return counters.merge(key, 1L, Long::sum);
        }
    }
}
