package net.hwyz.iov.cloud.iov.tsp.service.domain.port;

import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationRequestPayload;

import java.time.Instant;
import java.util.List;

/**
 * 下行投递端口（IOV-TSP-DSN-CR-023 §6.4 J2 Envelope 分层）。
 * <p>
 * Envelope 只承载传输/关联/幂等/有效期元数据，payload 只承载业务；<b>不引入任何报文级安全扩展字段</b>
 * （签名/防重放本期不实施，DQ-13）。Topic 属目标契约（待 VAGW 登记，DQ-04），本期以端口 + 桩实现。
 *
 * @author hwyz_leo
 */
public interface RemoteOperationDispatchPort {

    /**
     * 投递一次下行请求
     *
     * @param envelope 构造好的 Envelope
     * @return 投递结果（未知即 UNKNOWN，不得伪装成接管成功）
     */
    DispatchResult dispatch(DownlinkEnvelope envelope);

    /**
     * 下行 Envelope（IOV-TSP-DSN-CR-024 §14.4：显式领域载荷，不使用 Map 或 Protobuf 类型）
     *
     * @param messageId       每实际传输唯一（新 ULID，幂等 source_ref）
     * @param requestId       = operationId（全操作不变）
     * @param service         固定 vehicle.rvo
     * @param protocolVersion 固定 rvo-v1
     * @param idempotencyKey  车端去重键（rmt:&lt;operationId&gt;:&lt;attempt&gt;）
     * @param expireAtMs      绝对毫秒，等于操作 expiresAt
     * @param timestampMs     本次构造时刻（传输事实，不替代 payload 事实时间）
     * @param vin             VIN（Kafka Key）
     * @param payloadType     vehicle.rvo.v1.RemoteOperationRequest
     * @param payload         显式领域请求载荷
     * @author hwyz_leo
     */
    record DownlinkEnvelope(String messageId, String requestId, String service, String protocolVersion,
                            String idempotencyKey, long expireAtMs, long timestampMs, String vin,
                            String payloadType, RemoteOperationRequestPayload payload) {
    }

    /**
     * 投递结果
     *
     * @param accepted      是否确认技术接管（false → technicalStatus=UNKNOWN，不得推进 DISPATCHED）
     * @param messageId     下行 message_id
     * @param gatewayTraceId 网关追踪号（EX-01，可空）
     * @param reason        失败/未知原因（运维用）
     * @param occurredAt    投递时刻
     * @author hwyz_leo
     */
    record DispatchResult(boolean accepted, String messageId, String gatewayTraceId, String reason,
                          Instant occurredAt) {

        /**
         * 通道未登记（本期默认）
         *
         * @param messageId 下行 message_id
         * @param occurredAt 投递时刻
         * @return 结果
         */
        public static DispatchResult channelNotRegistered(String messageId, Instant occurredAt) {
            return new DispatchResult(false, messageId, null, "DISPATCH_CHANNEL_NOT_REGISTERED", occurredAt);
        }
    }

    /**
     * 测试/桩辅助：下行 payload 类型常量
     */
    final class PayloadTypes {

        public static final String REMOTE_OPERATION_REQUEST = "vehicle.rvo.v1.RemoteOperationRequest";

        private PayloadTypes() {
        }
    }

    /**
     * 便捷方法：空 payload 列表（避免调用方传 null）
     *
     * @return 空列表
     */
    static List<String> emptyFields() {
        return List.of();
    }
}
