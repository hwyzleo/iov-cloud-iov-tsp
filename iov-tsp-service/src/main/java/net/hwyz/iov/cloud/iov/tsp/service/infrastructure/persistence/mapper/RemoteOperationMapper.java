package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper;

import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.RemoteOperationPo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 远程操作主表 DAO（IOV-TSP-DSN-CR-023 §5.2）。
 * <p>
 * 不写生成列 {@code active_vin_key}（由 MySQL 计算）；条件更新走 {@code id + row_version}
 * 乐观锁，返回 0 行表示并发已变更（结算/回执竞争时以数据库为准）。
 *
 * @author hwyz_leo
 */
@Mapper
public interface RemoteOperationMapper {

    String COLUMNS = "id, operation_id AS operationId, caller_scope AS callerScope, account_id AS accountId, vin, "
            + "operation_type AS operationType, state, idempotency_key AS idempotencyKey, "
            + "request_digest AS requestDigest, operation_params AS operationParams, "
            + "requested_fields AS requestedFields, target_keys AS targetKeys, "
            + "capability_version AS capabilityVersion, field_dictionary_version AS fieldDictionaryVersion, "
            + "accepted_at AS acceptedAt, expires_at AS expiresAt, state_changed_at AS stateChangedAt, "
            + "dispatched_at AS dispatchedAt, acknowledged_at AS acknowledgedAt, executing_at AS executingAt, "
            + "finished_at AS finishedAt, timed_out_at AS timedOutAt, "
            + "dispatch_technical_status AS dispatchTechnicalStatus, gateway_trace_id AS gatewayTraceId, "
            + "outcome, reason_code AS reasonCode, vehicle_reason_code AS vehicleReasonCode, "
            + "vehicle_result_at AS vehicleResultAt, vehicle_state_confirmed AS vehicleStateConfirmed, "
            + "not_dispatched AS notDispatched, late_outcome AS lateOutcome, "
            + "late_vehicle_result_at AS lateVehicleResultAt, wake_required AS wakeRequired, "
            + "wake_state AS wakeState, wake_requested_at AS wakeRequestedAt, "
            + "wake_accepted_at AS wakeAcceptedAt, session_restored_at AS sessionRestoredAt, "
            + "wake_timeout_at AS wakeTimeoutAt, wake_reason AS wakeReason, retry_count AS retryCount, "
            + "active_vin_key AS activeVinKey, row_version AS rowVersion, row_valid AS rowValid";

    /**
     * 新增操作（唯一键冲突抛 DuplicateKeyException）
     *
     * @param po 操作
     * @return 影响行数
     */
    @Insert("INSERT INTO tb_remote_operation (operation_id, caller_scope, account_id, vin, operation_type, state, "
            + "idempotency_key, request_digest, operation_params, requested_fields, target_keys, capability_version, "
            + "field_dictionary_version, accepted_at, expires_at, state_changed_at, dispatched_at, acknowledged_at, "
            + "executing_at, finished_at, timed_out_at, dispatch_technical_status, gateway_trace_id, outcome, "
            + "reason_code, vehicle_reason_code, vehicle_result_at, vehicle_state_confirmed, not_dispatched, "
            + "late_outcome, late_vehicle_result_at, wake_required, wake_state, wake_requested_at, wake_accepted_at, "
            + "session_restored_at, wake_timeout_at, wake_reason, retry_count, row_version, row_valid) "
            + "VALUES (#{operationId}, #{callerScope}, #{accountId}, #{vin}, #{operationType}, #{state}, "
            + "#{idempotencyKey}, #{requestDigest}, #{operationParams}, #{requestedFields}, #{targetKeys}, "
            + "#{capabilityVersion}, #{fieldDictionaryVersion}, #{acceptedAt}, #{expiresAt}, #{stateChangedAt}, "
            + "#{dispatchedAt}, #{acknowledgedAt}, #{executingAt}, #{finishedAt}, #{timedOutAt}, "
            + "#{dispatchTechnicalStatus}, #{gatewayTraceId}, #{outcome}, #{reasonCode}, #{vehicleReasonCode}, "
            + "#{vehicleResultAt}, #{vehicleStateConfirmed}, #{notDispatched}, #{lateOutcome}, "
            + "#{lateVehicleResultAt}, #{wakeRequired}, #{wakeState}, #{wakeRequestedAt}, #{wakeAcceptedAt}, "
            + "#{sessionRestoredAt}, #{wakeTimeoutAt}, #{wakeReason}, #{retryCount}, 1, 1)")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(RemoteOperationPo po);

    /**
     * 条件更新（乐观锁）
     *
     * @param po 操作
     * @return 影响行数（0 表示并发已变更）
     */
    @Update("UPDATE tb_remote_operation SET state = #{state}, state_changed_at = #{stateChangedAt}, "
            + "dispatched_at = #{dispatchedAt}, acknowledged_at = #{acknowledgedAt}, executing_at = #{executingAt}, "
            + "finished_at = #{finishedAt}, timed_out_at = #{timedOutAt}, "
            + "dispatch_technical_status = #{dispatchTechnicalStatus}, gateway_trace_id = #{gatewayTraceId}, "
            + "outcome = #{outcome}, reason_code = #{reasonCode}, vehicle_reason_code = #{vehicleReasonCode}, "
            + "vehicle_result_at = #{vehicleResultAt}, vehicle_state_confirmed = #{vehicleStateConfirmed}, "
            + "not_dispatched = #{notDispatched}, late_outcome = #{lateOutcome}, "
            + "late_vehicle_result_at = #{lateVehicleResultAt}, wake_required = #{wakeRequired}, "
            + "wake_state = #{wakeState}, wake_requested_at = #{wakeRequestedAt}, "
            + "wake_accepted_at = #{wakeAcceptedAt}, session_restored_at = #{sessionRestoredAt}, "
            + "wake_timeout_at = #{wakeTimeoutAt}, wake_reason = #{wakeReason}, retry_count = #{retryCount}, "
            + "modify_time = #{modifyTime}, row_version = row_version + 1 "
            + "WHERE id = #{id} AND row_version = #{rowVersion}")
    int update(RemoteOperationPo po);

    /**
     * 按操作 ID 查询
     *
     * @param operationId 操作 ID
     * @return 操作
     */
    @Select("SELECT " + COLUMNS + " FROM tb_remote_operation WHERE operation_id = #{operationId} AND row_valid = 1")
    RemoteOperationPo selectByOperationId(@Param("operationId") String operationId);

    /**
     * 按幂等作用域查询
     *
     * @param callerScope    调用方作用域
     * @param accountId      账号
     * @param vin            VIN
     * @param operationType  操作类型
     * @param idempotencyKey 幂等键
     * @return 操作
     */
    @Select("SELECT " + COLUMNS + " FROM tb_remote_operation WHERE caller_scope = #{callerScope} "
            + "AND account_id = #{accountId} AND vin = #{vin} AND operation_type = #{operationType} "
            + "AND idempotency_key = #{idempotencyKey} AND row_valid = 1 LIMIT 1")
    RemoteOperationPo selectByIdempotencyScope(@Param("callerScope") String callerScope,
                                               @Param("accountId") String accountId,
                                               @Param("vin") String vin,
                                               @Param("operationType") String operationType,
                                               @Param("idempotencyKey") String idempotencyKey);

    /**
     * 查询 VIN 进行中操作（同 VIN 互斥）
     *
     * @param vin VIN
     * @return 操作
     */
    @Select("SELECT " + COLUMNS + " FROM tb_remote_operation WHERE vin = #{vin} AND row_valid = 1 "
            + "AND state IN ('CREATED','WAITING_CONNECTION','DISPATCHED','ACKNOWLEDGED','EXECUTING') LIMIT 1")
    RemoteOperationPo selectInFlightByVin(@Param("vin") String vin);

    /**
     * 查询非终态操作（有界扫描）
     *
     * @param limit 批大小
     * @return 操作列表
     */
    @Select("SELECT " + COLUMNS + " FROM tb_remote_operation WHERE row_valid = 1 "
            + "AND state IN ('CREATED','WAITING_CONNECTION','DISPATCHED','ACKNOWLEDGED','EXECUTING') "
            + "ORDER BY accepted_at ASC LIMIT #{limit}")
    List<RemoteOperationPo> selectNonTerminal(@Param("limit") int limit);

    /**
     * 按状态查询操作（有界扫描；会话恢复轮询只用 WAITING_CONNECTION）
     *
     * @param state 状态
     * @param limit 批大小
     * @return 操作列表
     */
    @Select("SELECT " + COLUMNS + " FROM tb_remote_operation WHERE row_valid = 1 AND state = #{state} "
            + "ORDER BY accepted_at ASC LIMIT #{limit}")
    List<RemoteOperationPo> selectByState(@Param("state") String state, @Param("limit") int limit);

    /**
     * 物理删除（幂等保留期到期释放唯一键）
     *
     * @param id 主键
     * @return 影响行数
     */
    @org.apache.ibatis.annotations.Delete("DELETE FROM tb_remote_operation WHERE id = #{id}")
    int deleteById(@Param("id") Long id);
}
