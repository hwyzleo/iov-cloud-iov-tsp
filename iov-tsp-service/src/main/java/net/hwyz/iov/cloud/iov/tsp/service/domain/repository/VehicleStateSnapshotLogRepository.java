package net.hwyz.iov.cloud.iov.tsp.service.domain.repository;

import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateCandidate;

import java.time.Instant;
import java.util.List;

/**
 * 快照写入历史仓储（append-only，IOV-TSP-DSN-CR-023 §5.6）。
 * <p>
 * 每次写入尝试（无论 applied）都必须落一条历史，便于解释「为何用旧值」。
 *
 * @author hwyz_leo
 */
public interface VehicleStateSnapshotLogRepository {

    /**
     * 写入尝试
     *
     * @param candidate    候选
     * @param previous     既有值（可空）
     * @param applied      是否已覆盖主表
     * @param ignoreReason 丢弃原因（applied=false 时非空）
     * @param operationId  来源操作（车况上报为空）
     * @param now          当前时刻
     */
    void append(VehicleStateCandidate candidate, net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField previous,
                boolean applied, String ignoreReason, String operationId, Instant now);

    /**
     * 查询 VIN + 字段的写入历史（按时间倒序）
     *
     * @param vin       VIN
     * @param fieldCode 字段码
     * @param limit     条数
     * @return 历史
     */
    List<String> findRecentIgnoreReasons(String vin, String fieldCode, int limit);
}
