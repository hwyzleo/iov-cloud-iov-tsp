package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import net.hwyz.iov.cloud.framework.mysql.po.BasePo;

import java.time.LocalDateTime;

/**
 * 车辆状态快照当前值数据对象（IOV-TSP-DSN-CR-023 V22 {@code tb_vehicle_state_snapshot}）。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class VehicleStateSnapshotPo extends BasePo {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String vin;

    private String fieldCode;

    private String fieldValue;

    private String valueType;

    private String unit;

    private String quality;

    private String source;

    private LocalDateTime collectedAt;

    private LocalDateTime receivedAt;

    private Long sourceVersion;

    private Integer cloudTtlSeconds;

    private LocalDateTime expiresAt;

    private String snapshotVersion;

    private String reasonCode;

    private Integer rowVersion;
}
