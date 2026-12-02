package net.hwyz.iov.cloud.iov.tsp.api.vo.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 车辆能力目录（IOV-TSP-DSN-CR-023 §3.4）。
 * <p>
 * {@code unsupportedFields} 仅表示「车型枚举但本车不支持」；目录外字段不列出。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteCapabilityVo {

    /**
     * 能力目录版本
     */
    private String version;

    /**
     * 支持的 operationType 字面量
     */
    private List<String> supportedOperations;

    /**
     * 支持字段
     */
    private List<String> supportedFields;

    /**
     * 车型枚举但本车不支持字段
     */
    private List<String> unsupportedFields;
}
