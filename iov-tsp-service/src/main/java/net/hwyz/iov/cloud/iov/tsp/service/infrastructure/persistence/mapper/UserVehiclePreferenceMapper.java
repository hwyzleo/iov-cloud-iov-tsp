package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper;

import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.UserVehicleBindingViewPo;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.UserVehiclePreferencePo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户车辆昵称偏好 DAO（IOV-TSP-DSN-CR-028）。
 * <p>
 * UK(account_id, vin) 保证一账号一车一条偏好；批量列表使用单条 LEFT JOIN SQL，无逐车 N+1。
 *
 * @author hwyz_leo
 */
@Mapper
public interface UserVehiclePreferenceMapper {

    String COLUMNS = "id, account_id AS accountId, vin, vehicle_nickname AS vehicleNickname, "
            + "row_version AS rowVersion";

    /**
     * 按账号 + VIN 查询有效偏好
     *
     * @param accountId 账号
     * @param vin       车辆 VIN
     * @return 偏好
     */
    @Select("SELECT " + COLUMNS + " FROM tb_user_vehicle_preference "
            + "WHERE account_id = #{accountId} AND vin = #{vin} AND row_valid = 1 LIMIT 1")
    UserVehiclePreferencePo selectByAccountAndVin(@Param("accountId") String accountId, @Param("vin") String vin);

    /**
     * 单条 SQL 查询当前账号 ACTIVE 关系并左连接昵称（D028-03）
     *
     * @param accountId 账号
     * @return 关系与昵称合并视图
     */
    @Select("SELECT r.vin AS vin, r.relation_id AS relationId, r.role AS role, "
            + "r.bound_at AS boundAt, p.vehicle_nickname AS vehicleNickname "
            + "FROM tb_user_vehicle_relation r "
            + "LEFT JOIN tb_user_vehicle_preference p "
            + "ON p.account_id = r.account_id AND p.vin = r.vin AND p.row_valid = 1 "
            + "WHERE r.account_id = #{accountId} AND r.state = 'ACTIVE' AND r.row_valid = 1 "
            + "ORDER BY r.bound_at DESC, r.id DESC")
    List<UserVehicleBindingViewPo> selectActiveBindingsWithNickname(@Param("accountId") String accountId);

    /**
     * 新增偏好
     *
     * @param accountId       账号
     * @param vin             车辆 VIN
     * @param vehicleNickname 规范化昵称（可空）
     * @param actor           可信账号
     * @param now             当前时刻（UTC 墙钟）
     * @return 影响行数
     */
    @Insert("INSERT INTO tb_user_vehicle_preference (account_id, vin, vehicle_nickname, "
            + "create_time, create_by, modify_time, modify_by, row_version, row_valid) VALUES ("
            + "#{accountId}, #{vin}, #{vehicleNickname,jdbcType=VARCHAR}, "
            + "#{now}, #{actor}, #{now}, #{actor}, 1, 1)")
    int insert(@Param("accountId") String accountId, @Param("vin") String vin,
               @Param("vehicleNickname") String vehicleNickname, @Param("actor") String actor,
               @Param("now") LocalDateTime now);

    /**
     * 条件更新昵称（row_version 乐观锁）
     *
     * @param accountId       账号
     * @param vin             车辆 VIN
     * @param vehicleNickname 规范化昵称（可空）
     * @param expectedVersion 预期版本
     * @param actor           可信账号
     * @param now             当前时刻（UTC 墙钟）
     * @return 影响行数
     */
    @Update("UPDATE tb_user_vehicle_preference SET vehicle_nickname = #{vehicleNickname,jdbcType=VARCHAR}, "
            + "modify_time = #{now}, modify_by = #{actor}, row_version = row_version + 1 "
            + "WHERE account_id = #{accountId} AND vin = #{vin} AND row_valid = 1 "
            + "AND row_version = #{expectedVersion}")
    int updateNickname(@Param("accountId") String accountId, @Param("vin") String vin,
                       @Param("vehicleNickname") String vehicleNickname,
                       @Param("expectedVersion") int expectedVersion,
                       @Param("actor") String actor, @Param("now") LocalDateTime now);
}
