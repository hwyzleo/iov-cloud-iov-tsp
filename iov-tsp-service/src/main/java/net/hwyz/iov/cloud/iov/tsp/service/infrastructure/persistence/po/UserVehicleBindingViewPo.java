package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 当前账号 ACTIVE 绑定 + 昵称合并查询结果（IOV-TSP-DSN-CR-028 D028-03）。
 * <p>
 * 仅用于 LEFT JOIN 单条 SQL 的结果承载，不映射独立表。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class UserVehicleBindingViewPo {

    private String vin;

    private String relationId;

    private String role;

    /**
     * 绑定时刻（UTC 墙钟）
     */
    private LocalDateTime boundAt;

    private String vehicleNickname;
}
