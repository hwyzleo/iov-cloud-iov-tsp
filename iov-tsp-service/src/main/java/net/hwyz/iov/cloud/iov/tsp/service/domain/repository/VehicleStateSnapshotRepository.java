package net.hwyz.iov.cloud.iov.tsp.service.domain.repository;

import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 车辆状态快照当前值仓储（IOV-TSP-DSN-CR-023 §5.5，唯一键 {@code vin+field_code}）。
 *
 * @author hwyz_leo
 */
public interface VehicleStateSnapshotRepository {

    /**
     * 查询 VIN 全部字段
     *
     * @param vin VIN
     * @return 字段列表
     */
    List<VehicleStateField> findByVin(String vin);

    /**
     * 查询单字段
     *
     * @param vin       VIN
     * @param fieldCode 字段码
     * @return 字段
     */
    Optional<VehicleStateField> findOne(String vin, String fieldCode);

    /**
     * 新增字段行
     *
     * @param field 字段
     */
    void insert(VehicleStateField field);

    /**
     * 条件覆盖（{@code WHERE vin=? AND field_code=? AND (collected_at IS NULL OR collected_at <= ?)}）
     * <p>
     * 影响行数为并发最终判定；0 行表示已被更新更晚的事实覆盖。
     *
     * @param field     新值
     * @param collectedAt 候选采集时刻（条件上界）
     * @return 是否覆盖成功
     */
    boolean updateIfNotOlder(VehicleStateField field, Instant collectedAt);

    /**
     * 回写 VIN 全部字段的快照聚合版本
     *
     * @param vin             VIN
     * @param snapshotVersion 快照版本
     * @param now             当前时刻
     * @return 更新行数
     */
    int updateSnapshotVersion(String vin, String snapshotVersion, Instant now);
}
