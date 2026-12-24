package net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * 当前账号 ACTIVE 绑定与昵称合并视图（IOV-TSP-DSN-CR-028 D028-03）。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserVehicleBindingView {

    /**
     * 车辆 VIN
     */
    private String vin;

    /**
     * 关系业务ID
     */
    private String relationId;

    /**
     * 关系角色
     */
    private String role;

    /**
     * 绑定绝对时刻
     */
    private Instant boundAt;

    /**
     * 车辆昵称（未设置时为 null）
     */
    private String vehicleNickname;
}
