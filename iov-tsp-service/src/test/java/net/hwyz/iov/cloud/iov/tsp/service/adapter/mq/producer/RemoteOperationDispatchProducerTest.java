package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.producer;

import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.reactive.ReactiveKafkaProducerTemplate;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 下行投递生产者（{@code tsp.rvo.downlink}，IOV-TSP-DSN-CR-023 §6.3）。
 *
 * @author hwyz_leo
 */
class RemoteOperationDispatchProducerTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private ReactiveKafkaProducerTemplate<String, String> template;

    private RemoteOperationDispatchProducer producer;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        template = mock(ReactiveKafkaProducerTemplate.class);
        TspRemoteOperationProperties properties = new TspRemoteOperationProperties();
        producer = new RemoteOperationDispatchProducer(template, properties);
    }

    @Test
    @DisplayName("投递：Key=VIN、Value=Envelope JSON；发送成功仅表示已交给 Kafka（不等同网关接管）")
    void dispatchSendsEnvelopeWithVinKey() {
        when(template.send(eq("tsp.rvo.downlink"), eq(VIN), anyString())).thenReturn(Mono.empty());

        RemoteOperationDispatchPort.DispatchResult result = producer.dispatch(envelope());

        assertThat(result.accepted()).isTrue();
        assertThat(result.messageId()).isEqualTo("MSG-1");
        assertThat(result.gatewayTraceId()).isNull();
        verify(template).send(eq("tsp.rvo.downlink"), eq(VIN), anyString());
    }

    @Test
    @DisplayName("投递失败：如实返回未接管（交给 dispatch-timeout 收敛为结果未知，不伪造成功）")
    void dispatchFailureIsReported() {
        when(template.send(anyString(), anyString(), anyString()))
                .thenReturn(Mono.error(new IllegalStateException("kafka down")));

        RemoteOperationDispatchPort.DispatchResult result = producer.dispatch(envelope());

        assertThat(result.accepted()).isFalse();
        assertThat(result.reason()).isEqualTo("DISPATCH_CHANNEL_NOT_REGISTERED");
    }

    private RemoteOperationDispatchPort.DownlinkEnvelope envelope() {
        return new RemoteOperationDispatchPort.DownlinkEnvelope("MSG-1", "RMT-1", "REQUEST", "vehicle.rvo",
                "rvo-v1", "rmt:RMT-1:1", 1764576781120L, VIN,
                RemoteOperationDispatchPort.PayloadTypes.REMOTE_OPERATION_REQUEST,
                Map.of("operationType", "STATE_REFRESH", "targets", List.of()));
    }
}
