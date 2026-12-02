package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 车辆状态测试覆盖数据对象（IOV-TSP-DSN-CR-026 D026-10 §12.3，V23 表）。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VehicleStateTestOverridePo {

    private Long id;

    private String vin;

    private String fieldCode;

    /**
     * 受控表示值（非车端缩放整数）
     */
    private String fieldValue;

    /**
     * VALID/INVALID/UNSUPPORTED/UNKNOWN
     */
    private String quality;

    /**
     * 模拟采集时刻（UTC 墙钟，仅测试语义）
     */
    private LocalDateTime collectedAt;

    /**
     * 测试覆盖写入/修改时刻（UTC 墙钟）
     */
    private LocalDateTime receivedAt;

    private Integer cloudTtlSeconds;

    private String description;

    private LocalDateTime modifyTime;

    private Integer rowVersion;

    private Integer rowValid;
}
