package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Locale;
import java.util.Optional;

/**
 * 目标动作（IOV-TSP-DSN-CR-023 §3.2，F3 冻结为字符串字面量）。
 * <p>
 * 缺省由 {@code operationType} 推导（{@code WINDOW_OPEN}→{@code OPEN}、
 * {@code WINDOW_CLOSE}→{@code CLOSE}），但<b>缺省值不写入幂等摘要与报文</b>（F1 规则 4）。
 *
 * @author hwyz_leo
 */
@Getter
@AllArgsConstructor
public enum RemoteOperationTargetAction {

    /**
     * 开启
     */
    OPEN(RemoteOperationType.WINDOW_OPEN),

    /**
     * 关闭
     */
    CLOSE(RemoteOperationType.WINDOW_CLOSE);

    /**
     * 可推导该动作的操作类型
     */
    private final RemoteOperationType derivedFrom;

    /**
     * 严格解析 wire 字面量
     *
     * @param literal wire 字面量
     * @return 命中的枚举；非法返回 empty
     */
    public static Optional<RemoteOperationTargetAction> parse(String literal) {
        if (literal == null || literal.isBlank()) {
            return Optional.empty();
        }
        String candidate = literal.trim().toUpperCase(Locale.ROOT);
        for (RemoteOperationTargetAction action : values()) {
            if (action.name().equals(candidate)) {
                return Optional.of(action);
            }
        }
        return Optional.empty();
    }
}
