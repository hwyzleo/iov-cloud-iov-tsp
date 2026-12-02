package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import net.hwyz.iov.cloud.framework.mysql.po.BasePo;

import java.time.LocalDateTime;

/**
 * 事实账本数据对象（IOV-TSP-DSN-CR-023 V21 {@code tb_remote_operation_event}，append-only）。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationEventPo extends BasePo {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String operationId;

    private Long eventSeq;

    private String eventType;

    private String source;

    private String sourceRef;

    private LocalDateTime occurredAt;

    private LocalDateTime receivedAt;

    private Boolean applied;

    private String ignoreReason;

    private String payloadDigest;

    private String payloadExcerpt;
}
