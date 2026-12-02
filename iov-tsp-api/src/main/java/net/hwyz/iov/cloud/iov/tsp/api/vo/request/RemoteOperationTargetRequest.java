package net.hwyz.iov.cloud.iov.tsp.api.vo.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 操作目标（平铺结构，IOV-TSP-DSN-CR-023 §3.2 v0.7/v0.8 冻结，B-01）。
 * <p>
 * 结构固定为 {@code {targetKey, action?, positionPercent?}}；<b>禁止</b>在目标内嵌套
 * {@code parameters}（出现即 401204）。{@code action} 与 {@code positionPercent} 缺省时
 * <b>不补默认值</b>（摘要与报文均不出现，F1 规则 4）。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteOperationTargetRequest {

    /**
     * 目标键，语法 {@code {CAPABILITY}:{PART}}，本期值域仅 WINDOW 段
     */
    private String targetKey;

    /**
     * 动作（字符串字面量 OPEN/CLOSE）；缺省由 operationType 推导，摘要中不出现
     */
    private String action;

    /**
     * 开度百分比（0..100，仅 WINDOW_OPEN 有效）；缺省业务语义 100，摘要中不出现
     */
    private Integer positionPercent;

    /**
     * 非法嵌套容器（仅用于识别并拒绝 {@code targets[].parameters}，恒为 null 才合法）
     */
    private Object parameters;
}
