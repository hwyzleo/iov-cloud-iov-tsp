package net.hwyz.iov.cloud.iov.tsp.service.domain.model.activation;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * 用户车辆昵称偏好（IOV-TSP-DSN-CR-028 D028-01）。
 * <p>
 * 昵称偏好是关系之上的可选数据，独立于用户—车辆关系表；解绑不删除偏好行。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserVehiclePreference {

    private Long id;

    /**
     * 可信账号标识
     */
    private String accountId;

    /**
     * 车辆 VIN（归一后大写）
     */
    private String vin;

    /**
     * 车辆昵称（规范化后；null 表示无昵称）
     */
    private String vehicleNickname;

    /**
     * 最近修改时刻（UTC 绝对时刻）
     */
    private Instant modifyTime;

    /**
     * 最近修改人（可信账号）
     */
    private String modifyBy;

    private Integer rowVersion;
}
