package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONNull;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.core.JsonFactoryBuilder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.protobuf.InvalidProtocolBufferException;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.consumer.support.WireInstantParser;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.VinNormalizer;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteFieldReport;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationRequestPayload;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteTargetReport;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import vehicle.common.v1.Envelope;
import vehicle.rvo.v1.ClimateZone;
import vehicle.rvo.v1.FindVehicleMode;
import vehicle.rvo.v1.RemoteOperationAck;
import vehicle.rvo.v1.RemoteOperationAckStatus;
import vehicle.rvo.v1.RemoteOperationOutcome;
import vehicle.rvo.v1.RemoteOperationParameters;
import vehicle.rvo.v1.RemoteOperationProgress;
import vehicle.rvo.v1.RemoteOperationProgressPhase;
import vehicle.rvo.v1.RemoteOperationRequest;
import vehicle.rvo.v1.RemoteOperationResult;
import vehicle.rvo.v1.RemoteOperationTarget;
import vehicle.rvo.v1.RemoteOperationTargetResult;
import vehicle.rvo.v1.RemoteOperationType;
import vehicle.rvo.v1.VehicleFieldQuality;
import vehicle.rvo.v1.VehicleStateField;
import vehicle.rvo.v1.VehicleStateReport;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * RVO 报文编解码（IOV-TSP-DSN-CR-024 §14：common Envelope + proto-rvo payload 唯一 wire）。
 * <p>
 * 边界纪律：
 * <ul>
 *   <li>下行/上行 Envelope 唯一为 {@code vehicle.common.v1.VehicleMessageEnvelope} Protobuf bytes；
 *       payload 为 {@code vehicle.rvo.v1.*} 同版 bytes；</li>
 *   <li>Domain 只表达显式领域载荷，本类是 Protobuf 生成类型的唯一出现点；</li>
 *   <li>上行 {@code vin} 必填且与 Kafka Key 逐字一致、均为归一 VIN；{@code service}/{@code protocol_version}
 *       整串精确校验；未知 {@code payload_type} 返回 {@code null}（契约违背，不推进状态）；</li>
 *   <li>枚举 {@code UNSPECIFIED}/{@code UNRECOGNIZED} 与非法时间一律 fail-closed，不以 {@code now()} 兜底；</li>
 *   <li>{@code delivery} 为严格 RVO JSON profile（IOV-TSP-DSN-CR-025 §5）：键白名单、精确类型、
 *       stage 条件 presence、Key=vin 逐字一致，任何未登记键/表外枚举/隐式类型转换一律拒绝；</li>
 *   <li>{@code wake} 报文保持既有 UTF-8 JSON、snake_case、epoch millis 语义不变。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
public final class RemoteEnvelopeCodec {

    /**
     * 下行 payload 类型
     */
    public static final String PAYLOAD_REQUEST = "vehicle.rvo.v1.RemoteOperationRequest";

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

    /**
     * RVO 业务域（精确校验）
     */
    public static final String SERVICE_RVO = "vehicle.rvo";

    /**
     * RVO Envelope 交换契约版本（不透明整串，精确校验）
     */
    public static final String PROTOCOL_VERSION_RVO_V1 = "rvo-v1";

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * delivery 严格解析器（拒绝重复键与尾随内容；不允许单引号/注释/无引号键）
     */
    private static final ObjectMapper DELIVERY_JSON = new ObjectMapper(
            new JsonFactoryBuilder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    /**
     * delivery 允许键（RVO JSON profile §5.1；未登记键一律 fail-closed）
     */
    private static final Set<String> DELIVERY_KEYS = Set.of(
            "original_message_id", "correlation_id", "vin", "stage", "outcome", "reason",
            "retryable", "retry_after_ms", "occurred_at_ms", "gateway_trace_id");

    private RemoteEnvelopeCodec() {
    }

    // ------------------------------------------------------------------ 下行编码

    /**
     * 编码下行 Envelope（common Protobuf bytes）。
     *
     * @param envelope 下行信封（含显式领域载荷）
     * @return {@code VehicleMessageEnvelope} 序列化字节
     */
    public static byte[] encodeDownlink(RemoteOperationDispatchPort.DownlinkEnvelope envelope) {
        if (envelope == null || envelope.payload() == null) {
            throw new IllegalArgumentException("下行 Envelope 缺少领域载荷");
        }
        RemoteOperationRequest request = toProtoRequest(envelope.payload());
        Envelope.VehicleMessageEnvelope message = Envelope.VehicleMessageEnvelope.newBuilder()
                .setMessageId(nullToEmpty(envelope.messageId()))
                .setRequestId(nullToEmpty(envelope.requestId()))
                .setTimestampMs(envelope.timestampMs())
                // device_id：Proto 默认空值，由 VAGW 按可信会话填充（唯一允许被网关改写的字段）
                .setVin(nullToEmpty(envelope.vin()))
                .setIdempotencyKey(nullToEmpty(envelope.idempotencyKey()))
                .setExpireAtMs(envelope.expireAtMs())
                .setMessageKind(Envelope.MessageKind.MESSAGE_KIND_REQUEST)
                .setService(nullToEmpty(envelope.service()))
                .setProtocolVersion(nullToEmpty(envelope.protocolVersion()))
                .setPayloadType(nullToEmpty(envelope.payloadType()))
                .setPayload(request.toByteString())
                .build();
        return message.toByteArray();
    }

    /**
     * 编码唤醒请求（§7.12.7.2：snake_case + epoch millis，缺省字段直接省略）——保持 JSON 不变。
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
     * 解析 {@code vagw.rvo.uplink}（原始 Envelope Protobuf bytes）。
     *
     * @param raw        {@code VehicleMessageEnvelope} 原始字节（VAGW 原样生产）
     * @param kafkaKeyVin Kafka Key（可信 VIN）
     * @param receivedAt 云端接收时刻
     * @return 上行命令；未知（非上行）{@code payload_type} 返回 {@code null}
     */
    public static RemoteUplinkCommand parseUplink(byte[] raw, String kafkaKeyVin, Instant receivedAt) {
        if (raw == null || raw.length == 0) {
            throw new IllegalArgumentException("上行 Envelope 为空");
        }
        String keyVin = kafkaKeyVin == null ? null : kafkaKeyVin.trim();
        if (StrUtil.isBlank(keyVin)) {
            throw new IllegalArgumentException("上行消息缺少 Key(VIN)");
        }
        Envelope.VehicleMessageEnvelope envelope;
        try {
            envelope = Envelope.VehicleMessageEnvelope.parseFrom(raw);
        } catch (InvalidProtocolBufferException e) {
            throw new IllegalArgumentException("上行 Envelope 非法 Protobuf bytes", e);
        }
        validateEnvelope(envelope, keyVin);

        String messageId = StrUtil.blankToDefault(envelope.getMessageId(), null);
        if (messageId == null) {
            throw new IllegalArgumentException("上行 Envelope 缺少 message_id");
        }
        String operationId = StrUtil.blankToDefault(envelope.getRequestId(), null);
        String payloadType = envelope.getPayloadType();
        if (StrUtil.isBlank(payloadType)) {
            throw new IllegalArgumentException("上行 Envelope 缺少 payload_type");
        }

        RemoteUplinkCommand.RemoteUplinkCommandBuilder builder = RemoteUplinkCommand.builder()
                .messageId(messageId)
                .operationId(operationId)
                .vin(keyVin)
                .receivedAt(receivedAt);

        try {
            byte[] payloadBytes = envelope.getPayload().toByteArray();
            if (PAYLOAD_ACK.equals(payloadType)) {
                requireOperationId(operationId, payloadType);
                RemoteOperationAck payload = RemoteOperationAck.parseFrom(payloadBytes);
                return builder.payloadType(RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_ACK)
                        .ackStatus(parseAckStatus(payload.getAckStatusValue()))
                        .vehicleReasonCode(unsignedReasonCode(payload.getReasonCode()))
                        .occurredAt(requiredInstant(payload.getOccurredAtMs(), "occurred_at_ms"))
                        .build();
            }
            if (PAYLOAD_PROGRESS.equals(payloadType)) {
                requireOperationId(operationId, payloadType);
                RemoteOperationProgress payload = RemoteOperationProgress.parseFrom(payloadBytes);
                return builder.payloadType(RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_PROGRESS)
                        .progressPhase(parseProgressPhase(payload.getPhaseValue()))
                        .occurredAt(requiredInstant(payload.getOccurredAtMs(), "occurred_at_ms"))
                        .build();
            }
            if (PAYLOAD_RESULT.equals(payloadType)) {
                requireOperationId(operationId, payloadType);
                RemoteOperationResult payload = RemoteOperationResult.parseFrom(payloadBytes);
                return builder.payloadType(RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_RESULT)
                        .outcome(outcomeName(payload.getOutcomeValue()))
                        .vehicleReasonCode(unsignedReasonCode(payload.getReasonCode()))
                        .occurredAt(requiredInstant(payload.getOccurredAtMs(), "occurred_at_ms"))
                        .targets(parseTargets(payload.getTargetsList()))
                        .fields(parseFields(payload.getFieldsList(), receivedAt))
                        .build();
            }
            if (PAYLOAD_STATE_REPORT.equals(payloadType)) {
                VehicleStateReport payload = VehicleStateReport.parseFrom(payloadBytes);
                return builder.payloadType(RemoteUplinkCommand.PayloadType.VEHICLE_STATE_REPORT)
                        .occurredAt(requiredInstant(payload.getReportedAtMs(), "reported_at_ms"))
                        .fields(parseFields(payload.getFieldsList(), receivedAt))
                        .build();
            }
        } catch (InvalidProtocolBufferException e) {
            throw new IllegalArgumentException("上行 payload 非法 Protobuf bytes: " + payloadType, e);
        }
        // 无对应上行 payload_type：契约违背（不推进状态）
        return null;
    }

    /**
     * 解析 {@code vagw.rvo.delivery}（严格 RVO JSON profile，IOV-TSP-DSN-CR-025 §5）。
     * <p>
     * 键白名单、精确类型、{@code stage} 条件 presence、{@code outcome} 完整词表与 {@code Key=vin}
     * 全部在此完成；任何不合规报文抛 {@link IllegalArgumentException}（契约违背，不推进状态）。
     *
     * @param raw         UTF-8 JSON 文本
     * @param kafkaKeyVin Kafka Key（可信 VIN）
     * @return 投递事实命令
     */
    public static RemoteDeliveryFactCommand parseDelivery(String raw, String kafkaKeyVin) {
        if (StrUtil.isBlank(raw)) {
            throw new IllegalArgumentException("投递事实报文为空");
        }
        String keyVin = kafkaKeyVin == null ? null : kafkaKeyVin.trim();
        if (StrUtil.isBlank(keyVin)) {
            throw new IllegalArgumentException("投递事实缺少 Key(VIN)");
        }
        JsonNode root;
        try {
            root = DELIVERY_JSON.readTree(raw);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("投递事实报文非法 JSON", e);
        }
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("投递事实报文根节点必须为 JSON object");
        }
        Iterator<String> names = root.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!DELIVERY_KEYS.contains(name)) {
                throw new IllegalArgumentException("投递事实包含未登记键: " + name);
            }
        }
        String vin = requiredText(root, "vin");
        if (!vin.equals(keyVin)) {
            throw new IllegalArgumentException("投递事实 vin 与 Kafka Key 不一致");
        }
        RemoteDeliveryFactCommand.Stage stage = parseStage(requiredText(root, "stage"));
        RemoteDeliveryFactCommand.Outcome outcome = parseDeliveryOutcome(requiredText(root, "outcome"));
        String originalMessageId = parseOriginalMessageId(root, stage);
        String correlationId = optionalText(root, "correlation_id");
        String reason = optionalText(root, "reason");
        if (outcome == RemoteDeliveryFactCommand.Outcome.REJECTED && StrUtil.isBlank(reason)) {
            throw new IllegalArgumentException("投递事实 OUTCOME_REJECTED 缺少 reason");
        }
        boolean retryable = requiredBoolean(root, "retryable");
        Long retryAfterMs = optionalLong(root, "retry_after_ms");
        long occurredAtMs = requiredLong(root, "occurred_at_ms");
        if (occurredAtMs <= 0) {
            throw new IllegalArgumentException("投递事实 occurred_at_ms 非法: " + occurredAtMs);
        }
        // gateway_trace_id 为唯一允许的 JSON 扩展：可缺键/可 null，不参与任何判定
        String gatewayTraceId = optionalNullableText(root, "gateway_trace_id");
        return new RemoteDeliveryFactCommand(originalMessageId, correlationId, vin, stage, outcome, reason,
                retryable, retryAfterMs, Instant.ofEpochMilli(occurredAtMs), gatewayTraceId);
    }

    /**
     * 解析 {@code vagw.rvo.wake}（snake_case + epoch millis）——保持 JSON 不变。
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

    // ------------------------------------------------------------------ Envelope 校验

    private static void validateEnvelope(Envelope.VehicleMessageEnvelope envelope, String keyVin) {
        if (!SERVICE_RVO.equals(envelope.getService())) {
            throw new IllegalArgumentException("上行 Envelope service 非法: " + envelope.getService());
        }
        if (!PROTOCOL_VERSION_RVO_V1.equals(envelope.getProtocolVersion())) {
            throw new IllegalArgumentException("上行 Envelope protocol_version 非法: "
                    + envelope.getProtocolVersion());
        }
        String vin = envelope.getVin();
        if (StrUtil.isBlank(vin) || !vin.equals(keyVin) || !vin.equals(VinNormalizer.normalize(vin))) {
            throw new IllegalArgumentException("上行 Envelope vin 缺失/非归一或与 Kafka Key 不一致");
        }
    }

    private static void requireOperationId(String operationId, String payloadType) {
        if (StrUtil.isBlank(operationId)) {
            throw new IllegalArgumentException("上行 " + payloadType + " 缺少 request_id(operationId)");
        }
    }

    // ------------------------------------------------------------------ 领域 → Proto

    private static RemoteOperationRequest toProtoRequest(RemoteOperationRequestPayload payload) {
        RemoteOperationRequest.Builder builder = RemoteOperationRequest.newBuilder()
                .setOperationType(operationType(payload.operationType()))
                .setCapabilityVersion(nullToEmpty(payload.capabilityVersion()));
        if (payload.targets() != null) {
            for (RemoteOperationRequestPayload.Target target : payload.targets()) {
                if (target == null) {
                    throw new IllegalArgumentException("targets 项为空");
                }
                RemoteOperationTarget.Builder targetBuilder = RemoteOperationTarget.newBuilder()
                        .setTargetKey(nullToEmpty(target.targetKey()));
                if (target.action() != null) {
                    targetBuilder.setAction(targetAction(target.action()));
                }
                if (target.positionPercent() != null) {
                    targetBuilder.setPositionPercent(target.positionPercent());
                }
                builder.addTargets(targetBuilder);
            }
        }
        builder.setParameters(toProtoParameters(payload.parameters()));
        if (payload.requestedFields() != null) {
            builder.addAllRequestedFields(payload.requestedFields());
        }
        return builder.build();
    }

    private static RemoteOperationParameters toProtoParameters(RemoteOperationRequestPayload.Parameters parameters) {
        RemoteOperationParameters.Builder builder = RemoteOperationParameters.newBuilder();
        if (parameters == null) {
            return builder.build();
        }
        if (parameters.mode() != null) {
            builder.setMode(findVehicleMode(parameters.mode()));
        }
        if (parameters.durationSeconds() != null) {
            builder.setDurationSeconds(parameters.durationSeconds());
        }
        if (parameters.targetTempCelsius() != null) {
            builder.setTargetTempDecicelsius(toDecicelsius(parameters.targetTempCelsius()));
        }
        if (parameters.zone() != null) {
            builder.setZone(climateZone(parameters.zone()));
        }
        if (parameters.durationMinutes() != null) {
            builder.setDurationMinutes(parameters.durationMinutes());
        }
        return builder.build();
    }

    private static RemoteOperationType operationType(String literal) {
        if (literal == null) {
            throw new IllegalArgumentException("operationType 缺失");
        }
        return switch (literal) {
            case "STATE_REFRESH" -> RemoteOperationType.REMOTE_OPERATION_TYPE_STATE_REFRESH;
            case "FIND_VEHICLE" -> RemoteOperationType.REMOTE_OPERATION_TYPE_FIND_VEHICLE;
            case "LOCK" -> RemoteOperationType.REMOTE_OPERATION_TYPE_LOCK;
            case "UNLOCK" -> RemoteOperationType.REMOTE_OPERATION_TYPE_UNLOCK;
            case "WINDOW_OPEN" -> RemoteOperationType.REMOTE_OPERATION_TYPE_WINDOW_OPEN;
            case "WINDOW_CLOSE" -> RemoteOperationType.REMOTE_OPERATION_TYPE_WINDOW_CLOSE;
            case "CLIMATE_ON" -> RemoteOperationType.REMOTE_OPERATION_TYPE_CLIMATE_ON;
            case "CLIMATE_OFF" -> RemoteOperationType.REMOTE_OPERATION_TYPE_CLIMATE_OFF;
            default -> throw new IllegalArgumentException("未知 operationType: " + literal);
        };
    }

    private static vehicle.rvo.v1.RemoteTargetAction targetAction(String literal) {
        return switch (literal) {
            case "OPEN" -> vehicle.rvo.v1.RemoteTargetAction.REMOTE_TARGET_ACTION_OPEN;
            case "CLOSE" -> vehicle.rvo.v1.RemoteTargetAction.REMOTE_TARGET_ACTION_CLOSE;
            default -> throw new IllegalArgumentException("未知 target action: " + literal);
        };
    }

    private static FindVehicleMode findVehicleMode(String literal) {
        return switch (literal) {
            case "LIGHT_ONLY" -> FindVehicleMode.FIND_VEHICLE_MODE_LIGHT_ONLY;
            case "HORN_ONLY" -> FindVehicleMode.FIND_VEHICLE_MODE_HORN_ONLY;
            case "LIGHT_AND_HORN" -> FindVehicleMode.FIND_VEHICLE_MODE_LIGHT_AND_HORN;
            default -> throw new IllegalArgumentException("未知寻车模式: " + literal);
        };
    }

    private static ClimateZone climateZone(String literal) {
        return switch (literal) {
            case "DRIVER" -> ClimateZone.CLIMATE_ZONE_DRIVER;
            case "PASSENGER" -> ClimateZone.CLIMATE_ZONE_PASSENGER;
            case "ALL" -> ClimateZone.CLIMATE_ZONE_ALL;
            default -> throw new IllegalArgumentException("未知空调分区: " + literal);
        };
    }

    private static int toDecicelsius(BigDecimal celsius) {
        int decicelsius;
        try {
            decicelsius = celsius.movePointRight(1).setScale(0, RoundingMode.HALF_UP).intValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("温度无法编码为 0.1℃ 整数: " + celsius, e);
        }
        if (decicelsius < 0) {
            throw new IllegalArgumentException("温度不得为负: " + celsius);
        }
        return decicelsius;
    }

    // ------------------------------------------------------------------ Proto → 领域

    private static RemoteUplinkCommand.AckStatus parseAckStatus(int value) {
        return switch (value) {
            case RemoteOperationAckStatus.REMOTE_OPERATION_ACK_STATUS_ACCEPTED_VALUE ->
                    RemoteUplinkCommand.AckStatus.ACCEPTED;
            case RemoteOperationAckStatus.REMOTE_OPERATION_ACK_STATUS_REJECTED_VALUE ->
                    RemoteUplinkCommand.AckStatus.REJECTED;
            case RemoteOperationAckStatus.REMOTE_OPERATION_ACK_STATUS_DUPLICATE_VALUE ->
                    RemoteUplinkCommand.AckStatus.DUPLICATE;
            default -> throw new IllegalArgumentException("未知 ack_status: " + value);
        };
    }

    private static RemoteUplinkCommand.ProgressPhase parseProgressPhase(int value) {
        return switch (value) {
            case RemoteOperationProgressPhase.REMOTE_OPERATION_PROGRESS_PHASE_VALIDATING_VALUE ->
                    RemoteUplinkCommand.ProgressPhase.VALIDATING;
            case RemoteOperationProgressPhase.REMOTE_OPERATION_PROGRESS_PHASE_DISPATCHING_VALUE ->
                    RemoteUplinkCommand.ProgressPhase.DISPATCHING;
            case RemoteOperationProgressPhase.REMOTE_OPERATION_PROGRESS_PHASE_EXECUTING_VALUE ->
                    RemoteUplinkCommand.ProgressPhase.EXECUTING;
            default -> throw new IllegalArgumentException("未知 progress phase: " + value);
        };
    }

    private static RemoteOperationOutcome parseOutcome(int value) {
        return switch (value) {
            case RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_SUCCEEDED_VALUE ->
                    RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_SUCCEEDED;
            case RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_PARTIAL_VALUE ->
                    RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_PARTIAL;
            case RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_FAILED_VALUE ->
                    RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_FAILED;
            case RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_UNKNOWN_VALUE ->
                    RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_UNKNOWN;
            default -> throw new IllegalArgumentException("未知 outcome: " + value);
        };
    }

    private static String outcomeName(int value) {
        return switch (parseOutcome(value)) {
            case REMOTE_OPERATION_OUTCOME_SUCCEEDED -> "SUCCEEDED";
            case REMOTE_OPERATION_OUTCOME_PARTIAL -> "PARTIAL";
            case REMOTE_OPERATION_OUTCOME_FAILED -> "FAILED";
            default -> "UNKNOWN";
        };
    }

    private static String parseFieldQuality(int value) {
        return switch (value) {
            case VehicleFieldQuality.VEHICLE_FIELD_QUALITY_VALID_VALUE -> "VALID";
            case VehicleFieldQuality.VEHICLE_FIELD_QUALITY_INVALID_VALUE -> "INVALID";
            case VehicleFieldQuality.VEHICLE_FIELD_QUALITY_UNSUPPORTED_VALUE -> "UNSUPPORTED";
            case VehicleFieldQuality.VEHICLE_FIELD_QUALITY_UNKNOWN_VALUE -> "UNKNOWN";
            default -> throw new IllegalArgumentException("未知字段质量: " + value);
        };
    }

    private static List<RemoteTargetReport> parseTargets(List<RemoteOperationTargetResult> targets) {
        if (targets == null || targets.isEmpty()) {
            return List.of();
        }
        List<RemoteTargetReport> reports = new ArrayList<>(targets.size());
        for (RemoteOperationTargetResult target : targets) {
            reports.add(new RemoteTargetReport(target.getTargetKey(), outcomeName(target.getOutcomeValue()),
                    unsignedReasonCode(target.getReasonCode())));
        }
        return reports;
    }

    private static List<RemoteFieldReport> parseFields(List<VehicleStateField> fields, Instant receivedAt) {
        if (fields == null || fields.isEmpty()) {
            return List.of();
        }
        List<RemoteFieldReport> reports = new ArrayList<>(fields.size());
        for (VehicleStateField field : fields) {
            // uint64 source_version 超出 Java 正 long 有效域：拒绝该字段（不静默转负值）
            if (field.hasSourceVersion() && field.getSourceVersion() < 0) {
                continue;
            }
            Instant collectedAt = field.getCollectedAtMs() > 0 ? Instant.ofEpochMilli(field.getCollectedAtMs()) : null;
            reports.add(new RemoteFieldReport(StrUtil.blankToDefault(field.getFieldCode(), null),
                    field.hasValue() ? field.getValue() : null,
                    parseFieldQuality(field.getQualityValue()), collectedAt, receivedAt,
                    field.hasSourceVersion() ? field.getSourceVersion() : null));
        }
        return reports;
    }

    private static Long unsignedReasonCode(int raw) {
        return Integer.toUnsignedLong(raw);
    }

    private static Instant requiredInstant(long epochMillis, String field) {
        if (epochMillis <= 0) {
            throw new IllegalArgumentException("上行 payload 缺少/非法 " + field);
        }
        return Instant.ofEpochMilli(epochMillis);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    // ------------------------------------------------------------------ JSON 内部映射（delivery/wake 保持）

    // ------------------------------------------------------------------ delivery 严格校验

    private static String parseOriginalMessageId(JsonNode root, RemoteDeliveryFactCommand.Stage stage) {
        JsonNode node = root.get("original_message_id");
        if (node == null) {
            if (stage == RemoteDeliveryFactCommand.Stage.DOWNLINK_RECEIVED) {
                throw new IllegalArgumentException("投递事实 DOWNLINK_RECEIVED 缺少 original_message_id");
            }
            return null;
        }
        if (!node.isTextual() || StrUtil.isBlank(node.textValue())) {
            throw new IllegalArgumentException("投递事实 original_message_id 必须为非空字符串（absent 须省键）");
        }
        return node.textValue();
    }

    private static String requiredText(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || !node.isTextual() || StrUtil.isBlank(node.textValue())) {
            throw new IllegalArgumentException("投递事实缺少/非法 " + field);
        }
        return node.textValue();
    }

    private static String optionalText(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null) {
            return null;
        }
        if (!node.isTextual()) {
            throw new IllegalArgumentException("投递事实 " + field + " 必须为 JSON string");
        }
        return node.textValue();
    }

    private static String optionalNullableText(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            throw new IllegalArgumentException("投递事实 " + field + " 必须为 JSON string 或 null");
        }
        return node.textValue();
    }

    private static boolean requiredBoolean(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || !node.isBoolean()) {
            throw new IllegalArgumentException("投递事实 " + field + " 必须为 JSON boolean");
        }
        return node.booleanValue();
    }

    private static long requiredLong(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong()) {
            throw new IllegalArgumentException("投递事实 " + field + " 必须为 int64");
        }
        return node.longValue();
    }

    private static Long optionalLong(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null) {
            return null;
        }
        if (!node.isIntegralNumber() || !node.canConvertToLong()) {
            throw new IllegalArgumentException("投递事实 " + field + " 必须为 int64");
        }
        return node.longValue();
    }

    private static RemoteDeliveryFactCommand.Stage parseStage(String value) {
        return switch (value) {
            case "DOWNLINK_RECEIVED" -> RemoteDeliveryFactCommand.Stage.DOWNLINK_RECEIVED;
            case "WAKE_GATE" -> RemoteDeliveryFactCommand.Stage.WAKE_GATE;
            case "SESSION_RECOVERY" -> RemoteDeliveryFactCommand.Stage.SESSION_RECOVERY;
            default -> throw new IllegalArgumentException("投递事实 stage 表外: " + value);
        };
    }

    private static RemoteDeliveryFactCommand.Outcome parseDeliveryOutcome(String value) {
        return switch (value) {
            case "OUTCOME_ACCEPTED" -> RemoteDeliveryFactCommand.Outcome.ACCEPTED;
            case "OUTCOME_REJECTED" -> RemoteDeliveryFactCommand.Outcome.REJECTED;
            case "OUTCOME_UNKNOWN" -> RemoteDeliveryFactCommand.Outcome.UNKNOWN;
            default -> throw new IllegalArgumentException("投递事实 outcome 表外: " + value);
        };
    }

    private static boolean isNullValue(Object value) {
        return value == null || value instanceof JSONNull;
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
