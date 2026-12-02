package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.external.remote;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support.RemoteEnvelopeCodec;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleWakePort;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.reactive.ReactiveKafkaProducerTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Kafka 唤醒通道（{@code tsp.rvo.wake}，IOV-TSP-DSN-CR-023 §6.2）。
 * <p>
 * 请求报文：snake_case + epoch millis（{@code wake_request_id}/{@code operation_id}/{@code vin}/
 * {@code reason}/{@code requested_at_ms}/{@code timeout_seconds}），≤2KB；Key=VIN。
 * <p>
 * <b>边界</b>：本适配器的成功只表示「请求已交给 Kafka」，<b>不</b>表示通道受理——受理结论只能来自
 * {@code vagw.rvo.wake} 事实；会话恢复仍只认 {@code GET /v1/vehicles/{vin}/status} 轮询。
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tsp.remote-operation.wake.adapter", havingValue = "KAFKA",
        matchIfMissing = true)
public class KafkaVehicleWakeAdapter implements VehicleWakePort {

    private final ReactiveKafkaProducerTemplate<String, String> stringReactiveKafkaProducerTemplate;

    private final TspRemoteOperationProperties properties;

    @Override
    public WakeResult requestWake(String operationId, String vin, int timeoutSeconds) {
        TspRemoteOperationProperties.Wake wake = properties.getWake();
        String wakeRequestId = toWakeRequestId(operationId);
        String json = RemoteEnvelopeCodec.encodeWakeRequest(wakeRequestId, operationId, vin, timeoutSeconds,
                Instant.now().toEpochMilli());
        try {
            stringReactiveKafkaProducerTemplate.send(wake.getRequestTopic(), vin, json)
                    .block(Duration.ofMillis(properties.getDispatch().getSendTimeoutMs()));
            log.info("唤醒请求已发送: topic={}, wakeRequestId={}", wake.getRequestTopic(), wakeRequestId);
            return new WakeResult(true, "KAFKA", null);
        } catch (RuntimeException e) {
            log.error("唤醒请求发送失败: topic={}, wakeRequestId={}, error={}", wake.getRequestTopic(),
                    wakeRequestId, e.getClass().getSimpleName());
            return new WakeResult(false, "KAFKA", "WAKE_PUBLISH_FAILED");
        }
    }

    /**
     * 唤醒幂等键（{@code WAKE} + 操作 ULID 主体，与 {@code RMT} 前缀同源）
     *
     * @param operationId 操作 ID
     * @return 唤醒请求 ID
     */
    private String toWakeRequestId(String operationId) {
        if (operationId == null || operationId.length() <= 3) {
            return "WAKE" + operationId;
        }
        return "WAKE" + operationId.substring(3);
    }
}
