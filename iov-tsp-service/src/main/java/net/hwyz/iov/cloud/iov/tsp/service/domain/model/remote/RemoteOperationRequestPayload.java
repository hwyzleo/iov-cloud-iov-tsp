package net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote;

import java.math.BigDecimal;
import java.util.List;

/**
 * 下行操作请求的<b>显式领域载荷</b>（IOV-TSP-DSN-CR-024 §14.4）。
 * <p>
 * Domain/Application 只表达业务语义；Protobuf 生成类型只出现在 Adapter 边界
 * （{@code RemoteEnvelopeCodec} 负责本记录 ↔ {@code vehicle.rvo.v1.RemoteOperationRequest}）。
 * <p>
 * 缺省不填充：{@code action}/{@code positionPercent}/参数缺省时保持 {@code null}，
 * 由车端按业务默认语义执行，不在此补默认值（与幂等摘要口径一致）。
 *
 * @param operationType    操作类型字面量（8 值之一）
 * @param targets          平铺目标（P0 为空）
 * @param parameters       操作级参数容器（不含目标级开度）
 * @param requestedFields  请求字段（仅 STATE_REFRESH）
 * @param capabilityVersion 受理时刻能力目录版本（随每次请求下发）
 * @author hwyz_leo
 */
public record RemoteOperationRequestPayload(String operationType, List<Target> targets, Parameters parameters,
                                            List<String> requestedFields, String capabilityVersion) {

    /**
     * 平铺目标（禁止嵌套参数容器）
     *
     * @param targetKey       目标键
     * @param action          动作字面量（OPEN/CLOSE，可空）
     * @param positionPercent 开度百分比（可空）
     * @author hwyz_leo
     */
    public record Target(String targetKey, String action, Integer positionPercent) {
    }

    /**
     * 操作级参数（唯一参数载体）
     *
     * @param mode                寻车模式（LIGHT_ONLY/HORN_ONLY/LIGHT_AND_HORN，可空）
     * @param durationSeconds     寻车时长秒（可空）
     * @param targetTempCelsius   空调目标温度℃（可空；编码为 0.1℃ 整数）
     * @param zone                空调分区（DRIVER/PASSENGER/ALL，可空）
     * @param durationMinutes     空调时长分钟（可空）
     * @author hwyz_leo
     */
    public record Parameters(String mode, Integer durationSeconds, BigDecimal targetTempCelsius, String zone,
                             Integer durationMinutes) {
    }
}
