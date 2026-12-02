package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import net.hwyz.iov.cloud.framework.mysql.po.BasePo;

import java.time.LocalDateTime;

/**
 * 远程操作数据对象（IOV-TSP-DSN-CR-023 V21 {@code tb_remote_operation}）。
 * <p>
 * {@code active_vin_key} 为数据库生成列（同 VIN 进行中互斥键），本对象<b>只读</b>，永不写入。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationPo extends BasePo {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String operationId;

    private String callerScope;

    private String accountId;

    private String vin;

    private String operationType;

    private String state;

    private String idempotencyKey;

    private String requestDigest;

    private String operationParams;

    private String requestedFields;

    private String targetKeys;

    private String capabilityVersion;

    private String fieldDictionaryVersion;

    private LocalDateTime acceptedAt;

    private LocalDateTime expiresAt;

    private LocalDateTime stateChangedAt;

    private LocalDateTime dispatchedAt;

    private LocalDateTime acknowledgedAt;

    private LocalDateTime executingAt;

    private LocalDateTime finishedAt;

    private LocalDateTime timedOutAt;

    private String dispatchTechnicalStatus;

    private String gatewayTraceId;

    private String outcome;

    private String reasonCode;

    private Long vehicleReasonCode;

    private LocalDateTime vehicleResultAt;

    private Boolean vehicleStateConfirmed;

    private Boolean notDispatched;

    private String lateOutcome;

    private LocalDateTime lateVehicleResultAt;

    private Boolean wakeRequired;

    private String wakeState;

    private LocalDateTime wakeRequestedAt;

    private LocalDateTime wakeAcceptedAt;

    private LocalDateTime sessionRestoredAt;

    private LocalDateTime wakeTimeoutAt;

    private String wakeReason;

    private Integer retryCount;

    private String activeVinKey;

    private Integer rowVersion;
}
