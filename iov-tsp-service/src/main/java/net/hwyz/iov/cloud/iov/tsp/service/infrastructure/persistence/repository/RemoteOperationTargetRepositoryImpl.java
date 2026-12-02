package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteOperationTargetState;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.UtcTime;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.RemoteOperationTargetRepository;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper.RemoteOperationTargetMapper;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.RemoteOperationTargetPo;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

/**
 * 逐目标结果仓储实现。
 *
 * @author hwyz_leo
 */
@Repository
@RequiredArgsConstructor
public class RemoteOperationTargetRepositoryImpl implements RemoteOperationTargetRepository {

    private final RemoteOperationTargetMapper mapper;

    @Override
    public void insertPending(String operationId, List<String> targetKeys, Instant now) {
        if (targetKeys == null) {
            return;
        }
        for (String targetKey : targetKeys) {
            RemoteOperationTargetPo po = new RemoteOperationTargetPo();
            po.setOperationId(operationId);
            po.setTargetKey(targetKey);
            po.setTargetState(RemoteOperationTargetState.PENDING.name());
            po.setUpdatedAt(UtcTime.toLocalDateTime(now));
            mapper.insert(po);
        }
    }

    @Override
    public void updateResult(String operationId, String targetKey, RemoteOperationTargetState state,
                             String reasonCode, Instant now) {
        if (operationId == null || targetKey == null || state == null) {
            return;
        }
        mapper.updateResult(operationId, targetKey, state.name(), reasonCode, UtcTime.toLocalDateTime(now));
    }

    @Override
    public List<TargetResult> findByOperationId(String operationId) {
        return mapper.selectByOperationId(operationId).stream()
                .map(po -> new TargetResult(po.getTargetKey(),
                        Enum.valueOf(RemoteOperationTargetState.class, po.getTargetState()), po.getReasonCode()))
                .toList();
    }
}
