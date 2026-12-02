package net.hwyz.iov.cloud.iov.tsp.api.vo.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 创建远程操作请求（IOV-TSP-DSN-CR-023 §3.2 / §7.12.2）。
 * <p>
 * {@code operationType} 使用字符串字面量（F3），不在枚举绑定层做别名归一——
 * 非法字面量交给受理链路按 401204 拒绝，避免框架层 400 破坏「业务拒绝 HTTP 200」契约。
 * {@code clientOccurredAt} 仅入审计，不参与幂等摘要。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateRemoteOperationRequest {

    /**
     * 车辆 VIN（单值；归一后须匹配 17 位）
     */
    private String vin;

    /**
     * 操作类型（8 值字符串字面量）
     */
    private String operationType;

    /**
     * 目标集合（WINDOW_* 必填 1..8；其余必须缺省或空）
     */
    private List<RemoteOperationTargetRequest> targets;

    /**
     * 请求字段集合（仅 STATE_REFRESH 可传）
     */
    private List<String> requestedFields;

    /**
     * 操作级参数容器（按 operationType 白名单）
     */
    private Map<String, Object> parameters;

    /**
     * 客户端时刻（仅审计，不参与摘要）
     */
    private Instant clientOccurredAt;
}
