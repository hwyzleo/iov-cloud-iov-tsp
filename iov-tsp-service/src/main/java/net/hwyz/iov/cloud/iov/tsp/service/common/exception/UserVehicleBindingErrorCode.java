package net.hwyz.iov.cloud.iov.tsp.service.common.exception;

import lombok.AllArgsConstructor;
import lombok.Getter;
import net.hwyz.iov.cloud.framework.common.exception.ErrorCode;

/**
 * 用户车辆关系业务错误码（IOV-TSP-DSN-CR-017）。
 * <p>
 * 分配在 IOV-TSP 的 401xxx 段：使用 4011xx 子段，避开已退役的设备准入 401001～401016
 * （退役号不复用，历史映射见 SEC-VIAM 的 legacy 码映射）。
 *
 * @author hwyz_leo
 */
@Getter
@AllArgsConstructor
public enum UserVehicleBindingErrorCode implements ErrorCode {

    /**
     * 会话不存在或无效（不区分「查不到」以防枚举）
     */
    SESSION_INVALID("401101", "激活会话无效"),

    /**
     * 会话已过期（服务端 Clock 判定）
     */
    SESSION_EXPIRED("401102", "激活会话已过期"),

    /**
     * 会话已取消/已跳过
     */
    SESSION_CANCELLED("401103", "激活会话已取消"),

    /**
     * 会话已被其他账号认领
     */
    SESSION_CLAIMED("401104", "激活会话已被其他账号占用"),

    /**
     * 车辆事实不存在
     */
    VEHICLE_NOT_FOUND("401105", "车辆不存在或不可用于绑车"),

    /**
     * 资格明确不符（未交付/无账号-车辆关联/角色不符）
     */
    ELIGIBILITY_REJECTED("401106", "绑车资格不符，请按交付人员或客服指引核验"),

    /**
     * 资格无法确定（规则缺失/事实不足/歧义）
     */
    ELIGIBILITY_UNDETERMINED("401107", "绑车资格无法确定，请按交付人员或客服指引核验"),

    /**
     * 依赖不可用（VSO/CMS/VMD）
     */
    DEPENDENCY_UNAVAILABLE("401108", "依赖服务暂不可用，请稍后重试"),

    /**
     * 该 VIN 已存在其他账号的主使用人关系
     */
    RELATION_CONFLICT("401109", "该车辆已存在其他用户的主使用人关系"),

    /**
     * 同幂等键不同请求内容
     */
    IDEMPOTENCY_CONFLICT("401110", "幂等键对应的请求内容不一致"),

    /**
     * 协议未明确同意或修订不匹配
     */
    AGREEMENT_NOT_ACCEPTED("401111", "协议未明确同意或修订不一致"),

    /**
     * 请求参数非法（含可信上下文缺失）
     */
    INVALID_REQUEST("401112", "请求参数非法"),

    /**
     * 回执冲突（同ID不同内容）
     */
    REPORT_CONFLICT("401113", "回执内容冲突"),

    /**
     * 授权回执版本早于已存版本
     */
    AUTHORIZATION_VERSION_CONFLICT("401114", "授权回执版本早于已记录版本"),

    /**
     * 授权项不在批准目录内（整批拒绝，无任何写入；IOV-TSP-DSN-CR-020 D020-03）
     */
    PRIVACY_ITEM_NOT_APPROVED("401118", "授权项未在批准目录内"),

    /**
     * 上报目录版本缺失或与当前目录版本不一致（整批拒绝，无任何写入；车端可重试：重新拉目录后重报）
     */
    CATALOG_VERSION_MISMATCH("401119", "目录版本不一致"),

    /**
     * 指定 relationId 不存在（MPT 人工解绑；IOV-TSP-DSN-CR-021 D021-04）
     */
    USER_VEHICLE_RELATION_NOT_FOUND("401120", "用户车辆关系不存在"),

    /**
     * 关系非 ACTIVE、预期 rowVersion 过期或并发状态冲突（IOV-TSP-DSN-CR-021 D021-04）
     */
    USER_VEHICLE_RELATION_STATE_CONFLICT("401121", "用户车辆关系状态已变更"),

    /**
     * 当前账号无该 VIN 的 ACTIVE 关系时设置/清除昵称（不区分 NOT_BOUND/RELEASED/他人，防枚举；IOV-TSP-DSN-CR-028）
     */
    VEHICLE_NICKNAME_FORBIDDEN("401122", "当前账号无权设置该车辆昵称");

    private final String code;
    private final String message;
}
