package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONNull;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.consumer.support.WireInstantParser;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteFieldReport;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteTargetReport;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RVO 报文编解码（IOV-TSP-DSN-CR-023 §6.3 / §6.4 / §6.2）。
 * <p>
 * 边界纪律：
 * <ul>
 *   <li>Envelope <b>只承载</b>传输/关联/幂等/有效期元数据（snake_case）；payload 只承载业务（camelCase）；
 *       payload 内<b>不得</b>再出现 {@code vin}/{@code cmdId}/{@code operationId}/{@code expiresAt} 等重复事实；</li>
 *   <li>上行 {@code vin} 取自 <b>Kafka Key</b>（Envelope 无 vin 字段），缺失即拒收；</li>
 *   <li>时间：ISO-8601（带 offset）与 epoch millis（{@code *_ms}）双读，缺省<b>不得</b>用 {@code now()} 兜底；</li>
 *   <li>未知 {@code payload_type} 返回 {@code null}，由消费端按契约违背处理（不推进状态）。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
public final class RemoteEnvelopeCodec {

    /**
     * Ack payload 类型
     */
    public static final String PAYLOAD_ACK = "vehicle.rvo.v1.RemoteOperationAck";

    /**
     * Progress payload 类型
     */
    public static final String PAYLOAD_PROGRESS = "vehicle.rvo.v1.RemoteOperationProgress";

    /**
     * Result payload 类型
     */
    public static final String PAYLOAD_RESULT = "vehicle.rvo.v1.RemoteOperationResult";

    /**
     * 车况上报 payload 类型
     */
    public static final String PAYLOAD_STATE_REPORT = "vehicle.rvo.v1.VehicleStateReport";

    private static final ObjectMapper JSON = new ObjectMapper();

    private RemoteEnvelopeCodec() {
    }

    // ------------------------------------------------------------------ 下行编码

    /**
     * 编码下行 Envelope（§6.4：元数据 snake_case，payload 保持业务字段名）
     *
     * @param envelope 下行信封
     * @return JSON 文本
     */
    public static String encodeDownlink(RemoteOperationDispatchPort.DownlinkEnvelope envelope) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("message_id", envelope.messageId());
        root.put("request_id", envelope.requestId());
        root.put("message_kind", envelope.messageKind());
        root.put("service", envelope.service());
        root.put("protocol_version", envelope.protocolVersion());
        root.put("idempotency_key", envelope.idempotencyKey());
        root.put("expire_at_ms", envelope.expireAtMs());
        // device_id 为 Envelope 必填键，由 VAGW 按可信会话填充（唯一允许被网关改写的字段）——必须显式输出 null
        root.put("device_id", null);
        root.put("payload_type", envelope.payloadType());
        root.put("payload", envelope.payload() == null ? Map.of() : envelope.payload());
        try {
            return JSON.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("下行 Envelope 序列化失败", e);
        }
    }

    /**
     * 编码唤醒请求（§6.2：snake_case + epoch millis，缺省字段直接省略）
     *
     * @param wakeRequestId     唤醒幂等键
     * @param operationId       操作 ID（仅关联/审计）
     * @param vin               VIN（须与 Kafka Key 一致）
     * @param timeoutSeconds    等待秒数（1..300）
     * @param requestedAtMillis 请求时刻（epoch millis，可选，仅审计）
     * @return JSON 文本（≤2KB）
     */
    public static String encodeWakeRequest(String wakeRequestId, String operationId, String vin,
                                           int timeoutSeconds, Long requestedAtMillis) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("wake_request_id", wakeRequestId);
        root.put("operation_id", operationId);
        root.put("vin", vin);
        root.put("reason", "REMOTE_OPERATION");
        if (requestedAtMillis != null) {
            root.put("requested_at_ms", requestedAtMillis);
        }
        root.put("timeout_seconds", timeoutSeconds);
        try {
            return JSON.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("唤醒请求序列化失败", e);
        }
    }

    // ------------------------------------------------------------------ 上行解码

    /**
     * 解析 {@code vagw.rvo.uplink}（原始 Envelope bytes）
     *
     * @param raw        JSON 文本
     * @param vin        Kafka Key（可信 VIN）
     * @param receivedAt 云端接收时刻
     * @return 上行命令；未知 {@code payload_type} 返回 {@code null}
     */
    public static RemoteUplinkCommand parseUplink(String raw, String vin, Instant receivedAt) {
        JSONObject envelope = JSONUtil.parseObj(raw);
        String payloadType = envelope.getStr("payload_type");
        if (StrUtil.isBlank(payloadType)) {
            throw new IllegalArgumentException("上行 Envelope 缺少 payload_type");
        }
        String messageId = envelope.getStr("message_id");
        String operationId = envelope.getStr("request_id");
        JSONObject payload = envelope.getJSONObject("payload") == null ? new JSONObject(true)
                : envelope.getJSONObject("payload");

        RemoteUplinkCommand.RemoteUplinkCommandBuilder builder = RemoteUplinkCommand.builder()
                .messageId(messageId)
                .operationId(operationId)
                .vin(vin)
                .receivedAt(receivedAt);

        if (PAYLOAD_ACK.equals(payloadType)) {
            builder.payloadType(RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_ACK)
                    .ackStatus(parseAckStatus(payload.getStr("ackStatus")))
                    .vehicleReasonCode(intOrNull(payload, "reasonCode"))
                    .occurredAt(WireInstantParser.parse(payload.get("occurredAt")));
            return builder.build();
        }
        if (PAYLOAD_PROGRESS.equals(payloadType)) {
            builder.payloadType(RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_PROGRESS)
                    .progressPhase(parseProgressPhase(payload.getStr("phase")))
                    .occurredAt(WireInstantParser.parse(payload.get("occurredAt")));
            return builder.build();
        }
        if (PAYLOAD_RESULT.equals(payloadType)) {
            builder.payloadType(RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_RESULT)
                    .outcome(payload.getStr("outcome"))
                    .vehicleReasonCode(intOrNull(payload, "reasonCode"))
                    .occurredAt(WireInstantParser.parse(payload.get("occurredAt")))
                    .targets(parseTargets(payload.getJSONArray("targets")))
                    .fields(parseFields(payload.getJSONArray("fields"), receivedAt));
            return builder.build();
        }
        if (PAYLOAD_STATE_REPORT.equals(payloadType)) {
            builder.payloadType(RemoteUplinkCommand.PayloadType.VEHICLE_STATE_REPORT)
                    .occurredAt(WireInstantParser.parse(payload.get("reportedAt")))
                    .fields(parseFields(payload.getJSONArray("fields"), receivedAt));
            return builder.build();
        }
        // 无对应 payload_type 的 EVENT：契约违背（不推进状态）
        return null;
    }

    /**
     * 解析 {@code vagw.rvo.delivery}（snake_case；EX-01 缺失容忍）
     *
     * @param raw JSON 文本
     * @return 投递事实命令；{@code vin}/关联键均可为 null（EX-02 场景）
     */
    public static RemoteDeliveryFactCommand parseDelivery(String raw) {
        JSONObject node = JSONUtil.parseObj(raw);
        String originalMessageId = node.getStr("original_message_id");
        String correlationId = node.getStr("correlation_id");
        String vin = node.getStr("vin");
        RemoteDeliveryFactCommand.Stage stage = parseStage(node.getStr("stage"));
        RemoteDeliveryFactCommand.Outcome outcome = parseOutcome(node.getStr("outcome"));
        String reason = node.getStr("reason");
        boolean retryable = Boolean.TRUE.equals(node.getBool("retryable"));
        Long retryAfterMs = node.getLong("retry_after_ms");
        Instant occurredAt = epochMillisOrIso(node.get("occurred_at_ms"));
        // EX-01：gateway_trace_id 缺失/null/未知值一律容忍，不参与任何判定
        String gatewayTraceId = node.getStr("gateway_trace_id");
        return new RemoteDeliveryFactCommand(originalMessageId, correlationId, vin, stage, outcome, reason,
                retryable, retryAfterMs, occurredAt, gatewayTraceId);
    }

    /**
     * 解析 {@code vagw.rvo.wake}（snake_case + epoch millis）
     *
     * @param raw JSON 文本
     * @return 唤醒事实；{@code detail_reason} 仅运维，不解析、不参与判定
     */
    public static WakeFact parseWakeFact(String raw) {
        JSONObject node = JSONUtil.parseObj(raw);
        return new WakeFact(node.getStr("wake_request_id"), node.getStr("operation_id"), node.getStr("vin"),
                Boolean.TRUE.equals(node.getBool("accepted")), node.getStr("channel"),
                node.getStr("reject_reason"), epochMillisOrIso(node.get("occurred_at_ms")));
    }

    /**
     * 唤醒受理事实（{@code vagw.rvo.wake}）
     *
     * @param wakeRequestId 唤醒幂等键
     * @param operationId   关联操作 ID
     * @param vin           VIN
     * @param accepted      通道是否受理（<b>仅</b>表示受理，不表示已上线/会话恢复/业务成功）
     * @param channel       通道（NONE/STUB/SMS/TBOX_SLEEP_WAKE）
     * @param rejectReason  拒绝原因（accepted=true 时为 null）
     * @param occurredAt    事实发生时刻
     */
    public record WakeFact(String wakeRequestId, String operationId, String vin, boolean accepted, String channel,
                           String rejectReason, Instant occurredAt) {
        public static final String REASON_SESSION_RESTORED = "SESSION_RESTORED";
    }

    // ------------------------------------------------------------------ 内部映射

    private static RemoteUplinkCommand.AckStatus parseAckStatus(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Ack 缺少 ackStatus");
        }
        return RemoteUplinkCommand.AckStatus.valueOf(value);
    }

    private static RemoteUplinkCommand.ProgressPhase parseProgressPhase(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Progress 缺少 phase");
        }
        return RemoteUplinkCommand.ProgressPhase.valueOf(value);
    }

    private static RemoteDeliveryFactCommand.Stage parseStage(String value) {
        if (value == null) {
            throw new IllegalArgumentException("投递事实缺少 stage");
        }
        return RemoteDeliveryFactCommand.Stage.valueOf(value);
    }

    private static RemoteDeliveryFactCommand.Outcome parseOutcome(String value) {
        if (value == null) {
            throw new IllegalArgumentException("投递事实缺少 outcome");
        }
        String normalized = value.startsWith("OUTCOME_") ? value.substring("OUTCOME_".length()) : value;
        return RemoteDeliveryFactCommand.Outcome.valueOf(normalized);
    }

    private static List<RemoteTargetReport> parseTargets(JSONArray array) {
        if (array == null || array.isEmpty()) {
            return List.of();
        }
        List<RemoteTargetReport> targets = new ArrayList<>(array.size());
        for (Object item : array) {
            JSONObject node = (JSONObject) item;
            targets.add(new RemoteTargetReport(node.getStr("targetKey"), node.getStr("state"),
                    intOrNull(node, "reasonCode")));
        }
        return targets;
    }

    private static List<RemoteFieldReport> parseFields(JSONArray array, Instant receivedAt) {
        if (array == null || array.isEmpty()) {
            return List.of();
        }
        List<RemoteFieldReport> fields = new ArrayList<>(array.size());
        for (Object item : array) {
            JSONObject node = (JSONObject) item;
            Instant collectedAt = null;
            if (node.get("collectedAt") != null) {
                collectedAt = WireInstantParser.parse(node.get("collectedAt"));
            }
            fields.add(new RemoteFieldReport(node.getStr("fieldCode"), intOrNull(node, "value"),
                    node.getStr("quality"), collectedAt, receivedAt,
                    isNullValue(node.get("sourceVersion")) ? null : node.getLong("sourceVersion")));
        }
        return fields;
    }

    private static boolean isNullValue(Object value) {
        return value == null || value instanceof JSONNull;
    }

    private static Integer intOrNull(JSONObject node, String key) {
        Object value = node.get(key);
        if (isNullValue(value)) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        return Integer.valueOf(value.toString());
    }

    private static Instant epochMillisOrIso(Object value) {
        if (isNullValue(value)) {
            return null;
        }
        if (value instanceof Number number) {
            return Instant.ofEpochMilli(number.longValue());
        }
        return WireInstantParser.parse(value);
    }

    /**
     * 构建受控摘录（§5.3 白名单六键），供消费端记账使用
     *
     * @param entries 键值对
     * @return 只含白名单键的摘录
     */
    public static Map<String, Object> excerpt(Map<String, Object> entries) {
        Map<String, Object> filtered = new LinkedHashMap<>();
        if (entries == null) {
            return filtered;
        }
        for (String key : List.of("payload_type", "message_id", "outcome", "reasonCode", "vehicleReasonCode",
                "fieldCode")) {
            Object value = entries.get(key);
            if (value != null) {
                filtered.put(key, value);
            }
        }
        return filtered;
    }
}
