package net.hwyz.iov.cloud.iov.tsp.service.common.util;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * 远程操作时钟（超时矩阵与 TTL 派生必须使用服务端 Clock，便于测试注入固定时刻）。
 *
 * @author hwyz_leo
 */
public class RemoteOperationClock {

    private final Clock clock;

    public RemoteOperationClock() {
        this(Clock.systemUTC());
    }

    public RemoteOperationClock(Clock clock) {
        this.clock = clock;
    }

    /**
     * 当前绝对时刻
     *
     * @return 时刻
     */
    public Instant now() {
        return Instant.now(clock);
    }

    /**
     * 时区（固定 UTC）
     *
     * @return 时区
     */
    public ZoneOffset zone() {
        return ZoneOffset.UTC;
    }
}
