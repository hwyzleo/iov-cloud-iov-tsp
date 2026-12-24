package net.hwyz.iov.cloud.iov.tsp.api.vo.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 设置/清除车辆昵称请求（IOV-TSP-DSN-CR-028 D028-04）。
 * <p>
 * 账号仅取自可信上下文，请求体不得传 accountId；
 * vehicleNickname 为 null 或空串表示清除昵称。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateVehicleNicknameRequest {

    /**
     * 车辆 VIN（必填）
     */
    private String vin;

    /**
     * 车辆昵称（null/空串=清除；非空 trim 后 Unicode 码点 ≤20）
     */
    private String vehicleNickname;
}
