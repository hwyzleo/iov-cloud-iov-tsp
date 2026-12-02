package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationOutcome;

import java.time.Instant;

/**
 * 迟到结果（IOV-TSP-DSN-CR-023 §3.3 / §7.3）。
 * <p>
 * 超时后到达的可信终态只写本对象，<b>不改写 {@code state}</b>。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationLateResultVo {

    /**
     * 迟到的 outcome
     */
    private RemoteOperationOutcome outcome;

    /**
     * 车端结果事实时刻
     */
    private Instant vehicleResultAt;

    /**
     * 云端记录时刻
     */
    private Instant recordedAt;
}
