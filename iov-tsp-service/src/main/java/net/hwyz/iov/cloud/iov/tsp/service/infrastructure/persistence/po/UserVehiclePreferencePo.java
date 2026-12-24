package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import net.hwyz.iov.cloud.framework.mysql.po.BasePo;

/**
 * 用户车辆昵称偏好数据对象（IOV-TSP-DSN-CR-028 V24）。
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class UserVehiclePreferencePo extends BasePo {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String accountId;

    private String vin;

    /**
     * 规范化后的车辆昵称（null 表示无昵称）
     */
    private String vehicleNickname;
}
