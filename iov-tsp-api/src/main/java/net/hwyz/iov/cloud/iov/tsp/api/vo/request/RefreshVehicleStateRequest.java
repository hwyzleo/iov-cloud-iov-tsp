package net.hwyz.iov.cloud.iov.tsp.api.vo.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * 主动刷新车况请求（IOV-TSP-DSN-CR-023 §3.5）。
 * <p>
 * 等价于 {@code POST /operations} 且 {@code operationType=STATE_REFRESH}、{@code targets} 空，
 * 共用同一受理校验链、同一幂等作用域与同一摘要口径。
 * <p>
 * {@code vin} 仅来自路径；body 出现 {@code vin} → 401204（避免双来源）。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefreshVehicleStateRequest {

    /**
     * 请求字段集合（1..32；缺省 = 能力目录最小必需集）
     */
    private List<String> requestedFields;

    /**
     * 客户端时刻（仅审计）
     */
    private Instant clientOccurredAt;

    /**
     * 非法双来源 VIN（仅用于识别 body 带 vin 并拒绝，恒为 null 才合法）
     */
    private String vin;
}
