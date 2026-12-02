package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import net.hwyz.iov.cloud.framework.mysql.po.BasePo;

import java.time.LocalDateTime;

/**
 * 车辆状态快照写入历史数据对象（IOV-TSP-DSN-CR-023 V22 {@code tb_vehicle_state_snapshot_log}，append-only）。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class VehicleStateSnapshotLogPo extends BasePo {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String vin;

    private String fieldCode;

    private String newValue;

    private String newQuality;

    private String newSource;

    private LocalDateTime newCollectedAt;

    private LocalDateTime receivedAt;

    private String prevValue;

    private LocalDateTime prevCollectedAt;

    private Boolean applied;

    private String ignoreReason;

    private String operationId;
}
