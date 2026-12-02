package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteDispatchTechnicalStatus;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationCallerScope;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationOutcome;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationReasonCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteWakeState;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.UtcTime;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperation;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationRepository;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper.RemoteOperationMapper;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.RemoteOperationPo;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;

/**
 * 远程操作主表仓储实现（枚举 ↔ 字符串、绝对时刻 ↔ UTC 墙钟显式映射）。
 *
 * @author hwyz_leo
 */
@Repository
@RequiredArgsConstructor
public class RemoteOperationRepositoryImpl implements RemoteOperationRepository {

    private final RemoteOperationMapper mapper;

    @Override
    public void insert(RemoteOperation operation) {
        RemoteOperationPo po = new RemoteOperationPo();
        po.setOperationId(operation.getOperationId());
        po.setCallerScope(name(operation.getCallerScope()));
        po.setAccountId(operation.getAccountId());
        po.setVin(operation.getVin());
        po.setOperationType(operation.getOperationType());
        po.setState(name(operation.getState()));
        po.setIdempotencyKey(operation.getIdempotencyKey());
        po.setRequestDigest(operation.getRequestDigest());
        po.setOperationParams(operation.getOperationParams());
        po.setRequestedFields(operation.getRequestedFields());
        po.setTargetKeys(operation.getTargetKeys());
        po.setCapabilityVersion(operation.getCapabilityVersion());
        po.setFieldDictionaryVersion(operation.getFieldDictionaryVersion());
        po.setAcceptedAt(UtcTime.toLocalDateTime(operation.getAcceptedAt()));
        po.setExpiresAt(UtcTime.toLocalDateTime(operation.getExpiresAt()));
        po.setStateChangedAt(UtcTime.toLocalDateTime(operation.getStateChangedAt()));
        po.setDispatchedAt(UtcTime.toLocalDateTime(operation.getDispatchedAt()));
        po.setAcknowledgedAt(UtcTime.toLocalDateTime(operation.getAcknowledgedAt()));
        po.setExecutingAt(UtcTime.toLocalDateTime(operation.getExecutingAt()));
        po.setFinishedAt(UtcTime.toLocalDateTime(operation.getFinishedAt()));
        po.setTimedOutAt(UtcTime.toLocalDateTime(operation.getTimedOutAt()));
        po.setDispatchTechnicalStatus(name(operation.getDispatchTechnicalStatus()));
        po.setGatewayTraceId(operation.getGatewayTraceId());
        po.setOutcome(name(operation.getOutcome()));
        po.setReasonCode(name(operation.getReasonCode()));
        po.setVehicleReasonCode(operation.getVehicleReasonCode());
        po.setVehicleResultAt(UtcTime.toLocalDateTime(operation.getVehicleResultAt()));
        po.setVehicleStateConfirmed(operation.isVehicleStateConfirmed());
        po.setNotDispatched(operation.isNotDispatched());
        po.setLateOutcome(name(operation.getLateOutcome()));
        po.setLateVehicleResultAt(UtcTime.toLocalDateTime(operation.getLateVehicleResultAt()));
        po.setWakeRequired(operation.isWakeRequired());
        po.setWakeState(name(operation.getWakeState()));
        po.setWakeRequestedAt(UtcTime.toLocalDateTime(operation.getWakeRequestedAt()));
        po.setWakeAcceptedAt(UtcTime.toLocalDateTime(operation.getWakeAcceptedAt()));
        po.setSessionRestoredAt(UtcTime.toLocalDateTime(operation.getSessionRestoredAt()));
        po.setWakeTimeoutAt(UtcTime.toLocalDateTime(operation.getWakeTimeoutAt()));
        po.setWakeReason(operation.getWakeReason());
        po.setRetryCount(operation.getRetryCount());
        mapper.insert(po);
        operation.setId(po.getId());
        operation.setRowVersion(1);
    }

    @Override
    public Optional<RemoteOperation> findByOperationId(String operationId) {
        return Optional.ofNullable(mapper.selectByOperationId(operationId)).map(this::toEntity);
    }

    @Override
    public Optional<RemoteOperation> findByIdempotencyScope(RemoteOperationCallerScope callerScope, String accountId,
                                                            String vin, String operationType,
                                                            String idempotencyKey) {
        if (callerScope == null || accountId == null || vin == null || operationType == null
                || idempotencyKey == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectByIdempotencyScope(callerScope.name(), accountId, vin,
                operationType, idempotencyKey)).map(this::toEntity);
    }

    @Override
    public Optional<RemoteOperation> findInFlightByVin(String vin) {
        return Optional.ofNullable(mapper.selectInFlightByVin(vin)).map(this::toEntity);
    }

    @Override
    public boolean update(RemoteOperation operation) {
        RemoteOperationPo po = new RemoteOperationPo();
        po.setId(operation.getId());
        po.setRowVersion(operation.getRowVersion());
        po.setState(name(operation.getState()));
        po.setStateChangedAt(UtcTime.toLocalDateTime(operation.getStateChangedAt()));
        po.setDispatchedAt(UtcTime.toLocalDateTime(operation.getDispatchedAt()));
        po.setAcknowledgedAt(UtcTime.toLocalDateTime(operation.getAcknowledgedAt()));
        po.setExecutingAt(UtcTime.toLocalDateTime(operation.getExecutingAt()));
        po.setFinishedAt(UtcTime.toLocalDateTime(operation.getFinishedAt()));
        po.setTimedOutAt(UtcTime.toLocalDateTime(operation.getTimedOutAt()));
        po.setDispatchTechnicalStatus(name(operation.getDispatchTechnicalStatus()));
        po.setGatewayTraceId(operation.getGatewayTraceId());
        po.setOutcome(name(operation.getOutcome()));
        po.setReasonCode(name(operation.getReasonCode()));
        po.setVehicleReasonCode(operation.getVehicleReasonCode());
        po.setVehicleResultAt(UtcTime.toLocalDateTime(operation.getVehicleResultAt()));
        po.setVehicleStateConfirmed(operation.isVehicleStateConfirmed());
        po.setNotDispatched(operation.isNotDispatched());
        po.setLateOutcome(name(operation.getLateOutcome()));
        po.setLateVehicleResultAt(UtcTime.toLocalDateTime(operation.getLateVehicleResultAt()));
        po.setWakeRequired(operation.isWakeRequired());
        po.setWakeState(name(operation.getWakeState()));
        po.setWakeRequestedAt(UtcTime.toLocalDateTime(operation.getWakeRequestedAt()));
        po.setWakeAcceptedAt(UtcTime.toLocalDateTime(operation.getWakeAcceptedAt()));
        po.setSessionRestoredAt(UtcTime.toLocalDateTime(operation.getSessionRestoredAt()));
        po.setWakeTimeoutAt(UtcTime.toLocalDateTime(operation.getWakeTimeoutAt()));
        po.setWakeReason(operation.getWakeReason());
        po.setRetryCount(operation.getRetryCount());
        po.setModifyTime(Date.from(Instant.now()));
        int rows = mapper.update(po);
        if (rows > 0) {
            operation.setRowVersion(operation.getRowVersion() + 1);
            return true;
        }
        return false;
    }

    @Override
    public List<RemoteOperation> findNonTerminal(int limit) {
        return mapper.selectNonTerminal(Math.max(1, limit)).stream().map(this::toEntity).toList();
    }

    @Override
    public List<RemoteOperation> findByState(RemoteOperationState state, int limit) {
        if (state == null) {
            return List.of();
        }
        return mapper.selectByState(state.name(), Math.max(1, limit)).stream().map(this::toEntity).toList();
    }

    @Override
    public int deleteById(Long id) {
        return id == null ? 0 : mapper.deleteById(id);
    }

    private RemoteOperation toEntity(RemoteOperationPo po) {
        return RemoteOperation.builder()
                .id(po.getId())
                .operationId(po.getOperationId())
                .callerScope(enumValue(RemoteOperationCallerScope.class, po.getCallerScope()))
                .accountId(po.getAccountId())
                .vin(po.getVin())
                .operationType(po.getOperationType())
                .state(enumValue(RemoteOperationState.class, po.getState()))
                .idempotencyKey(po.getIdempotencyKey())
                .requestDigest(po.getRequestDigest())
                .operationParams(po.getOperationParams())
                .requestedFields(po.getRequestedFields())
                .targetKeys(po.getTargetKeys())
                .capabilityVersion(po.getCapabilityVersion())
                .fieldDictionaryVersion(po.getFieldDictionaryVersion())
                .acceptedAt(UtcTime.toInstant(po.getAcceptedAt()))
                .expiresAt(UtcTime.toInstant(po.getExpiresAt()))
                .stateChangedAt(UtcTime.toInstant(po.getStateChangedAt()))
                .dispatchedAt(UtcTime.toInstant(po.getDispatchedAt()))
                .acknowledgedAt(UtcTime.toInstant(po.getAcknowledgedAt()))
                .executingAt(UtcTime.toInstant(po.getExecutingAt()))
                .finishedAt(UtcTime.toInstant(po.getFinishedAt()))
                .timedOutAt(UtcTime.toInstant(po.getTimedOutAt()))
                .dispatchTechnicalStatus(enumValue(RemoteDispatchTechnicalStatus.class,
                        po.getDispatchTechnicalStatus()))
                .gatewayTraceId(po.getGatewayTraceId())
                .outcome(enumValue(RemoteOperationOutcome.class, po.getOutcome()))
                .reasonCode(enumValue(RemoteOperationReasonCode.class, po.getReasonCode()))
                .vehicleReasonCode(po.getVehicleReasonCode())
                .vehicleResultAt(UtcTime.toInstant(po.getVehicleResultAt()))
                .vehicleStateConfirmed(Boolean.TRUE.equals(po.getVehicleStateConfirmed()))
                .notDispatched(Boolean.TRUE.equals(po.getNotDispatched()))
                .lateOutcome(enumValue(RemoteOperationOutcome.class, po.getLateOutcome()))
                .lateVehicleResultAt(UtcTime.toInstant(po.getLateVehicleResultAt()))
                .wakeRequired(Boolean.TRUE.equals(po.getWakeRequired()))
                .wakeState(enumValue(RemoteWakeState.class, po.getWakeState()))
                .wakeRequestedAt(UtcTime.toInstant(po.getWakeRequestedAt()))
                .wakeAcceptedAt(UtcTime.toInstant(po.getWakeAcceptedAt()))
                .sessionRestoredAt(UtcTime.toInstant(po.getSessionRestoredAt()))
                .wakeTimeoutAt(UtcTime.toInstant(po.getWakeTimeoutAt()))
                .wakeReason(po.getWakeReason())
                .retryCount(po.getRetryCount() == null ? 0 : po.getRetryCount())
                .rowVersion(po.getRowVersion() == null ? 0 : po.getRowVersion())
                .build();
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
