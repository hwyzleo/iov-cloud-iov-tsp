package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

/**
 * 事实账本事件（append-only，IOV-TSP-DSN-CR-023 §5.3）。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationEvent {

    /**
     * 主键
     */
    private Long id;

    /**
     * 操作业务 ID
     */
    private String operationId;

    /**
     * 操作内单调序号
     */
    private long eventSeq;

    /**
     * 事件类型
     */
    private RemoteOperationEventType eventType;

    /**
     * 来源
     */
    private RemoteOperationEventSource source;

    /**
     * 来源 message_id（幂等键组成部分）
     */
    private String sourceRef;

    /**
     * 事实发生时刻（来源提供）
     */
    private Instant occurredAt;

    /**
     * 云端接收时刻
     */
    private Instant receivedAt;

    /**
     * 1=已推进状态/快照；0=未应用
     */
    private boolean applied;

    /**
     * 未应用原因
     */
    private RemoteOperationIgnoreReason ignoreReason;

    /**
     * 载荷摘要
     */
    private String payloadDigest;

    /**
     * 脱敏摘录（显式白名单六键：payload_type/message_id 摘要前缀/outcome/reasonCode/
     * vehicleReasonCode/fieldCode）
     */
    private Map<String, Object> payloadExcerpt;

    /**
     * 描述
     */
    private String description;
}
