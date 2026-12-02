package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.RemoteVehicleOperationAppService;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperation;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleSessionFactPort;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationRepository;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 唤醒等待期会话恢复轮询（IOV-TSP-DSN-CR-023 §6.1 / §7.2，v0.10 落实）。
 * <p>
 * 只处理 {@code WAITING_CONNECTION}：按 {@code session-fact.poll-interval}（默认 3s）轮询
 * {@code GET {vagw}/v1/vehicles/{vin}/status}，观测到可信在线即回到 {@code CREATED} 并立即投递
 * （复核 {@code expires_at} 由状态机负责，已过期 → {@code FAILED/OPERATION_EXPIRED_BEFORE_DISPATCH}）。
 * <p>
 * 边界：
 * <ul>
 *   <li>只读 VAGW 状态接口，不产生第二条业务事实、不写操作账本以外的通道；</li>
 *   <li>{@code UNKNOWN}（依赖故障/非法响应）不当作在线，继续等待，到 {@code wake-wait-timeout} 由结算任务收敛；</li>
 *   <li>单批有界（复用结算批大小），轮询异常不外抛到调度器。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteOperationSessionPollJob {

    private final RemoteOperationRepository operationRepository;

    private final VehicleSessionFactPort sessionFactPort;

    private final RemoteVehicleOperationAppService operationAppService;

    private final TspRemoteOperationProperties properties;

    /**
     * 周期轮询会话恢复
     */
    @Scheduled(fixedDelayString = "${tsp.remote-operation.session-fact.poll-interval-ms:3000}")
    public void poll() {
        if (!properties.isEnabled() || !properties.getWake().isEnabled()) {
            return;
        }
        try {
            List<RemoteOperation> waiting = operationRepository.findByState(
                    RemoteOperationState.WAITING_CONNECTION,
                    properties.getOperation().getSettleScanBatchSize());
            for (RemoteOperation operation : waiting) {
                VehicleSessionFactPort.SessionFact fact = sessionFactPort.query(operation.getVin());
                if (fact.state() == VehicleSessionFactPort.State.ONLINE) {
                    operationAppService.observeSessionRestored(operation.getOperationId());
                }
            }
        } catch (RuntimeException e) {
            // 轮询失败不抛出到调度器（下个周期重试），绝不影响已受理事实
            log.error("会话恢复轮询异常: {}", e.getMessage(), e);
        }
    }
}
