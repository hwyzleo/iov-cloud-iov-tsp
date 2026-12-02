package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 操作时间线（IOV-TSP-DSN-CR-023 §3.3）。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationTimelineVo {

    /**
     * 技术接管时刻
     */
    private Instant dispatchedAt;

    /**
     * 车端 Ack 时刻
     */
    private Instant acknowledgedAt;

    /**
     * 执行开始时刻
     */
    private Instant executingAt;

    /**
     * 终态形成时刻
     */
    private Instant finishedAt;

    /**
     * 超时判定时刻
     */
    private Instant timedOutAt;
}
