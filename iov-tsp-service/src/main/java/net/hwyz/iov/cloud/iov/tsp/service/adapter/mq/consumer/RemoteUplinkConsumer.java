package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.consumer;

import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support.RemoteEnvelopeCodec;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.RemoteVehicleOperationAppService;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteUplinkCommand;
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
import java.time.Instant;
import java.util.Collections;
import java.util.Map;

/**
 * 车端上行单流消费者（{@code vagw.rvo.uplink}，IOV-TSP-DSN-CR-023 §6.3 / §6.4）。
 * <p>
 * 契约要点：
 * <ul>
 *   <li>Key=VIN；Value=原始 {@code VehicleMessageEnvelope} Protobuf bytes（不转换编码），<b>不拆流</b>，按 {@code payload_type} 分派；</li>
 *   <li>上行 {@code message_kind=EVENT}，<b>不按 kind 拒收</b>；无对应 payload_type 的 EVENT → 记契约违背、不推进状态；</li>
 *   <li>幂等由应用层按 {@code (operation_id, source, source_ref=message_id)} 保证，重复投递不改写状态；</li>
 *   <li>单条失败只告警，不阻塞后续消息（消费位点按自动 ACK 提交）。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tsp.remote-operation.result.ingress-enabled", havingValue = "true",
        matchIfMissing = true)
public class RemoteUplinkConsumer {

    private final KafkaProperties kafkaProperties;

    private final TspRemoteOperationProperties properties;

    private final RemoteVehicleOperationAppService operationAppService;

    @Value("${spring.kafka.consumer.reactive-concurrency:3}")
    private Integer concurrency;

    /**
     * 订阅 {@code vagw.rvo.uplink}
     */
    @PostConstruct
    public void consume() {
        String topic = properties.getResult().getUplinkTopic();
        Map<String, Object> consumerProperties = kafkaProperties.buildConsumerProperties();
        consumerProperties.put(ConsumerConfig.GROUP_ID_CONFIG, properties.getResult().getGroupId());
        ReceiverOptions<byte[], byte[]> options = ReceiverOptions.<byte[], byte[]>create(consumerProperties)
                .subscription(Collections.singleton(topic));
        log.info("开始监听车端上行单流: topic={}, groupId={}", topic, properties.getResult().getGroupId());
        new ReactiveKafkaConsumerTemplate<>(options)
                .receiveAutoAck()
                .flatMap(record -> {
                    handle(record);
                    return Mono.empty();
                }, Math.max(1, concurrency))
                .doOnError(throwable -> log.error("车端上行单流消费异常: topic={}", topic, throwable))
                .subscribe();
    }

    private void handle(ConsumerRecord<byte[], byte[]> record) {
        String vin = record.key() == null ? null : new String(record.key(), StandardCharsets.UTF_8);
        byte[] raw = record.value();
        if (StrUtil.isBlank(vin) || raw == null || raw.length == 0) {
            log.warn("车端上行消息缺少 Key(VIN) 或报文，丢弃: offset={}", record.offset());
            return;
        }
        try {
            RemoteUplinkCommand command = RemoteEnvelopeCodec.parseUplink(raw, vin, Instant.now());
            if (command == null) {
                // 无对应 payload_type 的 EVENT = 契约违背（不推进任何状态）
                log.warn("车端上行 payload_type 未知，按契约违背丢弃: vin={}, bytes={}", maskVin(vin), raw.length);
                return;
            }
            operationAppService.applyUplink(command);
        } catch (IllegalArgumentException e) {
            log.warn("车端上行报文非法，丢弃: vin={}, reason={}", maskVin(vin), e.getMessage());
        } catch (RuntimeException e) {
            log.error("车端上行处理失败（不影响后续消息）: vin={}", maskVin(vin), e);
        }
    }

    private String maskVin(String vin) {
        if (vin == null || vin.length() <= 7) {
            return "***";
        }
        return vin.substring(0, 3) + "***" + vin.substring(vin.length() - 4);
    }
}
