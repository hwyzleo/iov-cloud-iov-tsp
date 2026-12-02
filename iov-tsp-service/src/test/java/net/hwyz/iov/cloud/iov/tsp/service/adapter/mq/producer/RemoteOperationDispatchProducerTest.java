package net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.producer;

import net.hwyz.iov.cloud.iov.tsp.service.adapter.mq.support.RemoteEnvelopeCodec;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationRequestPayload;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.reactive.ReactiveKafkaProducerTemplate;
import reactor.core.publisher.Mono;
import vehicle.common.v1.Envelope;
import vehicle.rvo.v1.RemoteOperationRequest;
import vehicle.rvo.v1.RemoteOperationType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 下行投递生产者（{@code tsp.rvo.downlink}，IOV-TSP-DSN-CR-024 §14.4/§14.5）。
 *
 * @author hwyz_leo
 */
class RemoteOperationDispatchProducerTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private ReactiveKafkaProducerTemplate<String, byte[]> template;

    private RemoteOperationDispatchProducer producer;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        template = mock(ReactiveKafkaProducerTemplate.class);
        TspRemoteOperationProperties properties = new TspRemoteOperationProperties();
        producer = new RemoteOperationDispatchProducer(template, properties);
    }

    @Test
    @DisplayName("投递：Key=VIN、Value=Envelope Protobuf bytes；发送成功仅表示已交给 Kafka")
    void dispatchSendsEnvelopeBytesWithVinKey() throws Exception {
        when(template.send(eq("tsp.rvo.downlink"), eq(VIN), any(byte[].class)))
                .thenReturn(Mono.empty());

        RemoteOperationDispatchPort.DispatchResult result = producer.dispatch(envelope());

        assertThat(result.accepted()).isTrue();
        assertThat(result.messageId()).isEqualTo("MSG-1");
        assertThat(result.gatewayTraceId()).isNull();

        ArgumentCaptor<byte[]> captor = ArgumentCaptor.forClass(byte[].class);
        verify(template).send(eq("tsp.rvo.downlink"), eq(VIN), captor.capture());
        Envelope.VehicleMessageEnvelope sent = Envelope.VehicleMessageEnvelope.parseFrom(captor.getValue());
        assertThat(sent.getVin()).isEqualTo(VIN);
        assertThat(sent.getMessageId()).isEqualTo("MSG-1");
        assertThat(sent.getPayloadType()).isEqualTo(RemoteEnvelopeCodec.PAYLOAD_REQUEST);
        RemoteOperationRequest request = RemoteOperationRequest.parseFrom(sent.getPayload());
        assertThat(request.getOperationType()).isEqualTo(RemoteOperationType.REMOTE_OPERATION_TYPE_STATE_REFRESH);
        assertThat(request.getCapabilityVersion()).isEqualTo("cap-v1");
    }

    @Test
    @DisplayName("投递失败：如实返回未接管（交给 dispatch-timeout 收敛为结果未知，不伪造成功）")
    void dispatchFailureIsReported() {
        when(template.send(any(), any(), any(byte[].class)))
                .thenReturn(Mono.error(new IllegalStateException("kafka down")));

        RemoteOperationDispatchPort.DispatchResult result = producer.dispatch(envelope());

        assertThat(result.accepted()).isFalse();
        assertThat(result.reason()).isEqualTo("DISPATCH_CHANNEL_NOT_REGISTERED");
    }

    private RemoteOperationDispatchPort.DownlinkEnvelope envelope() {
        RemoteOperationRequestPayload payload = new RemoteOperationRequestPayload(
                "STATE_REFRESH", List.of(),
                new RemoteOperationRequestPayload.Parameters(null, null, null, null, null),
                List.of(), "cap-v1");
        return new RemoteOperationDispatchPort.DownlinkEnvelope("MSG-1", "RMT-1", "vehicle.rvo", "rvo-v1",
                "rmt:RMT-1:1", 1764576781120L, 1764576781000L, VIN,
                RemoteOperationDispatchPort.PayloadTypes.REMOTE_OPERATION_REQUEST, payload);
    }
}
