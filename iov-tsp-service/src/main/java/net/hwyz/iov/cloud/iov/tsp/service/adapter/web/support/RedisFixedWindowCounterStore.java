package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.support;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Redis 固定窗口计数器（IOV-TSP-DSN-CR-023 §3.7.2）。
 * <p>
 * {@code INCR} 后仅首次（计数=1）设置 {@code TTL=窗口长度}；键含窗口起点，窗口切换即新键，
 * 无需清理任务。存储故障向上抛出，由 {@link RemoteRateLimiter} 按配置 fail-open。
 *
 * @author hwyz_leo
 */
@Component
@RequiredArgsConstructor
public class RedisFixedWindowCounterStore implements FixedWindowCounterStore {

    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public long increment(String key, Duration window) {
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, window);
        }
        return count == null ? 0L : count;
    }
}
