package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

/**
 * 字段值类型（IOV-TSP-DSN-CR-023 §3.4）。
 *
 * @author hwyz_leo
 */
public enum VehicleFieldValueType {

    /**
     * 受控字符串枚举
     */
    ENUM,

    /**
     * 整数
     */
    INT,

    /**
     * 定点小数（对外一位小数，如摄氏度）
     */
    DECIMAL,

    /**
     * 布尔
     */
    BOOLEAN,

    /**
     * 字符串
     */
    STRING
}
