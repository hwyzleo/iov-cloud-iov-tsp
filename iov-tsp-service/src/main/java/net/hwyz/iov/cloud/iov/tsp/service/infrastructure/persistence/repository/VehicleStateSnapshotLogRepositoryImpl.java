package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.repository;

import lombok.RequiredArgsConstructor;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.UtcTime;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateCandidate;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateSnapshotLogRepository;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper.VehicleStateSnapshotLogMapper;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.VehicleStateSnapshotLogPo;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

/**
 * 快照写入历史仓储实现（每次尝试都落一行，无论是否 applied）。
 *
 * @author hwyz_leo
 */
@Repository
@RequiredArgsConstructor
public class VehicleStateSnapshotLogRepositoryImpl implements VehicleStateSnapshotLogRepository {

    private final VehicleStateSnapshotLogMapper mapper;

    @Override
    public void append(VehicleStateCandidate candidate, VehicleStateField previous, boolean applied,
                       String ignoreReason, String operationId, Instant now) {
        VehicleStateSnapshotLogPo po = new VehicleStateSnapshotLogPo();
        po.setVin(candidate.vin());
        po.setFieldCode(candidate.fieldCode());
        po.setNewValue(candidate.value());
        po.setNewQuality(candidate.quality() == null ? null : candidate.quality().name());
        po.setNewSource(candidate.source() == null ? null : candidate.source().name());
        po.setNewCollectedAt(UtcTime.toLocalDateTime(candidate.collectedAt()));
        po.setReceivedAt(UtcTime.toLocalDateTime(candidate.receivedAt() != null ? candidate.receivedAt() : now));
        if (previous != null) {
            po.setPrevValue(previous.getValue());
            po.setPrevCollectedAt(UtcTime.toLocalDateTime(previous.getCollectedAt()));
        }
        po.setApplied(applied);
        po.setIgnoreReason(ignoreReason);
        po.setOperationId(operationId);
        mapper.insert(po);
    }

    @Override
    public List<String> findRecentIgnoreReasons(String vin, String fieldCode, int limit) {
        return mapper.selectRecentIgnoreReasons(vin, fieldCode, Math.max(1, limit));
    }
}
