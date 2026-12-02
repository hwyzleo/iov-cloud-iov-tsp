package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.application.service.RemoteVehicleOperationAppService;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 远程操作超时结算任务（IOV-TSP-DSN-CR-023 §3.8 超时矩阵）。
 * <p>
 * 「有界扫描任务 + 查询时惰性兜底」双重保证结算：任务只处理非终态操作，
 * 单次批大小 {@code settle-scan-batch-size}；与查询惰性结算并发时以数据库条件更新为准
 * （乐观锁，多余写入不产生第二事实）。
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteOperationSettleJob {

    private final RemoteVehicleOperationAppService operationAppService;

    private final TspRemoteOperationProperties properties;

    /**
     * 周期结算
     */
    @Scheduled(fixedDelayString = "${tsp.remote-operation.operation.settle-scan-interval-ms:5000}")
    public void settle() {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            int settled = operationAppService.settleExpired(properties.getOperation().getSettleScanBatchSize());
            if (settled > 0) {
                log.info("远程操作超时结算完成: settled={}", settled);
            }
        } catch (RuntimeException e) {
            // 结算失败不抛出到调度器（下个周期重试），且绝不影响已受理事实
            log.error("远程操作超时结算异常: {}", e.getMessage(), e);
        }
    }
}
