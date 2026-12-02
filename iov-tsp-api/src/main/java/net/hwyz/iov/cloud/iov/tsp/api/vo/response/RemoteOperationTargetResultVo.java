package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationTargetState;

/**
 * 逐目标结果（IOV-TSP-DSN-CR-023 §3.3 / §5.4）。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationTargetResultVo {

    /**
     * 目标键
     */
    private String targetKey;

    /**
     * PENDING/SUCCEEDED/FAILED/UNKNOWN
     */
    private RemoteOperationTargetState state;

    /**
     * 目标级受控原因码
     */
    private String reasonCode;
}
