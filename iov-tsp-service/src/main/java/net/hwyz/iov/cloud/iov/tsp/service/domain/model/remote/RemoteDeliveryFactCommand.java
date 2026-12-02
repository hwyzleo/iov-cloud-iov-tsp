package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import java.time.Instant;

/**
 * 技术投递事实（{@code vagw.rvo.delivery}，严格 RVO JSON profile，IOV-TSP-DSN-CR-025 §5）。
 * <p>
 * 唯一允许的 JSON 扩展为 {@code gatewayTraceId}（可缺键/可 null，不参与任何判定）；
 * 关联唯一依据是 {@code originalMessageId} + {@code correlationId}。
 * {@code stage=WAKE_GATE/SESSION_RECOVERY} 时 {@code originalMessageId} 可省键（不得为 null/空串），
 * 该分支只落事件账本、不推进任何业务态。
 *
 * @param originalMessageId 下行 Envelope message_id（仅 WAKE/SESSION 可省键）
 * @param correlationId     下行 request_id（= operationId，可省键）
 * @param vin               VIN
 * @param stage             投递阶段
 * @param outcome           投递结论
 * @param reason            DeliveryReason 原值（REJECTED 时必填）
 * @param retryable         是否可重试
 * @param retryAfterMs      建议重试间隔（可空）
 * @param occurredAt        网关生产时刻
 * @param gatewayTraceId    唯一允许的扩展：网关追踪号（可空，不参与任何判定）
 * @author hwyz_leo
 */
public record RemoteDeliveryFactCommand(String originalMessageId, String correlationId, String vin, Stage stage,
                                        Outcome outcome, String reason, boolean retryable, Long retryAfterMs,
                                        Instant occurredAt, String gatewayTraceId) {

    /**
     * 投递阶段（受控词表）
     */
    public enum Stage {

        /**
         * 下行已接收（唯一可关联操作的阶段）
         */
        DOWNLINK_RECEIVED,

        /**
         * 唤醒门观测（不推进业务态）
         */
        WAKE_GATE,

        /**
         * 会话恢复观测（不推进业务态）
         */
        SESSION_RECOVERY
    }

    /**
     * 投递结论
     */
    public enum Outcome {

        /**
         * 技术接管
         */
        ACCEPTED,

        /**
         * 技术拒绝（确认未下发）
         */
        REJECTED,

        /**
         * 结果未知
         */
        UNKNOWN
    }
}
