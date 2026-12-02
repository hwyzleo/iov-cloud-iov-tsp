package net.hwyz.iov.cloud.iov.tsp.service.domain.repository;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationCallerScope;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperation;

import java.util.List;
import java.util.Optional;

/**
 * 远程操作主表仓储（IOV-TSP-DSN-CR-023 §5.2）。
 * <p>
 * 三个唯一键均为并发最终防线：{@code uk_ro_operation_id}、{@code uk_ro_idempotency}
 * {@code (caller_scope, account_id, vin, operation_type, idempotency_key)}、
 * {@code uk_ro_active_vin}（生成列 {@code active_vin_key}，同 VIN 至多 1 条进行中）。
 *
 * @author hwyz_leo
 */
public interface RemoteOperationRepository {

    /**
     * 新增操作（唯一键冲突抛 {@link org.springframework.dao.DuplicateKeyException}）
     *
     * @param operation 操作
     */
    void insert(RemoteOperation operation);

    /**
     * 按操作 ID 查询
     *
     * @param operationId 操作 ID
     * @return 操作
     */
    Optional<RemoteOperation> findByOperationId(String operationId);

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
    Optional<RemoteOperation> findByIdempotencyScope(RemoteOperationCallerScope callerScope, String accountId,
                                                     String vin, String operationType, String idempotencyKey);

    /**
     * 查询 VIN 当前进行中操作（同 VIN 互斥）
     *
     * @param vin VIN
     * @return 进行中操作
     */
    Optional<RemoteOperation> findInFlightByVin(String vin);

    /**
     * 条件更新（乐观锁：row_version 不变才更新），返回 false 表示并发已变更
     *
     * @param operation 操作（含期望 rowVersion）
     * @return 是否更新成功
     */
    boolean update(RemoteOperation operation);

    /**
     * 查询待结算的非终态操作（有界扫描）
     *
     * @param limit 批大小
     * @return 操作列表
     */
    List<RemoteOperation> findNonTerminal(int limit);

    /**
     * 按状态查询操作（有界扫描；会话恢复轮询只用 {@code WAITING_CONNECTION}）
     *
     * @param state 状态
     * @param limit 批大小
     * @return 操作列表
     */
    List<RemoteOperation> findByState(net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationState state, int limit);

    /**
     * 物理删除（仅用于幂等保留期到期后释放唯一键）
     *
     * @param id 主键
     * @return 删除行数
     */
    int deleteById(Long id);
}
