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
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

/**
 * 技术投递事实消费者（{@code vagw.rvo.delivery}，IOV-TSP-DSN-CR-025 §7.2）。
 * <p>
 * 契约（严格 RVO JSON profile，不得双读/自动探测）：
 * <ul>
 *   <li>Kafka Key 与 value 均按 UTF-8 显式解码；Key 必须存在且与 body {@code vin} 逐字一致；</li>
 *   <li>键集合/类型/stage 条件 presence/outcome 词表由 {@link RemoteEnvelopeCodec#parseDelivery} 全量校验；</li>
 *   <li>非法报文仅留痕丢弃，<b>不</b>推进任何业务态；该事实只表达网关技术接管/拒绝/离线/未知。</li>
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

    /**
     * 处理单条投递事实（包内可见以便契约测试）
     *
     * @param record Kafka 记录（Key=VIN，value=UTF-8 JSON）
     */
    void handle(ConsumerRecord<byte[], byte[]> record) {
        String keyVin = record.key() == null ? null : new String(record.key(), StandardCharsets.UTF_8);
        String raw = record.value() == null ? null : new String(record.value(), StandardCharsets.UTF_8);
        if (StrUtil.isBlank(raw)) {
            log.warn("投递事实报文为空，丢弃: offset={}", record.offset());
            return;
        }
        if (StrUtil.isBlank(keyVin)) {
            log.warn("投递事实缺少 Kafka Key(VIN)，丢弃: offset={}", record.offset());
            return;
        }
        try {
            RemoteDeliveryFactCommand fact = RemoteEnvelopeCodec.parseDelivery(raw, keyVin);
            operationAppService.applyDeliveryFact(fact);
        } catch (IllegalArgumentException e) {
            // 非法报文（JSON/键集合/类型/presence/Key=vin）一律 fail-closed：留痕丢弃，不推进状态
            log.warn("投递事实报文非法，丢弃: offset={}, reason={}", record.offset(), e.getMessage());
        } catch (RuntimeException e) {
            log.error("投递事实处理失败（不影响后续消息）: offset={}", record.offset(), e);
        }
    }
}
