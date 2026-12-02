package net.hwyz.iov.cloud.iov.tsp.service.adapter.web.support;

import java.time.Duration;

/**
 * 固定窗口计数器存储（限流专用，非业务事实）。
 * <p>
 * 生产实现基于 Redis（{@code INCR} + 首次设置 TTL=窗口长度）；测试可注入内存实现，
 * 无需 Redis 即可验证窗口/阈值/{@code Retry-After} 口径。
 *
 * @author hwyz_leo
 */
public interface FixedWindowCounterStore {

    /**
     * 自增并返回当前窗口计数
     *
     * @param key    计数键（含窗口起点）
     * @param window 窗口长度（用于设置 TTL）
     * @return 当前窗口内累计次数
     */
    long increment(String key, Duration window);
}
