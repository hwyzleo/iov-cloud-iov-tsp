package net.hwyz.iov.cloud.iov.tsp.api.external.fallback;

import net.hwyz.iov.cloud.iov.tsp.api.external.UmrNotificationClient;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/**
 * EDD-UMR 结果触达降级（IOV-TSP-DSN-CR-023 §6.6 J4）。
 * <p>
 * 触达失败<b>必须显式失败</b>：由 TSP 侧记 {@code RESULT_PUSH applied=0} 并告警，
 * 绝不伪造「已受理」，也绝不影响操作事实与查询响应。重试归 UMR，TSP 不重试。
 *
 * @author hwyz_leo
 */
@Component
public class UmrNotificationClientFallbackFactory implements FallbackFactory<UmrNotificationClient> {

    @Override
    public UmrNotificationClient create(Throwable cause) {
        return request -> {
            throw new IllegalStateException("EDD-UMR 结果触达服务不可用", cause);
        };
    }
}
