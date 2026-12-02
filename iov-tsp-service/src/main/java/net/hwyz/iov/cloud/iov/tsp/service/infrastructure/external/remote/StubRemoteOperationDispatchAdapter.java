package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.external.remote;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.RemoteOperationDispatchPort;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 下行投递桩适配器（IOV-TSP-DSN-CR-023 §6.3 / §6.4 / DQ-04）。
 * <p>
 * {@code tsp.rvo.downlink} 属目标契约（Topic 待 VAGW 登记 + ACL），本期<b>不伪造技术接管事实</b>：
 * 只记录待投递 Envelope（message_id/request_id/payload_type，不含业务参数细节），
 * 返回 {@code accepted=false}，由应用层把 {@code dispatch.technicalStatus} 记为 {@code UNKNOWN}
 * 并在 dispatch-timeout 后按 {@code TIMED_OUT + TIMEOUT_NO_RESULT} 收敛（结果未知，不提升为成功）。
 * <p>
 * <b>禁止</b>回退到 {@code tbox-vagw-cmd}（停用/遗留、零消费者），也不得使用禁用名
 * {@code iov.vagw.down.rvo}（启动校验器会拒）。
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "tsp.remote-operation.dispatch.adapter", havingValue = "STUB")
public class StubRemoteOperationDispatchAdapter implements RemoteOperationDispatchPort {

    private final TspRemoteOperationProperties properties;

    @Override
    public DispatchResult dispatch(DownlinkEnvelope envelope) {
        log.info("下行投递桩：topic={}, key={}, messageId={}, requestId={}, payloadType={}, expireAtMs={}",
                properties.getDispatch().getTopic(), maskVin(envelope.vin()), envelope.messageId(),
                envelope.requestId(), envelope.payloadType(), envelope.expireAtMs());
        return DispatchResult.channelNotRegistered(envelope.messageId(), java.time.Instant.now());
    }

    private String maskVin(String vin) {
        if (vin == null || vin.length() <= 7) {
            return "***";
        }
        return vin.substring(0, 3) + "***" + vin.substring(vin.length() - 4);
    }
}
