package net.hwyz.iov.cloud.iov.tsp.api.vo.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * MPT 车辆状态测试覆盖请求（IOV-TSP-DSN-CR-026 D026-10 §12.2）。
 * <p>
 * 契约要点：
 * <ul>
 *   <li>{@code fields} 1..33 项（CR-027 起 P0 目录共 33 项），{@code fieldCode} 不重复，一次请求一个 VIN，事务内整批生效；</li>
 *   <li>{@code quality} 仅允许 VALID/INVALID/UNSUPPORTED/UNKNOWN（STALE 由旧 collectedAt + TTL 派生）；</li>
 *   <li>{@code collectedAt} 必须是<b>带 Z/offset</b> 的 ISO-8601 绝对时刻（本类用 String 承载，
 *       由应用层严格解析；不接受 MPT 无偏移展示墙钟）；</li>
 *   <li>{@code value} 为 JSON number/string/null，禁止字符串数字隐式转换。</li>
 * </ul>
 * 任一字段非法则整批拒绝、零写入。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MptVehicleStateTestOverrideRequest {

    /**
     * 测试覆盖字段列表
     */
    private List<Field> fields;

    /**
     * 单字段测试覆盖项
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Field {

        /**
         * 字段目录码（限 29 个 P0 字段）
         */
        private String fieldCode;

        /**
         * 测试值（JSON number/string/null；VALID 必填）
         */
        private Object value;

        /**
         * VALID/INVALID/UNSUPPORTED/UNKNOWN
         */
        private String quality;

        /**
         * 模拟采集时刻（带 Z/offset 的 ISO-8601 绝对时刻；VALID 必填）
         */
        private String collectedAt;
    }
}
