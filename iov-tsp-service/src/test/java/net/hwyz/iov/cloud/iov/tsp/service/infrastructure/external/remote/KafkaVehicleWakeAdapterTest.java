package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.external.remote;

import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleWakePort;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.reactive.ReactiveKafkaProducerTemplate;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kafka 唤醒通道（{@code tsp.rvo.wake}，IOV-TSP-DSN-CR-023 §6.2）。
 *
 * @author hwyz_leo
 */
class KafkaVehicleWakeAdapterTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private ReactiveKafkaProducerTemplate<String, String> template;

    private KafkaVehicleWakeAdapter adapter;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        template = mock(ReactiveKafkaProducerTemplate.class);
        adapter = new KafkaVehicleWakeAdapter(template, new TspRemoteOperationProperties());
    }

    @Test
    @DisplayName("唤醒请求已发出：Key=VIN；成功仅表示交给 Kafka（受理结论只认 vagw.rvo.wake）")
    void requestWakePublished() {
        when(template.send(eq("tsp.rvo.wake"), eq(VIN), anyString())).thenReturn(Mono.empty());

        VehicleWakePort.WakeResult result = adapter.requestWake("RMT01JQ8Z3K4M5N6P7Q8R9S0T1U", VIN, 45);

        assertThat(result.accepted()).isTrue();
        assertThat(result.channel()).isEqualTo("KAFKA");
        assertThat(result.rejectReason()).isNull();
        verify(template).send(eq("tsp.rvo.wake"), eq(VIN), anyString());
    }

    @Test
    @DisplayName("唤醒请求发送失败：如实拒绝（WAKE_PUBLISH_FAILED），不进入等待")
    void requestWakePublishFailure() {
        when(template.send(anyString(), anyString(), anyString()))
                .thenReturn(Mono.error(new IllegalStateException("kafka down")));

        VehicleWakePort.WakeResult result = adapter.requestWake("RMT01JQ8Z3K4M5N6P7Q8R9S0T1U", VIN, 45);

        assertThat(result.accepted()).isFalse();
        assertThat(result.rejectReason()).isEqualTo("WAKE_PUBLISH_FAILED");
    }
}
