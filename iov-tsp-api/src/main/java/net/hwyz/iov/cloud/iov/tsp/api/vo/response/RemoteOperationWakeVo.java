package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteWakeState;

import java.time.Instant;

/**
 * 唤醒事实（IOV-TSP-DSN-CR-023 §3.3 / §6.2）。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationWakeVo {

    /**
     * 是否发起过唤醒
     */
    private Boolean requested;

    /**
     * 唤醒状态（仅 SESSION_RESTORED 表示可信会话恢复）
     */
    private RemoteWakeState state;

    /**
     * 唤醒请求时刻
     */
    private Instant requestedAt;

    /**
     * 唤醒通道受理时刻
     */
    private Instant acceptedAt;

    /**
     * 可信会话恢复时刻（仅由 /status 轮询观测写入）
     */
    private Instant sessionRestoredAt;

    /**
     * 唤醒等待超时时刻
     */
    private Instant timeoutAt;

    /**
     * 唤醒相关原因码
     */
    private String reasonCode;
}
