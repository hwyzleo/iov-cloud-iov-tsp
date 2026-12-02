package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteDispatchTechnicalStatus;

import java.time.Instant;

/**
 * 技术投递事实（IOV-TSP-DSN-CR-023 §3.3 / §6.3.2）。
 * <p>
 * {@code technicalStatus} 为云端派生展示口径（非 wire 字段），不得由技术事实推进业务状态。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationDispatchVo {

    /**
     * ACCEPTED/REJECTED/OFFLINE/UNKNOWN（四值派生，非 wire 字段）
     */
    private RemoteDispatchTechnicalStatus technicalStatus;

    /**
     * 网关技术追踪号（EX-01，可空；缺失不得影响任何判定）
     */
    private String gatewayTraceId;

    /**
     * 技术接管时刻
     */
    private Instant dispatchedAt;

    /**
     * VAGW DeliveryReason 原值（如 VEHICLE_OFFLINE），可空
     */
    private String reason;
}
