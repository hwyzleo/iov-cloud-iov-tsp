package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support;

import com.google.protobuf.Message;
import com.google.protobuf.UnknownFieldSet;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationRequestPayload;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vehicle.common.v1.Envelope;
import vehicle.rvo.v1.RemoteOperationAck;
import vehicle.rvo.v1.RemoteOperationAckStatus;
import vehicle.rvo.v1.RemoteOperationOutcome;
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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RVO Protobuf Envelope 编解码（IOV-TSP-DSN-CR-024 §14 / TC024-01～08）。
 *
 * @author hwyz_leo
 */
class RemoteEnvelopeCodecTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final String OPERATION_ID = "RMT01JQ8Z3K4M5N6P7Q8R9S0T1U";

    private static final String MESSAGE_ID = "MSG01JQ8Z3K4M5N6P7Q8R9S0T1U";

    private static final Instant NOW = Instant.parse("2026-12-01T02:00:00Z");

    // ------------------------------------------------------------------ 下行

    @Test
    @DisplayName("TC024-01 下行：common Envelope + RemoteOperationRequest bytes；device_id 空；service/version/kind 正确")
    void encodeDownlink() throws Exception {
        byte[] bytes = RemoteEnvelopeCodec.encodeDownlink(downlinkEnvelope());

        Envelope.VehicleMessageEnvelope envelope = Envelope.VehicleMessageEnvelope.parseFrom(bytes);
        assertThat(envelope.getMessageId()).isEqualTo(MESSAGE_ID);
        assertThat(envelope.getRequestId()).isEqualTo(OPERATION_ID);
        assertThat(envelope.getVin()).isEqualTo(VIN);
        assertThat(envelope.getService()).isEqualTo("vehicle.rvo");
        assertThat(envelope.getProtocolVersion()).isEqualTo("rvo-v1");
        assertThat(envelope.getMessageKind()).isEqualTo(Envelope.MessageKind.MESSAGE_KIND_REQUEST);
        assertThat(envelope.getIdempotencyKey()).isEqualTo("rmt:" + OPERATION_ID + ":1");
        assertThat(envelope.hasExpireAtMs()).isTrue();
        assertThat(envelope.getExpireAtMs()).isEqualTo(1764576781120L);
        assertThat(envelope.getTimestampMs()).isEqualTo(NOW.toEpochMilli());
        assertThat(envelope.getDeviceId()).isEmpty();
        assertThat(envelope.hasCorrelationId()).isFalse();
        assertThat(envelope.getPayloadType()).isEqualTo(RemoteEnvelopeCodec.PAYLOAD_REQUEST);
        assertThat(envelope.getPayload().isEmpty()).isFalse();

        RemoteOperationRequest request = RemoteOperationRequest.parseFrom(envelope.getPayload());
        assertThat(request.getOperationType()).isEqualTo(RemoteOperationType.REMOTE_OPERATION_TYPE_STATE_REFRESH);
        assertThat(request.getCapabilityVersion()).isEqualTo("cap-v1");
        assertThat(request.getTargetsCount()).isZero();
        assertThat(request.getRequestedFieldsList()).containsExactly("LOCK_STATE");
        assertThat(request.hasParameters()).isTrue();
        assertThat(request.getParameters().hasMode()).isFalse();
    }

    @Test
    @DisplayName("TC024-04 每次实际传输 message_id 不同；request_id 与 idempotency_key 稳定")
    void messageIdIsUniquePerTransmission() throws Exception {
        RemoteOperationDispatchPort.DownlinkEnvelope first = downlinkEnvelopeWithNewMessageId();
        RemoteOperationDispatchPort.DownlinkEnvelope second = downlinkEnvelopeWithNewMessageId();
        Envelope.VehicleMessageEnvelope firstEnvelope =
                Envelope.VehicleMessageEnvelope.parseFrom(RemoteEnvelopeCodec.encodeDownlink(first));
        Envelope.VehicleMessageEnvelope secondEnvelope =
                Envelope.VehicleMessageEnvelope.parseFrom(RemoteEnvelopeCodec.encodeDownlink(second));

        assertThat(firstEnvelope.getMessageId()).startsWith("MSG").hasSize(29);
        assertThat(firstEnvelope.getMessageId()).isNotEqualTo(secondEnvelope.getMessageId());
        assertThat(firstEnvelope.getRequestId()).isEqualTo(secondEnvelope.getRequestId());
        assertThat(firstEnvelope.getIdempotencyKey()).isEqualTo(secondEnvelope.getIdempotencyKey());
    }

    @Test
    @DisplayName("TC024-07 下行：五类枚举/平铺 targets/温度℃→0.1℃/requestedFields 逐值写入")
    void encodeDownlinkWindowAndClimateParameters() throws Exception {
        RemoteOperationRequestPayload payload = new RemoteOperationRequestPayload(
                "WINDOW_OPEN",
                List.of(new RemoteOperationRequestPayload.Target("WINDOW:FRONT_LEFT", "OPEN", 50),
                        new RemoteOperationRequestPayload.Target("WINDOW:REAR_LEFT", null, null)),
                new RemoteOperationRequestPayload.Parameters("LIGHT_ONLY", 15, new BigDecimal("22.5"), "ALL", 10),
                List.of(), "cap-v1");
        byte[] bytes = RemoteEnvelopeCodec.encodeDownlink(new RemoteOperationDispatchPort.DownlinkEnvelope(
                MESSAGE_ID, OPERATION_ID, "vehicle.rvo", "rvo-v1", "rmt:" + OPERATION_ID + ":1",
                1764576781120L, NOW.toEpochMilli(), VIN,
                RemoteOperationDispatchPort.PayloadTypes.REMOTE_OPERATION_REQUEST, payload));

        RemoteOperationRequest request = RemoteOperationRequest.parseFrom(
                Envelope.VehicleMessageEnvelope.parseFrom(bytes).getPayload());
        assertThat(request.getOperationType()).isEqualTo(RemoteOperationType.REMOTE_OPERATION_TYPE_WINDOW_OPEN);
        assertThat(request.getTargetsCount()).isEqualTo(2);
        RemoteOperationTarget first = request.getTargets(0);
        assertThat(first.getTargetKey()).isEqualTo("WINDOW:FRONT_LEFT");
        assertThat(first.hasAction()).isTrue();
        assertThat(first.getActionValue()).isEqualTo(1);
        assertThat(first.hasPositionPercent()).isTrue();
        assertThat(first.getPositionPercent()).isEqualTo(50);
        RemoteOperationTarget second = request.getTargets(1);
        assertThat(second.hasAction()).isFalse();
        assertThat(second.hasPositionPercent()).isFalse();

        assertThat(request.getParameters().hasMode()).isTrue();
        assertThat(request.getParameters().getModeValue()).isEqualTo(1);
        assertThat(request.getParameters().getDurationSeconds()).isEqualTo(15);
        assertThat(request.getParameters().getTargetTempDecicelsius()).isEqualTo(225);
        assertThat(request.getParameters().getZoneValue()).isEqualTo(3);
        assertThat(request.getParameters().getDurationMinutes()).isEqualTo(10);
    }

    @Test
    @DisplayName("TC024-05 Envelope/payload unknown fields 经 parseFrom/toBuilder 保留")
    void unknownFieldsArePreserved() throws Exception {
        UnknownFieldSet unknown = UnknownFieldSet.newBuilder()
                .addField(100, UnknownFieldSet.Field.newBuilder().addVarint(42).build())
                .build();
        byte[] bytes = Envelope.VehicleMessageEnvelope.newBuilder()
                .mergeFrom(Envelope.VehicleMessageEnvelope.parseFrom(RemoteEnvelopeCodec.encodeDownlink(
                        downlinkEnvelope())))
                .setUnknownFields(unknown)
                .build()
                .toByteArray();

        Envelope.VehicleMessageEnvelope parsed = Envelope.VehicleMessageEnvelope.parseFrom(bytes);
        assertThat(parsed.getUnknownFields().asMap()).containsKey(100);
        assertThat(parsed.toBuilder().build().toByteArray()).isEqualTo(bytes);
    }

    @Test
    @DisplayName("TC024-06 模拟 VAGW：仅填充 device_id，payload bytes 与其他 Envelope 字段不变")
    void vagwOnlyRewritesDeviceId() throws Exception {
        Envelope.VehicleMessageEnvelope original = Envelope.VehicleMessageEnvelope.parseFrom(
                RemoteEnvelopeCodec.encodeDownlink(downlinkEnvelope()));

        Envelope.VehicleMessageEnvelope bridged = original.toBuilder().setDeviceId("HSM-UID-1").build();

        assertThat(bridged.getDeviceId()).isEqualTo("HSM-UID-1");
        assertThat(bridged.getPayload()).isEqualTo(original.getPayload());
        assertThat(bridged.getMessageId()).isEqualTo(original.getMessageId());
        assertThat(bridged.getRequestId()).isEqualTo(original.getRequestId());
        assertThat(bridged.getVin()).isEqualTo(original.getVin());
        assertThat(bridged.getPayloadType()).isEqualTo(original.getPayloadType());
        RemoteOperationRequest request = RemoteOperationRequest.parseFrom(bridged.getPayload());
        assertThat(request.getOperationType()).isEqualTo(RemoteOperationType.REMOTE_OPERATION_TYPE_STATE_REFRESH);
    }

    // ------------------------------------------------------------------ 上行

    @Test
    @DisplayName("TC024-02 上行 Ack：ack_status→ACCEPTED、occurred_at_ms→Instant、reason_code=0")
    void parseUplinkAck() {
        RemoteOperationAck payload = RemoteOperationAck.newBuilder()
                .setAckStatus(RemoteOperationAckStatus.REMOTE_OPERATION_ACK_STATUS_ACCEPTED)
                .setOccurredAtMs(NOW.toEpochMilli())
                .build();

        RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(uplink(payload), VIN, NOW.plusSeconds(1));

        assertThat(command.getPayloadType()).isEqualTo(RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_ACK);
        assertThat(command.getMessageId()).isEqualTo(MESSAGE_ID);
        assertThat(command.getOperationId()).isEqualTo(OPERATION_ID);
        assertThat(command.getVin()).isEqualTo(VIN);
        assertThat(command.getAckStatus()).isEqualTo(RemoteUplinkCommand.AckStatus.ACCEPTED);
        assertThat(command.getVehicleReasonCode()).isZero();
        assertThat(command.getOccurredAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("TC024-02 上行 Progress：phase=EXECUTING")
    void parseUplinkProgress() {
        RemoteOperationProgress payload = RemoteOperationProgress.newBuilder()
                .setPhase(RemoteOperationProgressPhase.REMOTE_OPERATION_PROGRESS_PHASE_EXECUTING)
                .setProgressSeq(3)
                .setOccurredAtMs(NOW.toEpochMilli())
                .build();

        RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(uplink(payload), VIN, NOW);

        assertThat(command.getPayloadType()).isEqualTo(RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_PROGRESS);
        assertThat(command.getProgressPhase()).isEqualTo(RemoteUplinkCommand.ProgressPhase.EXECUTING);
        assertThat(command.getOccurredAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("TC024-02/07 上行 Result：outcome/targets/fields、uint32 reason_code、int64 value 原值保留")
    void parseUplinkResult() {
        RemoteOperationResult payload = RemoteOperationResult.newBuilder()
                .setOutcome(RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_PARTIAL)
                .setReasonCode(4003)
                .setResultSeq(1)
                .setOccurredAtMs(NOW.toEpochMilli())
                .addTargets(RemoteOperationTargetResult.newBuilder()
                        .setTargetKey("WINDOW:FRONT_LEFT")
                        .setOutcome(RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_SUCCEEDED)
                        .setReasonCode(0))
                .addTargets(RemoteOperationTargetResult.newBuilder()
                        .setTargetKey("WINDOW:FRONT_RIGHT")
                        .setOutcome(RemoteOperationOutcome.REMOTE_OPERATION_OUTCOME_FAILED)
                        .setReasonCode(4003)
                        .setDetailTimeMs(NOW.toEpochMilli()))
                .addFields(VehicleStateField.newBuilder()
                        .setFieldCode("LOCK_STATE")
                        .setValue(1)
                        .setQuality(VehicleFieldQuality.VEHICLE_FIELD_QUALITY_VALID)
                        .setCollectedAtMs(NOW.minusSeconds(2).toEpochMilli())
                        .setSourceVersion(7))
                .build();

        RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(uplink(payload), VIN, NOW);

        assertThat(command.getOutcome()).isEqualTo("PARTIAL");
        assertThat(command.getVehicleReasonCode()).isEqualTo(4003L);
        assertThat(command.getTargets()).hasSize(2);
        assertThat(command.getTargets().get(1).targetKey()).isEqualTo("WINDOW:FRONT_RIGHT");
        assertThat(command.getTargets().get(1).state()).isEqualTo("FAILED");
        assertThat(command.getTargets().get(1).vehicleReasonCode()).isEqualTo(4003L);
        assertThat(command.getFields()).hasSize(1);
        assertThat(command.getFields().get(0).fieldCode()).isEqualTo("LOCK_STATE");
        assertThat(command.getFields().get(0).rawValue()).isEqualTo(1L);
        assertThat(command.getFields().get(0).quality()).isEqualTo("VALID");
        assertThat(command.getFields().get(0).collectedAt()).isEqualTo(NOW.minusSeconds(2));
        assertThat(command.getFields().get(0).sourceVersion()).isEqualTo(7L);
    }

    @Test
    @DisplayName("TC024-02 上行 VehicleStateReport：不关联操作，reported_at_ms 作为事实时刻")
    void parseUplinkStateReport() {
        VehicleStateReport payload = VehicleStateReport.newBuilder()
                .setReportedAtMs(NOW.toEpochMilli())
                .addFields(VehicleStateField.newBuilder()
                        .setFieldCode("LOCK_STATE")
                        .setValue(2)
                        .setQuality(VehicleFieldQuality.VEHICLE_FIELD_QUALITY_VALID)
                        .setCollectedAtMs(NOW.toEpochMilli()))
                .build();

        RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(
                uplink(payload, builder -> builder.setRequestId("")), VIN, NOW);

        assertThat(command.getPayloadType()).isEqualTo(RemoteUplinkCommand.PayloadType.VEHICLE_STATE_REPORT);
        assertThat(command.getOperationId()).isNull();
        assertThat(command.getOccurredAt()).isEqualTo(NOW);
        assertThat(command.getFields()).hasSize(1);
    }

    @Test
    @DisplayName("未知上行 payload_type → null（契约违背，不推进状态）")
    void unknownPayloadType() {
        byte[] bytes = uplinkRaw(RemoteEnvelopeCodec.PAYLOAD_REQUEST, RemoteOperationRequest.getDefaultInstance());

        assertThat(RemoteEnvelopeCodec.parseUplink(bytes, VIN, NOW)).isNull();
    }

    @Test
    @DisplayName("TC024-03 Key/vin 必须存在、逐字一致且为归一 VIN")
    void keyAndVinMustMatch() {
        byte[] bytes = uplink(ack());

        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(bytes, null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(bytes, "LSGJA52U1NH000002", NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(
                uplink(ack(), builder -> builder.setVin(VIN.toLowerCase())), VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("service/protocol_version 整串精确校验；非法即拒收")
    void serviceAndProtocolVersionAreStrict() {
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(
                uplink(ack(), builder -> builder.setService("vehicle.fota")), VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(
                uplink(ack(), builder -> builder.setProtocolVersion("rvo-v1-extra")), VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("关键 enum UNSPECIFIED/未知值 → fail-closed（不得归为默认业务值）")
    void unknownEnumsFailClosed() {
        RemoteOperationAck unspecified = RemoteOperationAck.newBuilder()
                .setOccurredAtMs(NOW.toEpochMilli())
                .build();
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(uplink(unspecified), VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);

        RemoteOperationResult unknownOutcome = RemoteOperationResult.newBuilder()
                .setOccurredAtMs(NOW.toEpochMilli())
                .build();
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(uplink(unknownOutcome), VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);

        VehicleStateField unspecifiedQuality = VehicleStateField.newBuilder()
                .setFieldCode("LOCK_STATE")
                .setCollectedAtMs(NOW.toEpochMilli())
                .build();
        VehicleStateReport report = VehicleStateReport.newBuilder()
                .setReportedAtMs(NOW.toEpochMilli())
                .addFields(unspecifiedQuality)
                .build();
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(uplink(report), VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("上行缺 occurred_at_ms → fail-closed（不得用当前时间兜底）")
    void missingOccurredAtFailsClosed() {
        RemoteOperationAck payload = RemoteOperationAck.newBuilder()
                .setAckStatus(RemoteOperationAckStatus.REMOTE_OPERATION_ACK_STATUS_ACCEPTED)
                .build();

        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(uplink(payload), VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("TC024-07 uint32 reason_code 用无符号 Long 保留（0xFFFFFFFF → 4294967295）")
    void uint32ReasonCodeIsUnsigned() {
        RemoteOperationAck payload = RemoteOperationAck.newBuilder()
                .setAckStatus(RemoteOperationAckStatus.REMOTE_OPERATION_ACK_STATUS_REJECTED)
                .setReasonCode(-1)
                .setOccurredAtMs(NOW.toEpochMilli())
                .build();

        RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(uplink(payload), VIN, NOW);

        assertThat(command.getVehicleReasonCode()).isEqualTo(4294967295L);
    }

    @Test
    @DisplayName("TC024-07 uint64 source_version 超出 Java 正 long 域 → 拒绝该字段（不静默转负值）")
    void uint64SourceVersionOverflowDropsField() {
        VehicleStateField overflow = VehicleStateField.newBuilder()
                .setFieldCode("LOCK_STATE")
                .setValue(1)
                .setQuality(VehicleFieldQuality.VEHICLE_FIELD_QUALITY_VALID)
                .setCollectedAtMs(NOW.toEpochMilli())
                .setSourceVersion(-1L)
                .build();
        VehicleStateReport payload = VehicleStateReport.newBuilder()
                .setReportedAtMs(NOW.toEpochMilli())
                .addFields(overflow)
                .build();

        RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(uplink(payload), VIN, NOW);

        assertThat(command.getFields()).isEmpty();
    }

    @Test
    @DisplayName("非法 bytes → IllegalArgumentException（不推进状态）")
    void invalidBytesAreRejected() {
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(new byte[]{0x01, 0x02}, VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(new byte[0], VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ delivery/wake 保持 JSON

    @Test
    @DisplayName("TC024-08 投递事实：trace 缺键容忍、WAKE_GATE 可省 original_message_id、retry_after_ms 可省")
    void parseDeliveryToleratesEx01Ex02() {
        String ex01Missing = "{\"original_message_id\":\"MSG-1\",\"correlation_id\":\"RMT-1\",\"vin\":\""
                + VIN + "\",\"stage\":\"DOWNLINK_RECEIVED\",\"outcome\":\"OUTCOME_ACCEPTED\","
                + "\"retryable\":false,\"occurred_at_ms\":1764576781120}";
        RemoteDeliveryFactCommand accepted = RemoteEnvelopeCodec.parseDelivery(ex01Missing, VIN);
        assertThat(accepted.gatewayTraceId()).isNull();
        assertThat(accepted.outcome()).isEqualTo(RemoteDeliveryFactCommand.Outcome.ACCEPTED);
        assertThat(accepted.occurredAt()).isEqualTo(Instant.ofEpochMilli(1764576781120L));

        String ex02 = "{\"correlation_id\":\"RMT-1\",\"vin\":\"" + VIN + "\",\"stage\":\"WAKE_GATE\","
                + "\"outcome\":\"OUTCOME_REJECTED\",\"reason\":\"WAKE_REJECTED\",\"retryable\":true,"
                + "\"retry_after_ms\":300000,\"occurred_at_ms\":1764576781120}";
        RemoteDeliveryFactCommand wakeGate = RemoteEnvelopeCodec.parseDelivery(ex02, VIN);
        assertThat(wakeGate.stage()).isEqualTo(RemoteDeliveryFactCommand.Stage.WAKE_GATE);
        assertThat(wakeGate.originalMessageId()).isNull();
        assertThat(wakeGate.reason()).isEqualTo("WAKE_REJECTED");
        assertThat(wakeGate.retryAfterMs()).isEqualTo(300000L);
    }

    @Test
    @DisplayName("TC024-08 唤醒事实：snake_case + epoch millis；detail_reason 不参与解析")
    void parseWakeFact() {
        String raw = "{\"wake_request_id\":\"WAKE-1\",\"operation_id\":\"RMT-1\",\"vin\":\"" + VIN + "\","
                + "\"accepted\":true,\"channel\":\"STUB\",\"reject_reason\":null,"
                + "\"detail_reason\":\"REDIS_UNAVAILABLE\",\"occurred_at_ms\":1764576781120}";

        RemoteEnvelopeCodec.WakeFact fact = RemoteEnvelopeCodec.parseWakeFact(raw);

        assertThat(fact.wakeRequestId()).isEqualTo("WAKE-1");
        assertThat(fact.operationId()).isEqualTo("RMT-1");
        assertThat(fact.accepted()).isTrue();
        assertThat(fact.channel()).isEqualTo("STUB");
        assertThat(fact.occurredAt()).isEqualTo(Instant.ofEpochMilli(1764576781120L));
    }

    @Test
    @DisplayName("TC024-08 唤醒请求：snake_case、reason 审计枚举、requested_at_ms 可选")
    void encodeWakeRequest() {
        String json = RemoteEnvelopeCodec.encodeWakeRequest("WAKE-1", "RMT-1", VIN, 45, 1764576781120L);
        assertThat(json).contains("\"wake_request_id\":\"WAKE-1\"")
                .contains("\"operation_id\":\"RMT-1\"")
                .contains("\"reason\":\"REMOTE_OPERATION\"")
                .contains("\"requested_at_ms\":1764576781120")
                .contains("\"timeout_seconds\":45");

        String withoutTime = RemoteEnvelopeCodec.encodeWakeRequest("WAKE-1", "RMT-1", VIN, 45, null);
        assertThat(withoutTime).doesNotContain("requested_at_ms");
    }

    @Test
    @DisplayName("摘录白名单：仅六键，parameters/targets/fields.value 一律丢弃")
    void excerptWhitelist() {
        Map<String, Object> filtered = RemoteEnvelopeCodec.excerpt(Map.of(
                "payload_type", "vehicle.rvo.v1.RemoteOperationResult",
                "outcome", "SUCCEEDED",
                "parameters", Map.of("mode", "LIGHT_ONLY"),
                "targets", List.of("WINDOW:FRONT_LEFT"),
                "value", 220));

        assertThat(filtered).containsOnlyKeys("payload_type", "outcome");
    }

    // ------------------------------------------------------------------ 辅助

    private RemoteOperationDispatchPort.DownlinkEnvelope downlinkEnvelope() {
        return downlinkEnvelope(MESSAGE_ID);
    }

    private RemoteOperationDispatchPort.DownlinkEnvelope downlinkEnvelopeWithNewMessageId() {
        return downlinkEnvelope(
                net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationIdGenerator.nextMessageId());
    }

    private RemoteOperationDispatchPort.DownlinkEnvelope downlinkEnvelope(String messageId) {
        RemoteOperationRequestPayload payload = new RemoteOperationRequestPayload(
                "STATE_REFRESH", List.of(),
                new RemoteOperationRequestPayload.Parameters(null, null, null, null, null),
                List.of("LOCK_STATE"), "cap-v1");
        return new RemoteOperationDispatchPort.DownlinkEnvelope(messageId, OPERATION_ID, "vehicle.rvo", "rvo-v1",
                "rmt:" + OPERATION_ID + ":1", 1764576781120L, NOW.toEpochMilli(), VIN,
                RemoteOperationDispatchPort.PayloadTypes.REMOTE_OPERATION_REQUEST, payload);
    }

    private RemoteOperationAck ack() {
        return RemoteOperationAck.newBuilder()
                .setAckStatus(RemoteOperationAckStatus.REMOTE_OPERATION_ACK_STATUS_ACCEPTED)
                .setOccurredAtMs(NOW.toEpochMilli())
                .build();
    }

    private byte[] uplink(Message payload) {
        return uplink(payload, builder -> {
        });
    }

    private byte[] uplink(Message payload, Consumer<Envelope.VehicleMessageEnvelope.Builder> customizer) {
        Envelope.VehicleMessageEnvelope.Builder builder = Envelope.VehicleMessageEnvelope.newBuilder()
                .setMessageId(MESSAGE_ID)
                .setRequestId(OPERATION_ID)
                .setTimestampMs(NOW.toEpochMilli())
                .setVin(VIN)
                .setMessageKind(Envelope.MessageKind.MESSAGE_KIND_EVENT)
                .setService("vehicle.rvo")
                .setProtocolVersion("rvo-v1")
                .setPayloadType(payload.getDescriptorForType().getFullName())
                .setPayload(payload.toByteString());
        customizer.accept(builder);
        return builder.build().toByteArray();
    }

    private byte[] uplinkRaw(String payloadType, Message payload) {
        return Envelope.VehicleMessageEnvelope.newBuilder()
                .setMessageId(MESSAGE_ID)
                .setRequestId(OPERATION_ID)
                .setTimestampMs(NOW.toEpochMilli())
                .setVin(VIN)
                .setMessageKind(Envelope.MessageKind.MESSAGE_KIND_EVENT)
                .setService("vehicle.rvo")
                .setProtocolVersion("rvo-v1")
                .setPayloadType(payloadType)
                .setPayload(payload.toByteString())
                .build()
                .toByteArray();
    }
}
