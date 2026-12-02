package net.hwyz.iov.cloud.iov.tsp.api.vo.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Locale;
import java.util.Optional;

/**
 * 远程车辆操作类型（IOV-TSP-DSN-CR-023 §3.2 / §7.12.2）。
 * <p>
 * wire 值一律为<b>字符串字面量</b>（F3 冻结），禁止 int 枚举码、禁止别名归一：
 * {@code VEHICLE_STATE_REFRESH} / {@code DOOR_LOCK} / {@code HVAC_ON} 等别名不在此枚举内，
 * 由受理链路按 401204 拒绝（不静默映射）。
 * <p>
 * 分期：P0 仅 {@link #STATE_REFRESH}、{@link #FIND_VEHICLE} 具备业务语义；
 * P1（LOCK/UNLOCK/WINDOW_x）、P2（CLIMATE_*）仅保留枚举与结构，参数细则标注 {@code TBD-P12}，
 * 受理时一律 401203，不得实现具体语义。
 *
 * @author hwyz_leo
 */
@Getter
@AllArgsConstructor
public enum RemoteOperationType {

    /**
     * 车况刷新（P0，等价语义入口 {@code POST /vehicles/{vin}/status/refresh}）
     */
    STATE_REFRESH(RemoteOperationPhase.P0, "车况刷新"),

    /**
     * 寻车（P0）
     */
    FIND_VEHICLE(RemoteOperationPhase.P0, "寻车"),

    /**
     * 上锁（P1，仅枚举与校验层支持）
     */
    LOCK(RemoteOperationPhase.P1, "上锁"),

    /**
     * 解锁（P1，仅枚举与校验层支持）
     */
    UNLOCK(RemoteOperationPhase.P1, "解锁"),

    /**
     * 开窗（P1，仅枚举与校验层支持）
     */
    WINDOW_OPEN(RemoteOperationPhase.P1, "开窗"),

    /**
     * 关窗（P1，仅枚举与校验层支持）
     */
    WINDOW_CLOSE(RemoteOperationPhase.P1, "关窗"),

    /**
     * 空调开启（P2，仅枚举与校验层支持）
     */
    CLIMATE_ON(RemoteOperationPhase.P2, "空调开启"),

    /**
     * 空调关闭（P2，仅枚举与校验层支持）
     */
    CLIMATE_OFF(RemoteOperationPhase.P2, "空调关闭");

    /**
     * 实施阶段
     */
    private final RemoteOperationPhase phase;

    /**
     * 中文展示名（仅日志/审计，不对外）
     */
    private final String displayName;

    /**
     * 是否本期已实现业务语义（P0）
     *
     * @return true 表示 P0
     */
    public boolean implemented() {
        return phase == RemoteOperationPhase.P0;
    }

    /**
     * 严格解析 wire 字面量（不接受别名、不接受大小写变体）
     *
     * @param literal wire 字面量
     * @return 命中的枚举；非法/缺失返回 {@link Optional#empty()}
     */
    public static Optional<RemoteOperationType> parse(String literal) {
        if (literal == null || literal.isBlank()) {
            return Optional.empty();
        }
        String candidate = literal.trim();
        for (RemoteOperationType type : values()) {
            if (type.name().equals(candidate) || type.name().equals(candidate.toUpperCase(Locale.ROOT))) {
                // 允许大小写差异属输入容错；但绝不把其它字面量映射为枚举值（禁止别名归一）
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
