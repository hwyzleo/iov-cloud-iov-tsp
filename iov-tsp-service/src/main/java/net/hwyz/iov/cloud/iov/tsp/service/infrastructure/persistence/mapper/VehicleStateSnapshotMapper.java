package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper;

import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.VehicleStateSnapshotPo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 车辆状态快照 DAO（IOV-TSP-DSN-CR-023 §5.5）。
 * <p>
 * 覆盖使用条件更新 {@code (collected_at IS NULL OR collected_at <= ?)} + 乐观锁：
 * 与结算/上报并发时以数据库为准，多余写入返回 0 行（调用方记 {@code OUT_OF_ORDER}）。
 *
 * @author hwyz_leo
 */
@Mapper
public interface VehicleStateSnapshotMapper {

    String COLUMNS = "id, vin, field_code AS fieldCode, field_value AS fieldValue, value_type AS valueType, unit, "
            + "quality, source, collected_at AS collectedAt, received_at AS receivedAt, "
            + "source_version AS sourceVersion, cloud_ttl_seconds AS cloudTtlSeconds, expires_at AS expiresAt, "
            + "snapshot_version AS snapshotVersion, reason_code AS reasonCode, row_version AS rowVersion";

    /**
     * 新增字段行
     *
     * @param po 字段
     * @return 影响行数
     */
    @Insert("INSERT INTO tb_vehicle_state_snapshot (vin, field_code, field_value, value_type, unit, quality, source, "
            + "collected_at, received_at, source_version, cloud_ttl_seconds, expires_at, snapshot_version, reason_code, "
            + "row_version, row_valid) VALUES (#{vin}, #{fieldCode}, #{fieldValue}, #{valueType}, #{unit}, #{quality}, "
            + "#{source}, #{collectedAt}, #{receivedAt}, #{sourceVersion}, #{cloudTtlSeconds}, #{expiresAt}, "
            + "#{snapshotVersion}, #{reasonCode}, 1, 1)")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(VehicleStateSnapshotPo po);

    /**
     * 条件覆盖（不覆盖更晚的事实）
     *
     * @param po          字段
     * @param collectedAt 候选采集时刻上界
     * @return 影响行数（0 表示已被更晚事实覆盖）
     */
    @Update("UPDATE tb_vehicle_state_snapshot SET field_value = #{po.fieldValue}, value_type = #{po.valueType}, "
            + "unit = #{po.unit}, quality = #{po.quality}, source = #{po.source}, "
            + "collected_at = #{po.collectedAt}, received_at = #{po.receivedAt}, "
            + "source_version = #{po.sourceVersion}, cloud_ttl_seconds = #{po.cloudTtlSeconds}, "
            + "expires_at = #{po.expiresAt}, snapshot_version = #{po.snapshotVersion}, "
            + "reason_code = #{po.reasonCode}, modify_time = #{po.receivedAt}, row_version = row_version + 1 "
            + "WHERE vin = #{po.vin} AND field_code = #{po.fieldCode} AND row_valid = 1 "
            + "AND (collected_at IS NULL OR collected_at <= #{collectedAt})")
    int updateIfNotOlder(@Param("po") VehicleStateSnapshotPo po, @Param("collectedAt") LocalDateTime collectedAt);

    /**
     * 查询 VIN 全部字段
     *
     * @param vin VIN
     * @return 字段列表
     */
    @Select("SELECT " + COLUMNS + " FROM tb_vehicle_state_snapshot WHERE vin = #{vin} AND row_valid = 1 "
            + "ORDER BY field_code ASC")
    List<VehicleStateSnapshotPo> selectByVin(@Param("vin") String vin);

    /**
     * 查询单字段
     *
     * @param vin       VIN
     * @param fieldCode 字段码
     * @return 字段
     */
    @Select("SELECT " + COLUMNS + " FROM tb_vehicle_state_snapshot WHERE vin = #{vin} AND field_code = #{fieldCode} "
            + "AND row_valid = 1 LIMIT 1")
    VehicleStateSnapshotPo selectOne(@Param("vin") String vin, @Param("fieldCode") String fieldCode);

    /**
     * 回写快照聚合版本
     *
     * @param vin             VIN
     * @param snapshotVersion 版本
     * @param now             当前时刻
     * @return 影响行数
     */
    @Update("UPDATE tb_vehicle_state_snapshot SET snapshot_version = #{snapshotVersion}, modify_time = #{now}, "
            + "row_version = row_version + 1 WHERE vin = #{vin} AND row_valid = 1")
    int updateSnapshotVersion(@Param("vin") String vin, @Param("snapshotVersion") String snapshotVersion,
                              @Param("now") LocalDateTime now);
}
