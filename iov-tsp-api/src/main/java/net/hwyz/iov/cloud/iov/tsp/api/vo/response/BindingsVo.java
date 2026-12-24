package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 当前账号 ACTIVE 绑定列表项（IOV-TSP-DSN-CR-028 D028-03）。
 * <p>
 * 仅暴露最小字段：vin、relationId、role、boundAt、vehicleNickname；
 * 不含 accountId、rowVersion 或内部审计/资格引用字段。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BindingsVo {

    /**
     * 车辆 VIN（归一后）
     */
    private String vin;

    /**
     * 当前账号有效关系ID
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
