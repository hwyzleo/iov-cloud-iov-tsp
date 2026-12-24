package net.hwyz.iov.cloud.iov.tsp.service.application.dto.result;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 设置/清除车辆昵称应用结果（IOV-TSP-DSN-CR-028 D028-04）。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateVehicleNicknameResult {

    /**
     * 归一化后的 VIN
     */
    private String vin;

    /**
     * 规范化后的昵称（清除为 null）
     */
    private String vehicleNickname;
}
