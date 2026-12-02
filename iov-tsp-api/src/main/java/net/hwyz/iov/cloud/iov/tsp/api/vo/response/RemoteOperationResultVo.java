package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationOutcome;

import java.time.Instant;
import java.util.List;

/**
 * 操作结果（IOV-TSP-DSN-CR-023 §3.3）。
 * <p>
 * 非终态时 {@code outcome=null}；{@code Result{outcome=UNKNOWN}} 落 {@code TIMED_OUT} 后
 * {@code outcome} 仍为 null、{@code reasonCode=RESULT_UNKNOWN}。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationResultVo {

    /**
     * SUCCEEDED/PARTIAL/FAILED（非终态为 null）
     */
    private RemoteOperationOutcome outcome;

    /**
     * 受控原因码
     */
    private String reasonCode;

    /**
     * 车端结果事实时刻
     */
    private Instant vehicleResultAt;

    /**
     * 车况是否已由有效事实确认（禁止推断）
     */
    private Boolean vehicleStateConfirmed;

    /**
     * 逐目标结果
     */
    private List<RemoteOperationTargetResultVo> targets;

    /**
     * 车端随结果返回的有效字段
     */
    private List<VehicleStateFieldVo> fields;

    /**
     * 请求但未取得的字段码
     */
    private List<String> missingFields;
}
