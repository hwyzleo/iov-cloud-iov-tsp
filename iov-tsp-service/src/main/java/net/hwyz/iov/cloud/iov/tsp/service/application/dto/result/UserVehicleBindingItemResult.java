package net.hwyz.iov.cloud.iov.tsp.service.application.dto.result;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 当前账号 ACTIVE 绑定列表项应用结果（IOV-TSP-DSN-CR-028 D028-03）。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserVehicleBindingItemResult {

    private String vin;

    private String relationId;

    private String role;

    private Instant boundAt;

    private String vehicleNickname;
}
