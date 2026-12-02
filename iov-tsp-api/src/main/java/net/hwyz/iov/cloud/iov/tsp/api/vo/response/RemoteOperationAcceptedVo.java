package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;

import java.time.Instant;

/**
 * 创建操作受理响应（IOV-TSP-DSN-CR-023 §3.2，HTTP 202 + code=000000）。
 * <p>
 * 幂等回放同样 202：{@code state} 为<b>当前</b>状态、{@code idempotentReplay=true}。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RemoteOperationAcceptedVo {

    /**
     * 操作业务 ID（RMT + 26 位 Crockford ULID）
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
     * 操作状态（新受理为 CREATED；回放为当前状态）
     */
    private RemoteOperationState state;

    /**
     * 恒 true：语义 = 已受理
     */
    private Boolean accepted;

    /**
     * true 表示本次为幂等回放，未新建、未下发
     */
    private Boolean idempotentReplay;

    /**
     * 受理时刻（UTC）
     */
    private Instant acceptedAt;

    /**
     * 操作有效期截止（acceptedAt + operation.ttl）
     */
    private Instant expiresAt;

    /**
     * 链接
     */
    private RemoteOperationLinksVo links;
}
