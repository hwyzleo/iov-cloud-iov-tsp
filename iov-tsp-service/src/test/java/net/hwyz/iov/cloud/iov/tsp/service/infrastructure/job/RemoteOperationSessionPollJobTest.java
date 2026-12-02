package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.job;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.RemoteVehicleOperationAppService;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperation;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleSessionFactPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationRepository;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 唤醒等待期会话恢复轮询（IOV-TSP-DSN-CR-023 §6.1/§7.2，v0.10）。
 *
 * @author hwyz_leo
 */
class RemoteOperationSessionPollJobTest {

    private static final Instant NOW = Instant.parse("2026-12-01T02:00:00Z");

    private RemoteOperationRepository operationRepository;

    private VehicleSessionFactPort sessionFactPort;

    private RemoteVehicleOperationAppService appService;

    private TspRemoteOperationProperties properties;

    private RemoteOperationSessionPollJob job;

    @BeforeEach
    void setUp() {
        operationRepository = mock(RemoteOperationRepository.class);
        sessionFactPort = mock(VehicleSessionFactPort.class);
        appService = mock(RemoteVehicleOperationAppService.class);
        properties = new TspRemoteOperationProperties();
        properties.getWake().setEnabled(true);
        job = new RemoteOperationSessionPollJob(operationRepository, sessionFactPort, appService, properties);
    }

    @Test
    @DisplayName("WAITING_CONNECTION 且会话在线 → 触发会话恢复观测（随后由应用层复核并投递）")
    void pollsWaitingConnectionAndObservesRestore() {
        when(operationRepository.findByState(eq(RemoteOperationState.WAITING_CONNECTION), anyInt()))
                .thenReturn(List.of(waiting()));
        when(sessionFactPort.query(anyString()))
                .thenReturn(new VehicleSessionFactPort.SessionFact(VehicleSessionFactPort.State.ONLINE, NOW));

        job.poll();

        verify(appService).observeSessionRestored("RMT-1");
    }

    @Test
    @DisplayName("会话 UNKNOWN（依赖故障/非法响应）→ 不当作在线，不触发恢复")
    void unknownSessionDoesNotRestore() {
        when(operationRepository.findByState(eq(RemoteOperationState.WAITING_CONNECTION), anyInt()))
                .thenReturn(List.of(waiting()));
        when(sessionFactPort.query(anyString())).thenReturn(VehicleSessionFactPort.SessionFact.unknown());

        job.poll();

        verify(appService, never()).observeSessionRestored(anyString());
    }

    @Test
    @DisplayName("唤醒通道关闭（wake.enabled=false）→ 不轮询、不查 VAGW")
    void wakeDisabledSkipsPolling() {
        properties.getWake().setEnabled(false);

        job.poll();

        verify(operationRepository, never()).findByState(any(), anyInt());
        verify(sessionFactPort, never()).query(anyString());
    }

    @Test
    @DisplayName("轮询异常不外抛（下个周期重试，不影响已受理事实）")
    void pollingFailureIsSwallowed() {
        when(operationRepository.findByState(any(), anyInt())).thenThrow(new IllegalStateException("db down"));

        job.poll();

        verify(appService, never()).observeSessionRestored(anyString());
    }

    private RemoteOperation waiting() {
        return RemoteOperation.builder()
                .id(1L).operationId("RMT-1").accountId("account-1").vin("LSGJA52U1NH000001")
                .operationType("STATE_REFRESH").state(RemoteOperationState.WAITING_CONNECTION)
                .acceptedAt(NOW.minusSeconds(5)).expiresAt(NOW.plusSeconds(175))
                .stateChangedAt(NOW.minusSeconds(5)).rowVersion(1)
                .build();
    }
}
