package net.hwyz.iov.cloud.iov.tsp.api.external;

import net.hwyz.iov.cloud.iov.tsp.api.external.fallback.VagwVehicleSessionClientFallbackFactory;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

/**
 * EDD-VAGW 车辆会话/连接事实查询面（IOV-TSP-DSN-CR-023 §6.1 J1-a）。
 * <p>
 * 对方契约（EDD-VAGW-SPEC设计）：{@code GET /v1/vehicles/{vin}/status → { online, last_online_at,
 * last_offline_at }}，rvo 会话字段以纯追加可选方式提供 {@code sessionId}/{@code connectionGeneration}/
 * {@code lastSessionRecoveredAt}。
 * <p>
 * 该端点是<b>查询面/过渡期唯一权威路径</b>：只判断「当前是否存在可信 MQTT 会话」，不等于车辆可执行控制、
 * 也不等于已鉴权用户有权操作；超时/失败一律按 <b>UNKNOWN</b> 处理（不当作 online/offline）。
 * <p>
 * 返回体用 {@code Map} 承接：对方 wire 字段命名（snake_case / camelCase）与时间格式尚待联调核验，
 * 由适配器做宽容解析，避免把命名风险固化进 Feign 契约。
 *
 * @author hwyz_leo
 */
@FeignClient(name = "edd-vagw", contextId = "vagwVehicleSessionClient", path = "/v1/vehicles",
        url = "${tsp.remote-operation.session-fact.vagw-base-url:}",
        fallbackFactory = VagwVehicleSessionClientFallbackFactory.class)
public interface VagwVehicleSessionClient {

    /**
     * 查询车辆当前会话/连接事实
     *
     * @param vin VIN（归一后大写）
     * @return 原始响应体（字段由适配器宽容解析）
     */
    @GetMapping("/{vin}/status")
    Map<String, Object> status(@PathVariable("vin") String vin);
}
