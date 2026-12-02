package net.hwyz.iov.cloud.iov.tsp.service.domain.repository;

import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationTargetState;

import java.time.Instant;
import java.util.List;

/**
 * 逐目标结果仓储（IOV-TSP-DSN-CR-023 §5.4）。
 *
 * @author hwyz_leo
 */
public interface RemoteOperationTargetRepository {

    /**
     * 逐目标结果
     *
     * @param targetKey  目标键
     * @param state      目标状态
     * @param reasonCode 目标级原因码
     * @author hwyz_leo
     */
    record TargetResult(String targetKey, RemoteOperationTargetState state, String reasonCode) {
    }

    /**
     * 受理时批量写入 PENDING 目标
     *
     * @param operationId 操作 ID
     * @param targetKeys  目标键（升序）
     * @param now         当前时刻
     */
    void insertPending(String operationId, List<String> targetKeys, Instant now);

    /**
     * 覆盖目标结果（幂等：同值重复写入无副作用）
     *
     * @param operationId 操作 ID
     * @param targetKey   目标键
     * @param state       目标状态
     * @param reasonCode  目标级原因码
     * @param now         当前时刻
     */
    void updateResult(String operationId, String targetKey, RemoteOperationTargetState state, String reasonCode,
                      Instant now);

    /**
     * 查询操作的全部目标结果
     *
     * @param operationId 操作 ID
     * @return 目标结果
     */
    List<TargetResult> findByOperationId(String operationId);
}
