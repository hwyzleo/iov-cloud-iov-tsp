package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper;

import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.RemoteOperationEventPo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 事实账本 DAO（IOV-TSP-DSN-CR-023 §5.3）。
 * <p>
 * 唯一键 {@code uk_roe_source_ref (operation_id, source, source_ref)} 实现幂等：
 * 重复回执插入失败即丢弃（由仓储层捕获 {@code DuplicateKeyException} 返回 false）。
 *
 * @author hwyz_leo
 */
@Mapper
public interface RemoteOperationEventMapper {

    String COLUMNS = "id, operation_id AS operationId, event_seq AS eventSeq, event_type AS eventType, source, "
            + "source_ref AS sourceRef, occurred_at AS occurredAt, received_at AS receivedAt, applied, "
            + "ignore_reason AS ignoreReason, payload_digest AS payloadDigest, payload_excerpt AS payloadExcerpt";

    /**
     * 新增事件
     *
     * @param po 事件
     * @return 影响行数
     */
    @Insert("INSERT INTO tb_remote_operation_event (operation_id, event_seq, event_type, source, source_ref, "
            + "occurred_at, received_at, applied, ignore_reason, payload_digest, payload_excerpt) "
            + "VALUES (#{operationId}, #{eventSeq}, #{eventType}, #{source}, #{sourceRef}, #{occurredAt}, "
            + "#{receivedAt}, #{applied}, #{ignoreReason}, #{payloadDigest}, #{payloadExcerpt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(RemoteOperationEventPo po);

    /**
     * 下一个操作内事件序号（并发下仅影响排序，唯一键仍是幂等依据）
     *
     * @param operationId 操作 ID
     * @return 序号
     */
    @Select("SELECT COALESCE(MAX(event_seq), 0) + 1 FROM tb_remote_operation_event WHERE operation_id = #{operationId}")
    long nextEventSeq(@Param("operationId") String operationId);

    /**
     * 是否已存在同一来源事实（幂等前置判定，避免重复应用状态迁移）
     *
     * @param operationId 操作 ID
     * @param source      来源
     * @param sourceRef   来源引用
     * @return true 表示已存在
     */
    @Select("SELECT COUNT(1) FROM tb_remote_operation_event WHERE operation_id = #{operationId} "
            + "AND source = #{source} AND source_ref = #{sourceRef}")
    int countBySourceRef(@Param("operationId") String operationId, @Param("source") String source,
                         @Param("sourceRef") String sourceRef);

    /**
     * 查询操作内事件
     *
     * @param operationId 操作 ID
     * @return 事件列表
     */
    @Select("SELECT " + COLUMNS + " FROM tb_remote_operation_event WHERE operation_id = #{operationId} "
            + "ORDER BY event_seq ASC, id ASC")
    List<RemoteOperationEventPo> selectByOperationId(@Param("operationId") String operationId);
}
