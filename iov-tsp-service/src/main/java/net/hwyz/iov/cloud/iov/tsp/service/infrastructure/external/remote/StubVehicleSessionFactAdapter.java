package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.external.remote;

import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.domain.port.VehicleSessionFactPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 会话事实桩适配器（IOV-TSP-DSN-CR-023 §6.1 / DQ-04）。
 * <p>
 * VAGW {@code GET /v1/vehicles/{vin}/status} 尚未在本仓库接入（Feign 客户端与 Topic 均待对方
 * 配套 CR 登记），本期<b>如实</b>返回 {@code UNKNOWN}：不伪造 online，也不臆断 offline；
 * 按设计「UNKNOWN → 不唤醒、尝试投递」继续，不阻塞受理。
 *
 * @author hwyz_leo
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "tsp.remote-operation.session-fact.adapter", havingValue = "STUB",
        matchIfMissing = true)
public class StubVehicleSessionFactAdapter implements VehicleSessionFactPort {

    @Override
    public SessionFact query(String vin) {
        log.debug("会话事实桩：VIN[{}] 返回 UNKNOWN（VAGW 状态接口未登记，DQ-04）", vin);
        return SessionFact.unknown();
    }
}
