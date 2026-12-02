package net.hwyz.iov.cloud.iov.tsp.api.external;

import net.hwyz.iov.cloud.iov.tsp.api.external.fallback.UmrNotificationClientFallbackFactory;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * EDD-UMR 结果触达契约（IOV-TSP-DSN-CR-023 §6.6 J4；对方契约见 EDD-UMR-SPEC设计 §13.1/§13.2）。
 * <p>
 * {@code POST /api/service/notification/v1/push}，body <b>仅</b> 5 个字段
 * （{@code operationId}/{@code accountId}/{@code vin}/{@code state}/{@code occurredAt}）：
 * <ul>
 *   <li><b>不传模板码/事件类型</b>：UMR 由 {@code state} 推导 {@code eventType = REMOTE_OPERATION_<state>}，
 *       夹带 {@code msgTemplateCode}/{@code eventType} 会被忽略并告警，不得依赖其生效；</li>
 *   <li>{@code state} 仅接受终态四值（{@code SUCCEEDED}/{@code PARTIAL}/{@code FAILED}/{@code TIMED_OUT}）；</li>
 *   <li>{@code occurredAt} 仅接受 ISO-8601 UTC 带 {@code Z}（毫秒 0..3 位），偏移/epoch/纳秒一律拒收；</li>
 *   <li><b>2xx 仅表示「已受理」，不表示送达</b>；通道失败与重试由 UMR 侧 {@code tb_push_record} 负责，
 *       故 TSP 不重试，也不据响应推断送达。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
@FeignClient(name = "edd-umr", contextId = "umrNotificationClient",
        path = "/api/service/notification/v1",
        fallbackFactory = UmrNotificationClientFallbackFactory.class)
public interface UmrNotificationClient {

    /**
     * 投递终态结果通知
     *
     * @param request 推送请求（5 字段）
     * @return 平台响应信封（仅用于判定「是否受理」，业务上不承载投递状态）
     */
    @PostMapping("/push")
    PushResponse push(@RequestBody PushRequest request);

    /**
     * 推送请求（字段与 EDD-UMR §13.1 一一对应，禁止新增模板码类字段）
     *
     * @param operationId 操作 ID（UMR 幂等键组成）
     * @param accountId   目标账号
     * @param vin         VIN（仅用于派生掩码；可空）
     * @param state       终态四值之一
     * @param occurredAt  ISO-8601 UTC 带 Z 的结果事实时刻
     */
    record PushRequest(String operationId, String accountId, String vin, String state, String occurredAt) {
    }

    /**
     * 平台响应信封（字段宽松：只要 2xx 到达即视为受理，信封仅用于告警归因）
     *
     * @param code    平台响应码（成功为 {@code 000000}）
     * @param message 响应消息
     */
    record PushResponse(String code, String message) {
    }
}
