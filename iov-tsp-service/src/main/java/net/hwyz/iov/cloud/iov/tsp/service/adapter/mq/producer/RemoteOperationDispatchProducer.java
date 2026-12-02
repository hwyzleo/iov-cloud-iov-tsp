package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.producer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support.RemoteEnvelopeCodec;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.reactive.ReactiveKafkaProducerTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * 下行投递生产者（{@code tsp.rvo.downlink}，IOV-TSP-DSN-CR-023 §6.3 / §6.4）。
 * <p>
 * Key=VIN，Value=完整 {@code VehicleMessageEnvelope}（common Protobuf bytes，IOV-TSP-DSN-CR-024 §14.5）；VAGW 侧消费组
 * {@code edd-vagw-rvo-downlink} 手动 ACK。本生产者只表达「已交给 Kafka」，<b>不</b>据此认为已被网关接管——
 * 技术接管事实仍以 {@code vagw.rvo.delivery} 为准；发送失败如实返回未接管（后续按 dispatch-timeout 收敛为
 * {@code UNKNOWN → TIMED_OUT}，不伪造成功）。
 * <p>
 * 禁止：{@code tbox-vagw-cmd}（停用/遗留）、{@code iov.vagw.down.rvo}（禁用名，启动校验器会拒）。
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tsp.remote-operation.dispatch.adapter", havingValue = "KAFKA",
        matchIfMissing = true)
public class RemoteOperationDispatchProducer implements RemoteOperationDispatchPort {

    /**
     * RVO 专用 byte[] 生产者（ByteArraySerializer）；wake/其他 String producer 不受影响
     */
    private final ReactiveKafkaProducerTemplate<String, byte[]> bytesReactiveKafkaProducerTemplate;

    private final TspRemoteOperationProperties properties;

    @Override
    public DispatchResult dispatch(DownlinkEnvelope envelope) {
        String topic = properties.getDispatch().getTopic();
        byte[] envelopeBytes = RemoteEnvelopeCodec.encodeDownlink(envelope);
        try {
            bytesReactiveKafkaProducerTemplate.send(topic, envelope.vin(), envelopeBytes)
                    .block(Duration.ofMillis(properties.getDispatch().getSendTimeoutMs()));
            log.info("下行投递已发送: topic={}, messageId={}, requestId={}, payloadType={}",
                    topic, envelope.messageId(), envelope.requestId(), envelope.payloadType());
            return new DispatchResult(true, envelope.messageId(), null, null, Instant.now());
        } catch (RuntimeException e) {
            // 发送失败/超时：不伪造接管，交由 dispatch-timeout 收敛（结果未知）
            log.error("下行投递发送失败: topic={}, messageId={}, error={}", topic, envelope.messageId(),
                    e.getClass().getSimpleName());
            return DispatchResult.channelNotRegistered(envelope.messageId(), Instant.now());
        }
    }
}
