package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.consumer;

import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support.RemoteEnvelopeCodec;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.RemoteVehicleOperationAppService;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand;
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
 * 技术投递事实消费者（{@code vagw.rvo.delivery}，IOV-TSP-DSN-CR-023 §6.3.1 / §6.3.2）。
 * <p>
 * 宽容契约（<b>不得</b>因下列情况报错/拒收/记 9001）：
 * <ul>
 *   <li><b>EX-01</b>：{@code gateway_trace_id} 缺失 / null / 未知取值；</li>
 *   <li><b>EX-02</b>：{@code stage ∈ {WAKE_GATE, SESSION_RECOVERY}} 时 {@code original_message_id} 可缺失/null，
 *       该分支只落事件账本（{@code applied=0}），不推进业务态；</li>
 *   <li>该事实只表达网关技术接管/拒绝/离线/未知，<b>不</b>推进为 ACK、成功或已上线。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tsp.remote-operation.result.ingress-enabled", havingValue = "true",
        matchIfMissing = true)
public class RemoteDeliveryFactConsumer {

    private final KafkaProperties kafkaProperties;

    private final TspRemoteOperationProperties properties;

    private final RemoteVehicleOperationAppService operationAppService;

    @Value("${spring.kafka.consumer.reactive-concurrency:3}")
    private Integer concurrency;

    /**
     * 订阅 {@code vagw.rvo.delivery}
     */
    @PostConstruct
    public void consume() {
        String topic = properties.getResult().getDeliveryTopic();
        Map<String, Object> consumerProperties = kafkaProperties.buildConsumerProperties();
        consumerProperties.put(ConsumerConfig.GROUP_ID_CONFIG, properties.getResult().getGroupId());
        ReceiverOptions<byte[], byte[]> options = ReceiverOptions.<byte[], byte[]>create(consumerProperties)
                .subscription(Collections.singleton(topic));
        log.info("开始监听技术投递事实: topic={}, groupId={}", topic, properties.getResult().getGroupId());
        new ReactiveKafkaConsumerTemplate<>(options)
                .receiveAutoAck()
                .flatMap(record -> {
                    handle(record);
                    return Mono.empty();
                }, Math.max(1, concurrency))
                .doOnError(throwable -> log.error("技术投递事实消费异常: topic={}", topic, throwable))
                .subscribe();
    }

    private void handle(ConsumerRecord<byte[], byte[]> record) {
        String raw = record.value() == null ? null : new String(record.value());
        if (StrUtil.isBlank(raw)) {
            log.warn("投递事实报文为空，丢弃: offset={}", record.offset());
            return;
        }
        try {
            RemoteDeliveryFactCommand fact = RemoteEnvelopeCodec.parseDelivery(raw);
            operationAppService.applyDeliveryFact(fact);
        } catch (IllegalArgumentException e) {
            // EX-01/EX-02 容忍已在解析与状态机内实现；到这里的只有真正的契约错误
            log.warn("投递事实报文非法，丢弃: offset={}, reason={}", record.offset(), e.getMessage());
        } catch (RuntimeException e) {
            log.error("投递事实处理失败（不影响后续消息）: offset={}", record.offset(), e);
        }
    }
}
