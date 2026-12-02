package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support;

import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RVO 报文编解码（IOV-TSP-DSN-CR-023 §6.2 / §6.3.1 / §6.4）。
 *
 * @author hwyz_leo
 */
class RemoteEnvelopeCodecTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private static final Instant NOW = Instant.parse("2026-12-01T02:00:00Z");

    @Test
    @DisplayName("下行 Envelope：元数据 snake_case、payload 保业务字段名、device_id 由 VAGW 填")
    void encodeDownlink() {
        RemoteOperationDispatchPort.DownlinkEnvelope envelope = new RemoteOperationDispatchPort.DownlinkEnvelope(
                "MSG01JQ8Z3K4M5N6P7Q8R9S0T1U", "RMT01JQ8Z3K4M5N6P7Q8R9S0T1U", "REQUEST", "vehicle.rvo", "rvo-v1",
                "rmt:RMT01JQ8Z3K4M5N6P7Q8R9S0T1U:1", 1764576781120L, VIN,
                RemoteOperationDispatchPort.PayloadTypes.REMOTE_OPERATION_REQUEST,
                Map.of("operationType", "STATE_REFRESH", "targets", List.of()));

        String json = RemoteEnvelopeCodec.encodeDownlink(envelope);

        assertThat(json).contains("\"message_id\":\"MSG01JQ8Z3K4M5N6P7Q8R9S0T1U\"")
                .contains("\"request_id\":\"RMT01JQ8Z3K4M5N6P7Q8R9S0T1U\"")
                .contains("\"message_kind\":\"REQUEST\"")
                .contains("\"protocol_version\":\"rvo-v1\"")
                .contains("\"expire_at_ms\":1764576781120")
                .contains("\"payload_type\":\"vehicle.rvo.v1.RemoteOperationRequest\"")
                .contains("\"operationType\":\"STATE_REFRESH\"")
                .contains("\"device_id\":null");
    }

    @Test
    @DisplayName("上行 Ack：operationId 取 request_id、VIN 取 Kafka Key、reasonCode/occurredAt 正确")
    void parseUplinkAck() {
        String raw = "{\"message_id\":\"MSG-1\",\"request_id\":\"RMT-1\",\"message_kind\":\"EVENT\","
                + "\"payload_type\":\"vehicle.rvo.v1.RemoteOperationAck\","
                + "\"payload\":{\"ackStatus\":\"ACCEPTED\",\"reasonCode\":null,"
                + "\"occurredAt\":\"2026-12-01T02:00:00Z\"}}";

        RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(raw, VIN, NOW.plusSeconds(1));

        assertThat(command.getPayloadType()).isEqualTo(RemoteUplinkCommand.PayloadType.REMOTE_OPERATION_ACK);
        assertThat(command.getMessageId()).isEqualTo("MSG-1");
        assertThat(command.getOperationId()).isEqualTo("RMT-1");
        assertThat(command.getVin()).isEqualTo(VIN);
        assertThat(command.getAckStatus()).isEqualTo(RemoteUplinkCommand.AckStatus.ACCEPTED);
        assertThat(command.getOccurredAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("上行 Result：逐目标 + 逐字段（内码原值保留，云端单点转换）")
    void parseUplinkResult() {
        String raw = "{\"message_id\":\"MSG-2\",\"request_id\":\"RMT-1\",\"payload_type\":"
                + "\"vehicle.rvo.v1.RemoteOperationResult\",\"payload\":{\"outcome\":\"PARTIAL\","
                + "\"reasonCode\":4003,\"occurredAt\":\"2026-12-01T02:00:00Z\","
                + "\"targets\":[{\"targetKey\":\"WINDOW:FRONT_LEFT\",\"state\":\"SUCCEEDED\",\"reasonCode\":0},"
                + "{\"targetKey\":\"WINDOW:FRONT_RIGHT\",\"state\":\"FAILED\",\"reasonCode\":4003}],"
                + "\"fields\":[{\"fieldCode\":\"LOCK_STATE\",\"value\":1,\"quality\":\"VALID\","
                + "\"collectedAt\":\"2026-12-01T01:59:58Z\"}]}}";

        RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(raw, VIN, NOW);

        assertThat(command.getOutcome()).isEqualTo("PARTIAL");
        assertThat(command.getVehicleReasonCode()).isEqualTo(4003);
        assertThat(command.getTargets()).hasSize(2);
        assertThat(command.getTargets().get(1).targetKey()).isEqualTo("WINDOW:FRONT_RIGHT");
        assertThat(command.getTargets().get(1).vehicleReasonCode()).isEqualTo(4003);
        assertThat(command.getFields()).hasSize(1);
        assertThat(command.getFields().get(0).fieldCode()).isEqualTo("LOCK_STATE");
        assertThat(command.getFields().get(0).rawValue()).isEqualTo(1);
        assertThat(command.getFields().get(0).collectedAt()).isEqualTo(NOW.minusSeconds(2));
    }

    @Test
    @DisplayName("上行 VehicleStateReport：不关联操作，reportedAt 作为事实时刻")
    void parseUplinkStateReport() {
        String raw = "{\"message_id\":\"MSG-3\",\"payload_type\":\"vehicle.rvo.v1.VehicleStateReport\","
                + "\"payload\":{\"reportedAt\":\"2026-12-01T02:00:00Z\",\"fields\":[{\"fieldCode\":\"LOCK_STATE\","
                + "\"value\":2,\"quality\":\"VALID\",\"collectedAt\":\"2026-12-01T02:00:00Z\"}]}}";

        RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(raw, VIN, NOW);

        assertThat(command.getPayloadType()).isEqualTo(RemoteUplinkCommand.PayloadType.VEHICLE_STATE_REPORT);
        assertThat(command.getOccurredAt()).isEqualTo(NOW);
        assertThat(command.getFields()).hasSize(1);
    }

    @Test
    @DisplayName("上行未知 payload_type → null（契约违背，不推进状态）")
    void unknownPayloadType() {
        String raw = "{\"message_id\":\"MSG-4\",\"payload_type\":\"vehicle.rvo.v1.Unknown\",\"payload\":{}}";

        assertThat(RemoteEnvelopeCodec.parseUplink(raw, VIN, NOW)).isNull();
    }

    @Test
    @DisplayName("上行缺 occurredAt → fail-closed（不得用当前时间兜底）")
    void missingOccurredAtFailsClosed() {
        String raw = "{\"message_id\":\"MSG-5\",\"request_id\":\"RMT-1\","
                + "\"payload_type\":\"vehicle.rvo.v1.RemoteOperationAck\","
                + "\"payload\":{\"ackStatus\":\"ACCEPTED\"}}";

        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseUplink(raw, VIN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("投递事实：EX-01 缺失容忍、EX-02 允许缺 original_message_id、retry_after_ms 可省")
    void parseDeliveryToleratesEx01Ex02() {
        String ex01Missing = "{\"original_message_id\":\"MSG-1\",\"correlation_id\":\"RMT-1\",\"vin\":\""
                + VIN + "\",\"stage\":\"DOWNLINK_RECEIVED\",\"outcome\":\"OUTCOME_ACCEPTED\","
                + "\"retryable\":false,\"occurred_at_ms\":1764576781120}";
        RemoteDeliveryFactCommand accepted = RemoteEnvelopeCodec.parseDelivery(ex01Missing);
        assertThat(accepted.gatewayTraceId()).isNull();
        assertThat(accepted.outcome()).isEqualTo(RemoteDeliveryFactCommand.Outcome.ACCEPTED);
        assertThat(accepted.occurredAt()).isEqualTo(Instant.ofEpochMilli(1764576781120L));

        String ex02 = "{\"correlation_id\":\"RMT-1\",\"vin\":\"" + VIN + "\",\"stage\":\"WAKE_GATE\","
                + "\"outcome\":\"OUTCOME_REJECTED\",\"reason\":\"WAKE_REJECTED\",\"retryable\":true,"
                + "\"retry_after_ms\":300000,\"occurred_at_ms\":1764576781120}";
        RemoteDeliveryFactCommand wakeGate = RemoteEnvelopeCodec.parseDelivery(ex02);
        assertThat(wakeGate.stage()).isEqualTo(RemoteDeliveryFactCommand.Stage.WAKE_GATE);
        assertThat(wakeGate.originalMessageId()).isNull();
        assertThat(wakeGate.reason()).isEqualTo("WAKE_REJECTED");
        assertThat(wakeGate.retryAfterMs()).isEqualTo(300000L);
    }

    @Test
    @DisplayName("唤醒事实：snake_case + epoch millis；detail_reason 不参与解析")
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
    @DisplayName("唤醒请求：snake_case、reason 审计枚举、requested_at_ms 可选")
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
}
