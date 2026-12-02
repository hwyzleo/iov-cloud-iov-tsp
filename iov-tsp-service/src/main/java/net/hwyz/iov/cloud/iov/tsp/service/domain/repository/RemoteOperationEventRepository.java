package net.hwyz.iov.cloud.iov.tsp.service.domain.repository;

import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEvent;

import java.util.List;

/**
 * 事实账本仓储（append-only，IOV-TSP-DSN-CR-023 §5.3）。
 *
 * @author hwyz_leo
 */
public interface RemoteOperationEventRepository {

    /**
     * 追加事件（唯一键 {@code (operation_id, source, source_ref)} 幂等：重复即丢弃）
     *
     * @param event 事件
     * @return true 表示插入成功（首次事实）
     */
    boolean append(RemoteOperationEvent event);

    /**
     * 同一来源事实是否已存在（重复投递前置判定）
     *
     * @param operationId 操作 ID
     * @param source      来源
     * @param sourceRef   来源引用（message_id）
     * @return true 表示已存在
     */
    boolean exists(String operationId, net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationEventSource source,
                   String sourceRef);

    /**
     * 查询操作内事件（按 event_seq 升序）
     *
     * @param operationId 操作 ID
     * @return 事件列表
     */
    List<RemoteOperationEvent> findByOperationId(String operationId);
}
