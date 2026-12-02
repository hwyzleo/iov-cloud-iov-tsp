package net.hwyz.iov.cloud.iov.tsp.api.external.fallback;

import net.hwyz.iov.cloud.iov.tsp.api.external.VagwVehicleSessionClient;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/**
 * VAGW 会话事实查询面降级（IOV-TSP-DSN-CR-023 §6.1）。
 * <p>
 * 失败必须显式失败：由适配器转为 {@code UNKNOWN}（不当作 online/offline），
 * 此时按「不唤醒、尝试投递」处理并记 {@code dispatch.technicalStatus=UNKNOWN}，绝不伪造在线。
 *
 * @author hwyz_leo
 */
@Component
public class VagwVehicleSessionClientFallbackFactory implements FallbackFactory<VagwVehicleSessionClient> {

    @Override
    public VagwVehicleSessionClient create(Throwable cause) {
        return vin -> {
            throw new IllegalStateException("EDD-VAGW 会话事实查询不可用", cause);
        };
    }
}
