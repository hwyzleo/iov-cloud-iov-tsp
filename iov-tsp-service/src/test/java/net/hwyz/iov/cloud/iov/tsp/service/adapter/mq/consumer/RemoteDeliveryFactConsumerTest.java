package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.consumer;

import net.hwyz.iov.cloud.iov.tsp.service.application.service.RemoteVehicleOperationAppService;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteDeliveryFactCommand;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 投递事实消费者 UTF-8 / Key=VIN 契约（IOV-TSP-DSN-CR-025 §7.2 / TC025-03）。
 * <p>
 * 非法报文只留痕丢弃，不推进业务态、不影响后续消息。
 *
 * @author hwyz_leo
 */
class RemoteDeliveryFactConsumerTest {

    private static final String TOPIC = "vagw.rvo.delivery";

    private static final String VIN = "LSVAB4187N2188888";

    private static final String VALID_JSON = """
            {"original_message_id":"msg-3001","vin":"%s","stage":"DOWNLINK_RECEIVED",\
            "outcome":"OUTCOME_ACCEPTED","retryable":false,"occurred_at_ms":1723600000000}"""
            .formatted(VIN);

    private RemoteVehicleOperationAppService appService;

    private RemoteDeliveryFactConsumer consumer;

    @BeforeEach
    void setUp() {
        TspRemoteOperationProperties properties = new TspRemoteOperationProperties();
        appService = mock(RemoteVehicleOperationAppService.class);
        consumer = new RemoteDeliveryFactConsumer(mock(KafkaProperties.class), properties, appService);
    }

    @Test
    @DisplayName("TC025-03 Key=VIN 且 value 为 UTF-8 JSON → 交给 AppService（字段解析正确）")
    void validRecordIsApplied() {
        consumer.handle(record(VIN.getBytes(StandardCharsets.UTF_8), VALID_JSON.getBytes(StandardCharsets.UTF_8)));

        ArgumentCaptor<RemoteDeliveryFactCommand> captor = ArgumentCaptor.forClass(RemoteDeliveryFactCommand.class);
        verify(appService).applyDeliveryFact(captor.capture());
        RemoteDeliveryFactCommand fact = captor.getValue();
        assertThat(fact.vin()).isEqualTo(VIN);
        assertThat(fact.stage()).isEqualTo(RemoteDeliveryFactCommand.Stage.DOWNLINK_RECEIVED);
        assertThat(fact.outcome()).isEqualTo(RemoteDeliveryFactCommand.Outcome.ACCEPTED);
    }

    @Test
    @DisplayName("TC025-03 Key 缺失/空 → 丢弃且不推进")
    void missingKeyIsDiscarded() {
        consumer.handle(record(null, VALID_JSON.getBytes(StandardCharsets.UTF_8)));
        consumer.handle(record(new byte[0], VALID_JSON.getBytes(StandardCharsets.UTF_8)));

        verify(appService, never()).applyDeliveryFact(any());
    }

    @Test
    @DisplayName("TC025-03 Key 与 body vin 不一致 → 丢弃且不推进")
    void mismatchedKeyIsDiscarded() {
        consumer.handle(record("LSVAB4187N2188889".getBytes(StandardCharsets.UTF_8),
                VALID_JSON.getBytes(StandardCharsets.UTF_8)));

        verify(appService, never()).applyDeliveryFact(any());
    }

    @Test
    @DisplayName("TC025-03 value 为空/非 UTF-8/非法 JSON → 丢弃且不推进")
    void invalidValueIsDiscarded() {
        consumer.handle(record(VIN.getBytes(StandardCharsets.UTF_8), null));
        consumer.handle(record(VIN.getBytes(StandardCharsets.UTF_8), new byte[0]));
        // 非法 UTF-8 序列：显式 UTF-8 解码后无法构成合法 JSON
        consumer.handle(record(VIN.getBytes(StandardCharsets.UTF_8), new byte[]{(byte) 0xC3, (byte) 0x28}));
        consumer.handle(record(VIN.getBytes(StandardCharsets.UTF_8), "not-json".getBytes(StandardCharsets.UTF_8)));

        verify(appService, never()).applyDeliveryFact(any());
    }

    @Test
    @DisplayName("TC025-03 业务处理异常不外抛，后续消息继续消费")
    void runtimeFailureDoesNotBreakSubscription() {
        doThrow(new IllegalStateException("db down")).when(appService).applyDeliveryFact(any());

        assertThatCode(() -> consumer.handle(record(VIN.getBytes(StandardCharsets.UTF_8),
                VALID_JSON.getBytes(StandardCharsets.UTF_8)))).doesNotThrowAnyException();
        verify(appService).applyDeliveryFact(any());
    }

    private static ConsumerRecord<byte[], byte[]> record(byte[] key, byte[] value) {
        return new ConsumerRecord<>(TOPIC, 0, 1L, key, value);
    }
}
