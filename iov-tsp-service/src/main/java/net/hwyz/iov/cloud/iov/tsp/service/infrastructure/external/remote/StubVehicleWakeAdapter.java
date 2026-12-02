package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.external.remote;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleWakePort;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 唤醒桩适配器（IOV-TSP-DSN-CR-023 §6.2 / D023-02）。
 * <p>
 * 默认 {@code wake.enabled=false}：不生产 {@code tsp.rvo.wake}，直接返回
 * {@code reject_reason=CHANNEL_NOT_CONFIGURED}，由状态机判 {@code FAILED + WAKE_NOT_SUPPORTED}
 * 且 {@code not_dispatched=1}——状态与真实能力一致，不假装进入 WAITING_CONNECTION。
 * 置 {@code wake.enabled=true} 但通道仍未就绪（VAGW 配套 CR 未登记）时同样如实拒绝。
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "tsp.remote-operation.wake.adapter", havingValue = "STUB",
        matchIfMissing = true)
@RequiredArgsConstructor
public class StubVehicleWakeAdapter implements VehicleWakePort {

    private final TspRemoteOperationProperties properties;

    @Override
    public WakeResult requestWake(String operationId, String vin, int timeoutSeconds) {
        log.info("唤醒桩：operationId={}, vin={}, enabled={}, adapter={} → CHANNEL_NOT_CONFIGURED",
                operationId, maskVin(vin), properties.getWake().isEnabled(), properties.getWake().getAdapter());
        return WakeResult.channelNotConfigured();
    }

    private String maskVin(String vin) {
        if (vin == null || vin.length() <= 7) {
            return "***";
        }
        return vin.substring(0, 3) + "***" + vin.substring(vin.length() - 4);
    }
}
