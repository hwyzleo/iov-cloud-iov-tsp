package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import net.hwyz.iov.cloud.framework.mysql.po.BasePo;

import java.time.LocalDateTime;

/**
 * 逐目标结果数据对象（IOV-TSP-DSN-CR-023 V21 {@code tb_remote_operation_target}）。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationTargetPo extends BasePo {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String operationId;

    private String targetKey;

    private String targetState;

    private String reasonCode;

    private LocalDateTime updatedAt;
}
