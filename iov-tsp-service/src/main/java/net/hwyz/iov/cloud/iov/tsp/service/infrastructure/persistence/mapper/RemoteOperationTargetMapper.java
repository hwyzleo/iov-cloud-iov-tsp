package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper;

import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.RemoteOperationTargetPo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 逐目标结果 DAO（IOV-TSP-DSN-CR-023 §5.4，唯一键 {@code operation_id + target_key}）。
 *
 * @author hwyz_leo
 */
@Mapper
public interface RemoteOperationTargetMapper {

    String COLUMNS = "id, operation_id AS operationId, target_key AS targetKey, target_state AS targetState, "
            + "reason_code AS reasonCode, updated_at AS updatedAt";

    /**
     * 新增目标（重复键幂等忽略）
     *
     * @param po 目标
     * @return 影响行数
     */
    @Insert("INSERT INTO tb_remote_operation_target (operation_id, target_key, target_state, reason_code, updated_at) "
            + "VALUES (#{operationId}, #{targetKey}, #{targetState}, #{reasonCode}, #{updatedAt}) "
            + "ON DUPLICATE KEY UPDATE target_key = target_key")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(RemoteOperationTargetPo po);

    /**
     * 覆盖目标结果
     *
     * @param operationId 操作 ID
     * @param targetKey   目标键
     * @param targetState 目标状态
     * @param reasonCode  目标级原因码
     * @param updatedAt   更新时刻
     * @return 影响行数
     */
    @Update("UPDATE tb_remote_operation_target SET target_state = #{targetState}, reason_code = #{reasonCode}, "
            + "updated_at = #{updatedAt}, modify_time = #{updatedAt}, row_version = row_version + 1 "
            + "WHERE operation_id = #{operationId} AND target_key = #{targetKey}")
    int updateResult(@Param("operationId") String operationId, @Param("targetKey") String targetKey,
                     @Param("targetState") String targetState, @Param("reasonCode") String reasonCode,
                     @Param("updatedAt") LocalDateTime updatedAt);

    /**
     * 查询操作全部目标
     *
     * @param operationId 操作 ID
     * @return 目标列表
     */
    @Select("SELECT " + COLUMNS + " FROM tb_remote_operation_target WHERE operation_id = #{operationId} "
            + "ORDER BY target_key ASC")
    List<RemoteOperationTargetPo> selectByOperationId(@Param("operationId") String operationId);
}
