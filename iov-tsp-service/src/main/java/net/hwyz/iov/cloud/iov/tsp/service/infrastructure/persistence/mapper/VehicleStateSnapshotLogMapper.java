package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper;

import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.VehicleStateSnapshotLogPo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 车辆状态快照写入历史 DAO（IOV-TSP-DSN-CR-023 §5.6，append-only）。
 *
 * @author hwyz_leo
 */
@Mapper
public interface VehicleStateSnapshotLogMapper {

    /**
     * 新增写入尝试
     *
     * @param po 历史
     * @return 影响行数
     */
    @Insert("INSERT INTO tb_vehicle_state_snapshot_log (vin, field_code, new_value, new_quality, new_source, "
            + "new_collected_at, received_at, prev_value, prev_collected_at, applied, ignore_reason, operation_id) "
            + "VALUES (#{vin}, #{fieldCode}, #{newValue}, #{newQuality}, #{newSource}, #{newCollectedAt}, "
            + "#{receivedAt}, #{prevValue}, #{prevCollectedAt}, #{applied}, #{ignoreReason}, #{operationId})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(VehicleStateSnapshotLogPo po);

    /**
     * 查询最近写入尝试的丢弃原因
     *
     * @param vin       VIN
     * @param fieldCode 字段码
     * @param limit     条数
     * @return 丢弃原因（可空值以 null 表示已应用）
     */
    @Select("SELECT ignore_reason FROM tb_vehicle_state_snapshot_log WHERE vin = #{vin} AND field_code = #{fieldCode} "
            + "ORDER BY create_time DESC, id DESC LIMIT #{limit}")
    List<String> selectRecentIgnoreReasons(@Param("vin") String vin, @Param("fieldCode") String fieldCode,
                                           @Param("limit") int limit);
}
