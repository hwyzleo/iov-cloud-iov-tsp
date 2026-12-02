package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.external.remote;

import net.hwyz.iov.cloud.iov.tsp.api.external.VagwVehicleSessionClient;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleSessionFactPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * VAGW 会话事实适配（IOV-TSP-DSN-CR-023 §6.1 J1-a）。
 *
 * @author hwyz_leo
 */
class VagwVehicleSessionFactAdapterTest {

    private static final String VIN = "LSGJA52U1NH000001";

    private VagwVehicleSessionClient client;

    private VagwVehicleSessionFactAdapter adapter;

    @BeforeEach
    void setUp() {
        client = mock(VagwVehicleSessionClient.class);
        adapter = new VagwVehicleSessionFactAdapter(client);
    }

    @Test
    @DisplayName("online=true（snake_case）→ ONLINE + lastOnlineAt")
    void onlineSnakeCase() {
        Map<String, Object> body = new HashMap<>();
        body.put("online", true);
        body.put("last_online_at", "2026-12-01T02:00:00Z");
        body.put("last_offline_at", null);
        when(client.status(VIN)).thenReturn(body);

        VehicleSessionFactPort.SessionFact fact = adapter.query(VIN);

        assertThat(fact.state()).isEqualTo(VehicleSessionFactPort.State.ONLINE);
        assertThat(fact.lastOnlineAt()).isEqualTo(Instant.parse("2026-12-01T02:00:00Z"));
    }

    @Test
    @DisplayName("online=false（camelCase + epoch millis）→ OFFLINE（wire 命名待联调核验，宽容解析）")
    void offlineCamelCase() {
        Map<String, Object> body = new HashMap<>();
        body.put("online", false);
        body.put("lastOnlineAt", 1764576781120L);
        when(client.status(VIN)).thenReturn(body);

        VehicleSessionFactPort.SessionFact fact = adapter.query(VIN);

        assertThat(fact.state()).isEqualTo(VehicleSessionFactPort.State.OFFLINE);
        assertThat(fact.lastOnlineAt()).isEqualTo(Instant.ofEpochMilli(1764576781120L));
    }

    @Test
    @DisplayName("online 缺失 / 非法 → UNKNOWN（不当作在线，也不当作离线）")
    void unknownWhenOnlineMissingOrInvalid() {
        when(client.status(VIN)).thenReturn(Map.of());
        assertThat(adapter.query(VIN).state()).isEqualTo(VehicleSessionFactPort.State.UNKNOWN);

        when(client.status(VIN)).thenReturn(Map.of("online", "maybe"));
        assertThat(adapter.query(VIN).state()).isEqualTo(VehicleSessionFactPort.State.UNKNOWN);

        when(client.status(VIN)).thenReturn(null);
        assertThat(adapter.query(VIN).state()).isEqualTo(VehicleSessionFactPort.State.UNKNOWN);
    }

    @Test
    @DisplayName("调用异常/降级 → UNKNOWN（此时按「不唤醒、尝试投递」处理）")
    void unknownOnFailure() {
        when(client.status(VIN)).thenThrow(new IllegalStateException("timeout"));

        assertThat(adapter.query(VIN).state()).isEqualTo(VehicleSessionFactPort.State.UNKNOWN);
    }

    @Test
    @DisplayName("时间字段非法只置 null，不影响在线判定")
    void invalidTimestampDoesNotBreakState() {
        Map<String, Object> body = new HashMap<>();
        body.put("online", true);
        body.put("last_online_at", "not-a-time");
        when(client.status(VIN)).thenReturn(body);

        VehicleSessionFactPort.SessionFact fact = adapter.query(VIN);

        assertThat(fact.state()).isEqualTo(VehicleSessionFactPort.State.ONLINE);
        assertThat(fact.lastOnlineAt()).isNull();
    }
}
