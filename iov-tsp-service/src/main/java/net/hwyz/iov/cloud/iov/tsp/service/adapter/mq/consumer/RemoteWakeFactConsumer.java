package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.consumer;

import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support.RemoteEnvelopeCodec;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.RemoteVehicleOperationAppService;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.kafka.core.reactive.ReactiveKafkaConsumerTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.kafka.receiver.ReceiverOptions;

import jakarta.annotation.PostConstruct;
import java.util.Collections;
import java.util.Map;

/**
 * 唤醒受理事实消费者（{@code vagw.rvo.wake}，IOV-TSP-DSN-CR-023 §6.2）。
 * <p>
 * 只采信 {@code accepted}/{@code reject_reason}：{@code accepted=true} <b>仅</b>表示通道受理，
 * 不得据此判定「已上线 / 会话已恢复 / 可执行」；会话恢复仍只由 {@code GET /vehicles/{vin}/status} 轮询观测。
 * {@code detail_reason} 仅供运维排障，消费侧不解析、不参与任何业务判定。
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tsp.remote-operation.result.ingress-enabled", havingValue = "true",
        matchIfMissing = true)
public class RemoteWakeFactConsumer {

    private final KafkaProperties kafkaProperties;

    private final TspRemoteOperationProperties properties;

    private final RemoteVehicleOperationAppService operationAppService;

    @Value("${spring.kafka.consumer.reactive-concurrency:3}")
    private Integer concurrency;

    /**
     * 订阅 {@code vagw.rvo.wake}
     */
    @PostConstruct
    public void consume() {
        String topic = properties.getWake().getFactTopic();
        Map<String, Object> consumerProperties = kafkaProperties.buildConsumerProperties();
        consumerProperties.put(ConsumerConfig.GROUP_ID_CONFIG, properties.getResult().getGroupId());
        ReceiverOptions<byte[], byte[]> options = ReceiverOptions.<byte[], byte[]>create(consumerProperties)
                .subscription(Collections.singleton(topic));
        log.info("开始监听唤醒受理事实: topic={}, groupId={}", topic, properties.getResult().getGroupId());
        new ReactiveKafkaConsumerTemplate<>(options)
                .receiveAutoAck()
                .flatMap(record -> {
                    handle(record);
                    return Mono.empty();
                }, Math.max(1, concurrency))
                .doOnError(throwable -> log.error("唤醒受理事实消费异常: topic={}", topic, throwable))
                .subscribe();
    }

    private void handle(ConsumerRecord<byte[], byte[]> record) {
        String raw = record.value() == null ? null : new String(record.value());
        if (StrUtil.isBlank(raw)) {
            log.warn("唤醒事实报文为空，丢弃: offset={}", record.offset());
            return;
        }
        try {
            RemoteEnvelopeCodec.WakeFact fact = RemoteEnvelopeCodec.parseWakeFact(raw);
            operationAppService.applyWakeFact(fact.wakeRequestId(), fact.operationId(), fact.accepted(),
                    fact.rejectReason(), fact.occurredAt());
        } catch (IllegalArgumentException e) {
            log.warn("唤醒事实报文非法，丢弃: offset={}, reason={}", record.offset(), e.getMessage());
        } catch (RuntimeException e) {
            log.error("唤醒事实处理失败（不影响后续消息）: offset={}", record.offset(), e);
        }
    }
}
