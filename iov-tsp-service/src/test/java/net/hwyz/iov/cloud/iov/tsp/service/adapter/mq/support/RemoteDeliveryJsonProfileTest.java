package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support;

import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code vagw.rvo.delivery} 严格 RVO JSON profile 消费校验（IOV-TSP-DSN-CR-025 §5 / TC025-01～03、06、07、09）。
 * <p>
 * 正负例全部来自 PAR-PROTO 同源 fixtures（来源与 hash 见
 * {@code src/test/resources/rvo-delivery-fixtures/PROVENANCE.md}），不另造第二套契约。
 *
 * @author hwyz_leo
 */
class RemoteDeliveryJsonProfileTest {

    /**
     * fixtures 根目录（同源 vendor，见 PROVENANCE.md）
     */
    private static final String ROOT = "rvo-delivery-fixtures/";

    /**
     * 官方 fixtures 使用的 VIN（同时作为 Kafka Key）
     */
    private static final String VIN = "LSVAB4187N2188888";

    private static final List<String> POSITIVES = List.of(
            "positive/downlink_received.json",
            "positive/downlink_received_trace.json",
            "positive/wake_gate_absent_id.json",
            "positive/wake_gate_rejected.json",
            "positive/wake_gate_trace_null.json",
            "positive/session_recovery_absent_id.json");

    private static final List<String> NEGATIVES = List.of(
            "negative/downlink_received_empty_id.json",
            "negative/downlink_received_missing_id.json",
            "negative/extra_key_delivery_status.json",
            "negative/missing_retryable.json",
            "negative/nested_technical_status.json",
            "negative/outcome_unspecified.json",
            "negative/payload_bytes.json",
            "negative/raw_envelope.json",
            "negative/retryable_string.json",
            "negative/stage_mqtt_published.json",
            "negative/stage_prefix_variant.json",
            "negative/tristate_reject_reason.json",
            "negative/vehicle_reason_code.json",
            "negative/wake_gate_empty_id.json");

    @Test
    @DisplayName("TC025-09 同源 fixtures 与 SHA256SUMS 逐文件一致（来源 commit/path 见 PROVENANCE.md）")
    void fixturesMatchPublishedDigests() throws Exception {
        String sums = text("SHA256SUMS");
        List<String> checked = new ArrayList<>();
        for (String line : sums.split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.trim().split("\\s+");
            assertThat(parts).as("SHA256SUMS 行格式: " + line).hasSize(2);
            assertThat(sha256(bytes(parts[1])))
                    .as("fixture 摘要不一致（禁止本地改动）: " + parts[1])
                    .isEqualTo(parts[0]);
            checked.add(parts[1]);
        }
        assertThat(checked).containsAll(POSITIVES).containsAll(NEGATIVES)
                .hasSize(POSITIVES.size() + NEGATIVES.size());
    }

    @Test
    @DisplayName("TC025-01 同源 6 个正例全部接受；三 stage、trace 缺键/null/任意串、REJECTED+reason 映射正确")
    void positivesAreAccepted() throws Exception {
        for (String fixture : POSITIVES) {
            RemoteDeliveryFactCommand fact = RemoteEnvelopeCodec.parseDelivery(text(fixture), VIN);
            assertThat(fact.vin()).as(fixture).isEqualTo(VIN);
            assertThat(fact.occurredAt()).as(fixture).isEqualTo(Instant.ofEpochMilli(1723600000000L));
        }

        RemoteDeliveryFactCommand downlink = parseFixture("positive/downlink_received.json");
        assertThat(downlink.stage()).isEqualTo(RemoteDeliveryFactCommand.Stage.DOWNLINK_RECEIVED);
        assertThat(downlink.outcome()).isEqualTo(RemoteDeliveryFactCommand.Outcome.ACCEPTED);
        assertThat(downlink.originalMessageId()).isEqualTo("msg-3001");
        assertThat(downlink.correlationId()).isNull();
        assertThat(downlink.reason()).isNull();
        assertThat(downlink.retryAfterMs()).isNull();
        assertThat(downlink.gatewayTraceId()).isNull();

        RemoteDeliveryFactCommand downlinkTrace = parseFixture("positive/downlink_received_trace.json");
        assertThat(downlinkTrace.correlationId()).isEqualTo("corr-4001");
        assertThat(downlinkTrace.reason()).isEmpty();
        assertThat(downlinkTrace.gatewayTraceId()).isEqualTo("tr-0001");

        RemoteDeliveryFactCommand wakeAbsent = parseFixture("positive/wake_gate_absent_id.json");
        assertThat(wakeAbsent.stage()).isEqualTo(RemoteDeliveryFactCommand.Stage.WAKE_GATE);
        assertThat(wakeAbsent.originalMessageId()).isNull();
        assertThat(wakeAbsent.gatewayTraceId()).isNull();

        RemoteDeliveryFactCommand wakeRejected = parseFixture("positive/wake_gate_rejected.json");
        assertThat(wakeRejected.outcome()).isEqualTo(RemoteDeliveryFactCommand.Outcome.REJECTED);
        assertThat(wakeRejected.reason()).isEqualTo("VEHICLE_OFFLINE");
        assertThat(wakeRejected.retryable()).isTrue();
        assertThat(wakeRejected.retryAfterMs()).isEqualTo(30000L);

        RemoteDeliveryFactCommand wakeTraceNull = parseFixture("positive/wake_gate_trace_null.json");
        assertThat(wakeTraceNull.outcome()).isEqualTo(RemoteDeliveryFactCommand.Outcome.UNKNOWN);
        assertThat(wakeTraceNull.reason()).isEqualTo("WAKE_RESULT_UNKNOWN");
        assertThat(wakeTraceNull.gatewayTraceId()).isNull();

        RemoteDeliveryFactCommand session = parseFixture("positive/session_recovery_absent_id.json");
        assertThat(session.stage()).isEqualTo(RemoteDeliveryFactCommand.Stage.SESSION_RECOVERY);
        assertThat(session.originalMessageId()).isNull();
        assertThat(session.gatewayTraceId()).isEqualTo("trace-not-registered-anywhere");
    }

    @Test
    @DisplayName("TC025-02/07 同源 14 个负例全部拒绝（未登记键/表外枚举/缺 retryable/嵌套技术态/payload/Envelope）")
    void negativesAreRejected() throws Exception {
        for (String fixture : NEGATIVES) {
            assertThatThrownBy(() -> RemoteEnvelopeCodec.parseDelivery(text(fixture), VIN))
                    .as(fixture)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("TC025-02 额外负例：null ID、裸 outcome、ISO/浮点时间、null 可选字段、REJECTED 无 reason")
    void extraNegativesAreRejected() {
        // original_message_id 只能省键，不得用 null 表达 absent
        reject("""
                {"original_message_id":null,"vin":"%s","stage":"DOWNLINK_RECEIVED","outcome":"OUTCOME_ACCEPTED",\
                "retryable":false,"occurred_at_ms":1723600000000}""".formatted(VIN));
        reject("""
                {"original_message_id":null,"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED",\
                "retryable":false,"occurred_at_ms":1723600000000}""".formatted(VIN));
        // outcome 必须为完整 OUTCOME_* 词表
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"ACCEPTED","retryable":false,\
                "occurred_at_ms":1723600000000}""".formatted(VIN));
        // occurred_at_ms 只接受 int64 epoch millis（不复用 wake 的 ISO/宽松解析）
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "occurred_at_ms":"2026-12-01T02:00:00Z"}""".formatted(VIN));
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "occurred_at_ms":1723600000000.5}""".formatted(VIN));
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "occurred_at_ms":0}""".formatted(VIN));
        // 可选字段类型：未设置须省键，不得用 null/字符串/对象表达
        reject("""
                {"correlation_id":null,"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED",\
                "retryable":false,"occurred_at_ms":1723600000000}""".formatted(VIN));
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "retry_after_ms":"30000","occurred_at_ms":1723600000000}""".formatted(VIN));
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED","retryable":null,\
                "occurred_at_ms":1723600000000}""".formatted(VIN));
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "reason":null,"occurred_at_ms":1723600000000}""".formatted(VIN));
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "gateway_trace_id":{"trace":"x"},"occurred_at_ms":1723600000000}""".formatted(VIN));
        // REJECTED 必须带非空 reason
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_REJECTED","retryable":true,\
                "occurred_at_ms":1723600000000}""".formatted(VIN));
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_REJECTED","reason":"  ","retryable":true,\
                "occurred_at_ms":1723600000000}""".formatted(VIN));
        // stage/outcome 缺失或 null
        reject("""
                {"vin":"%s","outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "occurred_at_ms":1723600000000}""".formatted(VIN));
        reject("""
                {"vin":"%s","stage":null,"outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "occurred_at_ms":1723600000000}""".formatted(VIN));
        // vin 缺失
        reject("""
                {"stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "occurred_at_ms":1723600000000}""");
        // 重复键 / 尾随内容 / 非对象根 / 非法 JSON / 空报文
        reject("""
                {"vin":"%1$s","vin":"%1$s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED",\
                "retryable":false,"occurred_at_ms":1723600000000}""".formatted(VIN));
        reject("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_ACCEPTED","retryable":false,\
                "occurred_at_ms":1723600000000} {}""".formatted(VIN));
        reject("[]");
        reject("not-json");
        reject("");
        reject(null);
    }

    @Test
    @DisplayName("TC025-03 Kafka Key=vin 逐字一致；Key 缺失/空白/不一致一律拒绝")
    void kafkaKeyMustEqualVin() throws Exception {
        String raw = text("positive/downlink_received.json");
        assertThat(RemoteEnvelopeCodec.parseDelivery(raw, VIN).vin()).isEqualTo(VIN);

        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseDelivery(raw, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseDelivery(raw, "  "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseDelivery(raw, "LSVAB4187N2188889"))
                .isInstanceOf(IllegalArgumentException.class);
        // 大小写不同即不一致（逐字比对，不做归一/兜底）
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseDelivery(raw, VIN.toLowerCase()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("TC025-06 gateway_trace_id 可缺键/可 null/任意字符串，不改变 outcome/reason/retryable/stage 判定")
    void gatewayTraceIdIsObservationalOnly() {
        RemoteDeliveryFactCommand withoutTrace = parse("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_UNKNOWN","reason":"WAKE_RESULT_UNKNOWN",\
                "retryable":true,"occurred_at_ms":1723600000000}""".formatted(VIN));
        RemoteDeliveryFactCommand nullTrace = parse("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_UNKNOWN","reason":"WAKE_RESULT_UNKNOWN",\
                "retryable":true,"occurred_at_ms":1723600000000,"gateway_trace_id":null}""".formatted(VIN));
        RemoteDeliveryFactCommand unknownTrace = parse("""
                {"vin":"%s","stage":"WAKE_GATE","outcome":"OUTCOME_UNKNOWN","reason":"WAKE_RESULT_UNKNOWN",\
                "retryable":true,"occurred_at_ms":1723600000000,"gateway_trace_id":"trace-not-registered"}"""
                .formatted(VIN));

        assertThat(withoutTrace.gatewayTraceId()).isNull();
        assertThat(nullTrace.gatewayTraceId()).isNull();
        assertThat(unknownTrace.gatewayTraceId()).isEqualTo("trace-not-registered");
        assertThat(nullTrace).usingRecursiveComparison()
                .ignoringFields("gatewayTraceId").isEqualTo(withoutTrace);
        assertThat(unknownTrace).usingRecursiveComparison()
                .ignoringFields("gatewayTraceId").isEqualTo(withoutTrace);
    }

    private static RemoteDeliveryFactCommand parse(String raw) {
        return RemoteEnvelopeCodec.parseDelivery(raw, VIN);
    }

    private static RemoteDeliveryFactCommand parseFixture(String fixture) throws IOException {
        return RemoteEnvelopeCodec.parseDelivery(text(fixture), VIN);
    }

    private static void reject(String raw) {
        assertThatThrownBy(() -> RemoteEnvelopeCodec.parseDelivery(raw, VIN))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static String text(String path) throws IOException {
        return new String(bytes(path), StandardCharsets.UTF_8);
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream in = RemoteDeliveryJsonProfileTest.class.getClassLoader().getResourceAsStream(ROOT + path)) {
            assertThat(in).as("fixture 缺失: " + path).isNotNull();
            return in.readAllBytes();
        }
    }

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }
}
