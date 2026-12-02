package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * 车端上行命令（{@code vagw.rvo.uplink}，IOV-TSP-DSN-CR-023 §3.6 / §6.4）。
 * <p>
 * 上行 {@code message_kind=EVENT}，TSP <b>不按 kind 拒收</b>，一律按 {@code payloadType} 分派；
 * 无对应 payload 类型 → 记 {@code applied=0} + 契约违背。
 *
 * @author hwyz_leo
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RemoteUplinkCommand {

    /**
     * Envelope message_id（每传输唯一，作为幂等 source_ref）
     */
    private String messageId;

    /**
     * 关联操作 ID（Envelope request_id；车况上报为空）
     */
    private String operationId;

    /**
     * VIN
     */
    private String vin;

    /**
     * payload 类型
     */
    private PayloadType payloadType;

    /**
     * Ack 状态（payloadType=ACK 时有值）
     */
    private AckStatus ackStatus;

    /**
     * 进度阶段（payloadType=PROGRESS 时有值）
     */
    private ProgressPhase progressPhase;

    /**
     * 结果 outcome（payloadType=RESULT 时有值）
     */
    private String outcome;

    /**
     * 车端原始数字码（uint32 → Long 原值保留，禁止透出）
     */
    private Long vehicleReasonCode;

    /**
     * 事实发生时刻
     */
    private Instant occurredAt;

    /**
     * 云端接收时刻
     */
    private Instant receivedAt;

    /**
     * 逐目标结果（RESULT）
     */
    private List<RemoteTargetReport> targets;

    /**
     * 字段集合（RESULT / VEHICLE_STATE_REPORT）
     */
    private List<RemoteFieldReport> fields;

    /**
     * 上行 payload 类型（{@code vehicle.rvo.v1.*}）
     */
    public enum PayloadType {

        /**
         * 车端回执
         */
        REMOTE_OPERATION_ACK,

        /**
         * 车端进度（可选能力）
         */
        REMOTE_OPERATION_PROGRESS,

        /**
         * 车端结果
         */
        REMOTE_OPERATION_RESULT,

        /**
         * 车况上报（不关联操作）
         */
        VEHICLE_STATE_REPORT
    }

    /**
     * Ack 状态
     */
    public enum AckStatus {

        /**
         * 车端收到
         */
        ACCEPTED,

        /**
         * 车端拒绝
         */
        REJECTED,

        /**
         * 车端识别为重复请求（不推进状态）
         */
        DUPLICATE
    }

    /**
     * 进度阶段（可选能力）
     */
    public enum ProgressPhase {

        /**
         * 校验中（仅时间线）
         */
        VALIDATING,

        /**
         * 下发中（仅时间线）
         */
        DISPATCHING,

        /**
         * 执行中
         */
        EXECUTING
    }
}
