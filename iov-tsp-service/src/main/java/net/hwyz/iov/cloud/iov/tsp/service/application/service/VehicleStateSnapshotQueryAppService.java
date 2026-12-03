package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.RemoteVehicleFieldCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleLinkStatus;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality;
import net.hwyz.iov.cloud.iov.tsp.api.vo.enums.VehicleFieldQuality.FieldReasonCode;
import net.hwyz.iov.cloud.iov.tsp.api.vo.response.RemoteCapabilityVo;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateFieldResult;
import net.hwyz.iov.cloud.iov.tsp.service.application.dto.result.VehicleStateSnapshotResult;
import net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateField;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.VehicleStateTestOverride;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateSnapshotRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.repository.VehicleStateTestOverrideRepository;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.FieldValueCodec;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteCapabilityCatalogPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleFieldDictionary;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleFieldValueDomain;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleLinkStatusPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateSnapshotPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateTestOverridePolicy;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 共享快照读模型（IOV-TSP-DSN-CR-026 D026-04 §4.1 / D026-10 §12.4）。
 * <p>
 * <b>单一事实、两个使用入口</b>：手机端 {@code status} 与 MPT 快照查询/编辑/清除全部委托本服务，
 * 禁止各自复制 {@code overallQuality/expiresAt/STALE} 算法。本服务只做只读组装：
 * <ul>
 *   <li>不创建远程操作、不下发、不唤醒、不触发 UMR、不写 Redis 事实；</li>
 *   <li>返回 UTC 内部结果，不做展示时区和隐私/权限投影（分别由 Adapter 与手机端入口完成）；</li>
 *   <li>测试覆盖仅在 {@code test-override-enabled=true} 时按 VIN 合并，关闭时<b>不查询</b> V23；</li>
 *   <li>覆盖合并只在内存发生，绝不回写 V22 原始主表/日志，也不改真实车端质量。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
@Slf4j
@Service
public class VehicleStateSnapshotQueryAppService {

    private final TspRemoteOperationProperties properties;
    private final RemoteCapabilityCatalogPolicy capabilityPolicy;
    private final VehicleFieldDictionary dictionary;
    private final FieldValueCodec codec;
    private final VehicleStateSnapshotPolicy snapshotPolicy;
    private final VehicleStateTestOverridePolicy testOverridePolicy;
    private final VehicleLinkStatusPolicy linkStatusPolicy;
    private final VehicleStateSnapshotRepository snapshotRepository;
    private final VehicleStateTestOverrideRepository testOverrideRepository;
    private final RemoteOperationClock clock;

    /**
     * 唯一构造器（Spring 注入点：本类不得再有第二构造器，否则容器会因无法选构造器而启动失败）。
     *
     * @param properties 远程操作配置
     * @param capabilityPolicy 能力目录策略
     * @param dictionary 字段字典
     * @param codec 编解码
     * @param snapshotPolicy 快照写入/质量策略
     * @param testOverridePolicy 测试覆盖策略
     * @param snapshotRepository 快照仓储
     * @param testOverrideRepository 测试覆盖仓储
     * @param clock 服务端时钟
     */
    public VehicleStateSnapshotQueryAppService(TspRemoteOperationProperties properties,
                                               RemoteCapabilityCatalogPolicy capabilityPolicy,
                                               VehicleFieldDictionary dictionary, FieldValueCodec codec,
                                               VehicleStateSnapshotPolicy snapshotPolicy,
                                               VehicleStateTestOverridePolicy testOverridePolicy,
                                               VehicleStateSnapshotRepository snapshotRepository,
                                               VehicleStateTestOverrideRepository testOverrideRepository,
                                               RemoteOperationClock clock) {
        this.properties = properties;
        this.capabilityPolicy = capabilityPolicy;
        this.dictionary = dictionary;
        this.codec = codec;
        this.snapshotPolicy = snapshotPolicy;
        this.testOverridePolicy = testOverridePolicy;
        // CR-027：连接状态策略由窗口配置装配（无状态，纯函数）
        this.linkStatusPolicy = new VehicleLinkStatusPolicy(properties.getSnapshot().getLinkOnlineWindow());
        this.snapshotRepository = snapshotRepository;
        this.testOverrideRepository = testOverrideRepository;
        this.clock = clock;
    }

    /**
     * 读取有效快照读模型（UTC 事实，未做隐私裁剪）。
     *
     * @param vin 归一 VIN
     * @return 有效快照结果
     */
    public VehicleStateSnapshotResult read(String vin) {
        Instant now = clock.now();
        List<VehicleStateField> stored = snapshotRepository.findByVin(vin);
        Map<String, VehicleStateField> storedByCode = new LinkedHashMap<>();
        stored.stream().sorted(Comparator.comparing(VehicleStateField::getFieldCode))
                .forEach(field -> storedByCode.put(field.getFieldCode(), field));

        boolean overrideEnabled = properties.getSnapshot().isTestOverrideEnabled();
        // 开关关闭时不得查询/合并 V23（已有覆盖数据立即失效但保留）
        List<VehicleStateTestOverride> overrides = overrideEnabled
                ? testOverrideRepository.findByVin(vin) : List.of();
        Map<String, VehicleStateField> effectiveByCode = new LinkedHashMap<>(storedByCode);
        for (VehicleStateTestOverride override : overrides) {
            effectiveByCode.put(override.getFieldCode(), testOverridePolicy.toEffectiveField(override, now));
        }
        List<VehicleStateField> effective = new ArrayList<>(effectiveByCode.values());

        List<String> codes = fieldCodes(storedByCode);
        String baseVersion = stored.isEmpty() ? null
                : Optional.ofNullable(stored.get(0).getSnapshotVersion())
                .orElse(snapshotPolicy.snapshotVersion(vin, stored, now));
        String effectiveVersion = testOverridePolicy.effectiveVersion(vin, baseVersion, overrides);

        List<VehicleStateFieldResult> fieldResults = new ArrayList<>(codes.size());
        for (String fieldCode : codes) {
            fieldResults.add(toFieldResult(fieldCode, effectiveByCode.get(fieldCode), now));
        }
        // CR-027 D027-02：连接状态只按「真实快照」receivedAt 派生，覆盖行的编辑时刻不得冒充上报
        Instant lastReportedAt = linkStatusPolicy.lastReportedAt(stored).orElse(null);
        VehicleLinkStatus linkStatus = linkStatusPolicy.linkStatus(lastReportedAt, now);
        return VehicleStateSnapshotResult.builder()
                .vin(vin)
                .snapshotAt(snapshotPolicy.snapshotAt(effective).orElse(null))
                .oldestCollectedAt(snapshotPolicy.oldestCollectedAt(effective).orElse(null))
                .overallQuality(snapshotPolicy.overallQuality(effective, capabilityPolicy.requiredFields(), now))
                .isRealtime(false)
                .snapshotVersion(effectiveVersion)
                .linkStatus(linkStatus)
                .lastReportedAt(lastReportedAt)
                .capabilities(capabilities())
                .fields(fieldResults)
                .testOverrideEnabled(overrideEnabled)
                .testOverrideActive(!overrides.isEmpty())
                .build();
    }

    /**
     * 位置隐私投影（IOV-TSP-DSN-CR-026 D026-05，仅手机端调用）。
     * <p>
     * 只重置位置四字段的 {@code value/source/时间} 与原因码，保留 {@code fieldCode/valueType/unit}
     * 与字段条目；{@code overallQuality/snapshotAt/oldestCollectedAt/snapshotVersion} 基于裁剪前的
     * 车端事实计算，<b>不随授权变化</b>，且不落库、不写快照日志。
     *
     * @param result         读模型结果
     * @param locationVisible 当前关系周期内 {@code GPS_LOCATION=GRANTED}
     * @return 投影后的结果（未授权时四字段为 {@code PRIVACY_NOT_GRANTED}）
     */
    public VehicleStateSnapshotResult withLocationPrivacy(VehicleStateSnapshotResult result, boolean locationVisible) {
        if (result == null || locationVisible) {
            return result;
        }
        List<VehicleStateFieldResult> projected = result.getFields().stream()
                .map(field -> VehicleFieldValueDomain.isLocationField(field.getFieldCode())
                        ? privacyMasked(field) : field)
                .toList();
        return VehicleStateSnapshotResult.builder()
                .vin(result.getVin())
                .snapshotAt(result.getSnapshotAt())
                .oldestCollectedAt(result.getOldestCollectedAt())
                .overallQuality(result.getOverallQuality())
                .isRealtime(result.getIsRealtime())
                .snapshotVersion(result.getSnapshotVersion())
                .linkStatus(result.getLinkStatus())
                .lastReportedAt(result.getLastReportedAt())
                .capabilities(result.getCapabilities())
                .fields(projected)
                .testOverrideEnabled(result.getTestOverrideEnabled())
                .testOverrideActive(result.getTestOverrideActive())
                .build();
    }

    /**
     * 本次读模型是否返回了位置事实（MPT 审计 {@code reason} 判据；不含任何位置值）。
     *
     * @param result 读模型结果
     * @return true 表示四个位置字段中至少一个带有效值
     */
    public boolean locationReturned(VehicleStateSnapshotResult result) {
        if (result == null || result.getFields() == null) {
            return false;
        }
        return result.getFields().stream()
                .filter(field -> VehicleFieldValueDomain.isLocationField(field.getFieldCode()))
                .anyMatch(field -> field.getValue() != null);
    }

    /**
     * 字段集合：支持字段 + 车型不支持字段 + 已落库且属于目录的字段（确定性顺序、去重）。
     *
     * @param storedByCode 已落库字段
     * @return 字段码列表
     */
    public List<String> fieldCodes(Map<String, VehicleStateField> storedByCode) {
        Set<String> codes = new LinkedHashSet<>(capabilityPolicy.supportedFields());
        capabilityPolicy.unsupportedFields().stream().filter(code -> !codes.contains(code)).forEach(codes::add);
        storedByCode.keySet().stream().filter(code -> !codes.contains(code) && dictionary.inDirectory(code))
                .forEach(codes::add);
        return List.copyOf(codes);
    }

    private RemoteCapabilityVo capabilities() {
        return RemoteCapabilityVo.builder()
                .version(capabilityPolicy.catalog().version())
                .supportedOperations(capabilityPolicy.supportedOperations())
                .supportedFields(capabilityPolicy.supportedFields())
                .unsupportedFields(capabilityPolicy.unsupportedFields())
                .build();
    }

    private VehicleStateFieldResult toFieldResult(String fieldCode, VehicleStateField field, Instant now) {
        Optional<RemoteVehicleFieldCode> code = dictionary.lookup(fieldCode);
        if (field == null) {
            boolean unsupported = capabilityPolicy.unsupportedFields().contains(fieldCode);
            return VehicleStateFieldResult.builder()
                    .fieldCode(fieldCode)
                    .value(null)
                    .valueType(code.map(RemoteVehicleFieldCode::getValueType).orElse(null))
                    .unit(code.map(RemoteVehicleFieldCode::getUnit).orElse(null))
                    .quality(unsupported ? VehicleFieldQuality.UNSUPPORTED : VehicleFieldQuality.UNKNOWN)
                    .source(null)
                    .reasonCode(unsupported ? FieldReasonCode.NOT_SUPPORTED.name()
                            : FieldReasonCode.NOT_YET_REPORTED.name())
                    .build();
        }
        return VehicleStateFieldResult.builder()
                .fieldCode(fieldCode)
                .value(code.map(fieldCodeEnum -> codec.decode(fieldCodeEnum, field.getValue()))
                        .orElse(field.getValue()))
                .valueType(code.map(RemoteVehicleFieldCode::getValueType).orElse(field.getValueType()))
                .unit(code.map(RemoteVehicleFieldCode::getUnit).orElse(field.getUnit()))
                .quality(snapshotPolicy.displayQuality(field, now))
                .source(field.getSource())
                .collectedAt(field.getCollectedAt())
                .receivedAt(field.getReceivedAt())
                .expiresAt(field.getExpiresAt())
                .reasonCode(snapshotPolicy.displayReasonCode(field, now))
                .build();
    }

    private VehicleStateFieldResult privacyMasked(VehicleStateFieldResult field) {
        return VehicleStateFieldResult.builder()
                .fieldCode(field.getFieldCode())
                .value(null)
                .valueType(field.getValueType())
                .unit(field.getUnit())
                .quality(VehicleFieldQuality.UNKNOWN)
                .source(null)
                .collectedAt(null)
                .receivedAt(null)
                .expiresAt(null)
                .reasonCode(FieldReasonCode.PRIVACY_NOT_GRANTED.name())
                .build();
    }
}
