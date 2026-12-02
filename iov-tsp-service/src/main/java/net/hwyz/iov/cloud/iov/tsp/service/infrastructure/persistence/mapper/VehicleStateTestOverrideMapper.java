package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper;

import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.VehicleStateTestOverridePo;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 车辆状态测试覆盖 DAO（IOV-TSP-DSN-CR-026 D026-10 §12.3，V23 表）。
 * <p>
 * 编辑按唯一键 {@code (vin, field_code)} upsert：并发以最后提交者覆盖同一字段，
 * 数据库唯一键保证不出现重复行；本测试功能不引入 RemoteOperation 幂等键或远控互斥。
 *
 * @author hwyz_leo
 */
@Mapper
public interface VehicleStateTestOverrideMapper {

    String COLUMNS = "id, vin, field_code AS fieldCode, field_value AS fieldValue, quality, "
            + "collected_at AS collectedAt, received_at AS receivedAt, cloud_ttl_seconds AS cloudTtlSeconds, "
            + "modify_time AS modifyTime, row_version AS rowVersion, row_valid AS rowValid";

    /**
     * 查询 VIN 全部测试覆盖
     *
     * @param vin VIN
     * @return 覆盖行
     */
    @Select("SELECT " + COLUMNS + " FROM tb_vehicle_state_test_override WHERE vin = #{vin} AND row_valid = 1 "
            + "ORDER BY field_code ASC")
    List<VehicleStateTestOverridePo> selectByVin(@Param("vin") String vin);

    /**
     * 按唯一键 upsert
     *
     * @param po 覆盖行
     * @return 影响行数
     */
    @Insert("INSERT INTO tb_vehicle_state_test_override (vin, field_code, field_value, quality, collected_at, "
            + "received_at, cloud_ttl_seconds, row_version, row_valid) "
            + "VALUES (#{vin}, #{fieldCode}, #{fieldValue}, #{quality}, #{collectedAt}, #{receivedAt}, "
            + "#{cloudTtlSeconds}, 1, 1) "
            + "ON DUPLICATE KEY UPDATE field_value = #{fieldValue}, quality = #{quality}, "
            + "collected_at = #{collectedAt}, received_at = #{receivedAt}, "
            + "cloud_ttl_seconds = #{cloudTtlSeconds}, modify_time = #{receivedAt}, "
            + "row_version = row_version + 1, row_valid = 1")
    int upsert(VehicleStateTestOverridePo po);

    /**
     * 物理删除 VIN 全部测试覆盖（测试数据可丢弃；原快照与审计保留）
     *
     * @param vin VIN
     * @return 删除行数
     */
    @Delete("DELETE FROM tb_vehicle_state_test_override WHERE vin = #{vin}")
    int deleteByVin(@Param("vin") String vin);
}
