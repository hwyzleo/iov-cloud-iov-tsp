package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;

import java.time.Instant;

/**
 * 操作查询响应（IOV-TSP-DSN-CR-023 §3.3，HTTP 200）。
 * <p>
 * 可空字段显式输出 {@code null}（不用 NON_NULL 省略），避免客户端把「缺失」与「空」混淆。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class RemoteOperationVo {

    /**
     * 操作业务 ID
     */
    private String operationId;

    /**
     * 归一后 VIN
     */
    private String vin;

    /**
     * 操作类型（字符串字面量）
     */
    private String operationType;

    /**
     * 九态之一
     */
    private RemoteOperationState state;

    /**
     * 最近一次状态迁移时刻
     */
    private Instant stateChangedAt;

    /**
     * 受理时刻
     */
    private Instant acceptedAt;

    /**
     * 有效期截止
     */
    private Instant expiresAt;

    /**
     * 时间线
     */
    private RemoteOperationTimelineVo timeline;

    /**
     * 技术投递
     */
    private RemoteOperationDispatchVo dispatch;

    /**
     * 唤醒
     */
    private RemoteOperationWakeVo wake;

    /**
     * 结果
     */
    private RemoteOperationResultVo result;

    /**
     * 迟到结果（不改写 state）
     */
    private RemoteOperationLateResultVo lateResult;

    /**
     * 响应生成时的操作最后更新时刻
     */
    private Instant lastUpdatedAt;
}
