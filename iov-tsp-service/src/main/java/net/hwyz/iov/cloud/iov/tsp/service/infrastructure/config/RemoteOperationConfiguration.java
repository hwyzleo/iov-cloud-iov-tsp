package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteCapabilityCatalog;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.FieldValueCodec;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteCapabilityCatalogPolicy;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteOperationRequestValidator;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleFieldDictionary;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleReasonCodeMapper;
import net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateSnapshotPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 远程车辆操作装配与启动期校验（IOV-TSP-DSN-CR-023 §12.2 fail-fast）。
 * <p>
 * 配置非法一律抛 {@link IllegalStateException} 使应用启动失败，不带病对外服务：
 * <ul>
 *   <li>{@code field-ttl < min-field-ttl} → 启动失败（云端 TTL 下限保护）；</li>
 *   <li>{@code dispatch.topic != tsp.rvo.downlink} 或出现禁用名 {@code iov.vagw.down.rvo} → 启动失败；</li>
 *   <li>{@code wake.request-topic != tsp.rvo.wake}、{@code session-fact.event-enabled=true} → 启动失败；</li>
 *   <li>限流阈值 ≤0（enabled 时）→ 启动失败；</li>
 *   <li>码表缺 {@code 2002/9002/9003} 或出现非精确码值 → 启动失败；</li>
 *   <li>能力目录为空/版本为空/未知枚举/重复 → 启动失败。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class RemoteOperationConfiguration {

    private static final String EXPECTED_DISPATCH_TOPIC = "tsp.rvo.downlink";

    private static final String FORBIDDEN_DISPATCH_TOPIC = "iov.vagw.down.rvo";

    private static final String EXPECTED_WAKE_TOPIC = "tsp.rvo.wake";

    private final TspRemoteOperationProperties properties;

    /**
     * 启动期配置守卫
     */
    @PostConstruct
    public void validate() {
        TspRemoteOperationProperties.Snapshot snapshot = properties.getSnapshot();
        if (snapshot.getFieldTtl().compareTo(snapshot.getMinFieldTtl()) < 0) {
            throw new IllegalStateException("tsp.remote-operation.snapshot.field-ttl (" + snapshot.getFieldTtl()
                    + ") must be >= min-field-ttl (" + snapshot.getMinFieldTtl() + ")");
        }
        String topic = properties.getDispatch().getTopic();
        if (!EXPECTED_DISPATCH_TOPIC.equals(topic)) {
            throw new IllegalStateException("tsp.remote-operation.dispatch.topic must be "
                    + EXPECTED_DISPATCH_TOPIC + ", but was " + topic);
        }
        if (FORBIDDEN_DISPATCH_TOPIC.equals(topic)) {
            throw new IllegalStateException("tsp.remote-operation.dispatch.topic " + FORBIDDEN_DISPATCH_TOPIC
                    + " is forbidden (directory-out old naming)");
        }
        if (!EXPECTED_WAKE_TOPIC.equals(properties.getWake().getRequestTopic())) {
            throw new IllegalStateException("tsp.remote-operation.wake.request-topic must be " + EXPECTED_WAKE_TOPIC);
        }
        if (properties.getSessionFact().isEventEnabled()) {
            throw new IllegalStateException("tsp.remote-operation.session-fact.event-enabled must be false in this CR");
        }
        if (properties.getResult().isReasonCodesConfigured()) {
            VehicleReasonCodeMapper.validateConfiguredTable(properties.getResult().getReasonCodes());
        } else {
            // 内置冻结码表已包含 2002/9002/9003；仅提示运维显式配置（§12.2 建议项）
            log.warn("tsp.remote-operation.result.reason-codes 未配置，使用内置冻结码表（含 2002/9002/9003）");
        }
        TspRemoteOperationProperties.RateLimit rateLimit = properties.getRateLimit();
        if (rateLimit.isEnabled() && (rateLimit.getCreateLimit() <= 0 || rateLimit.getQueryLimit() <= 0)) {
            throw new IllegalStateException("tsp.remote-operation.rate-limit limits must be > 0 when enabled");
        }
        if (properties.getFieldDictionary().getVersion() == null
                || properties.getFieldDictionary().getVersion().isBlank()) {
            throw new IllegalStateException("tsp.remote-operation.field-dictionary.version must not be blank");
        }
        log.info("远程车辆操作配置校验通过: capability={}, fieldDictionary={}, fieldTtl={}, createLimit={}, queryLimit={}, "
                        + "testOverrideEnabled={}",
                properties.getCapability().getVersion(), properties.getFieldDictionary().getVersion(),
                snapshot.getFieldTtl(), rateLimit.getCreateLimit(), rateLimit.getQueryLimit(),
                snapshot.isTestOverrideEnabled());
        if (snapshot.isTestOverrideEnabled()) {
            log.warn("测试覆盖已启用（snapshot.test-override-enabled=true）：仅允许在开发/测试环境使用，"
                    + "生产必须保持 false（IOV-TSP-DSN-CR-026 §12.6）");
        }
    }

    /**
     * 字段字典
     *
     * @return 字典
     */
    @Bean
    public VehicleFieldDictionary vehicleFieldDictionary() {
        return new VehicleFieldDictionary(properties.getFieldDictionary().getVersion());
    }

    /**
     * 能力目录策略（含 fail-fast 目录校验）
     *
     * @param dictionary 字段字典
     * @return 策略
     */
    @Bean
    public RemoteCapabilityCatalogPolicy remoteCapabilityCatalogPolicy(VehicleFieldDictionary dictionary) {
        RemoteCapabilityCatalog raw = new RemoteCapabilityCatalog(
                properties.getCapability().getVersion(),
                List.copyOf(properties.getCapability().getDefaultOperations()),
                List.copyOf(properties.getCapability().getDefaultFields()),
                List.copyOf(properties.getCapability().getUnsupportedFields()),
                List.copyOf(properties.getCapability().getRequiredFields()),
                properties.getFieldDictionary().getVersion());
        return new RemoteCapabilityCatalogPolicy(raw, dictionary);
    }

    /**
     * 远程操作时钟（超时矩阵与 TTL 派生统一使用服务端 Clock）
     *
     * @return 时钟
     */
    @Bean
    public net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock remoteControlClock() {
        return new net.hwyz.iov.cloud.iov.tsp.service.common.util.RemoteOperationClock();
    }

    /**
     * 九态状态机
     *
     * @param mapper 车端码表映射器
     * @return 状态机
     */
    @Bean
    public net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteOperationStateMachine remoteOperationStateMachine(
            VehicleReasonCodeMapper mapper) {
        return new net.hwyz.iov.cloud.iov.tsp.service.domain.service.RemoteOperationStateMachine(mapper);
    }

    /**
     * 车端码表映射器
     *
     * @return 映射器
     */
    @Bean
    public VehicleReasonCodeMapper vehicleReasonCodeMapper() {
        TspRemoteOperationProperties.Result result = properties.getResult();
        return result.isReasonCodesConfigured()
                ? VehicleReasonCodeMapper.fromConfiguredTable(result.getReasonCodes())
                : new VehicleReasonCodeMapper();
    }

    /**
     * 快照写入策略
     *
     * @param dictionary 字段字典
     * @return 策略
     */
    @Bean
    public VehicleStateSnapshotPolicy vehicleStateSnapshotPolicy(VehicleFieldDictionary dictionary) {
        return new VehicleStateSnapshotPolicy(dictionary, properties.getSnapshot().getClockSkewTolerance());
    }

    /**
     * 字段编解码
     *
     * @return 编解码器
     */
    @Bean
    public FieldValueCodec fieldValueCodec() {
        return new FieldValueCodec();
    }

    /**
     * 测试覆盖策略（IOV-TSP-DSN-CR-026 D026-10：整批纯校验、有效字段构造、有效版本）
     *
     * @param dictionary       字段字典
     * @param capabilityPolicy 能力目录策略
     * @return 策略
     */
    @Bean
    public net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateTestOverridePolicy
    vehicleStateTestOverridePolicy(VehicleFieldDictionary dictionary,
                                   RemoteCapabilityCatalogPolicy capabilityPolicy) {
        return new net.hwyz.iov.cloud.iov.tsp.service.domain.service.VehicleStateTestOverridePolicy(
                dictionary, capabilityPolicy, properties.getSnapshot().getClockSkewTolerance());
    }

    /**
     * 受理参数校验器
     *
     * @param capabilityPolicy 能力目录策略
     * @return 校验器
     */
    @Bean
    public RemoteOperationRequestValidator remoteOperationRequestValidator(
            RemoteCapabilityCatalogPolicy capabilityPolicy) {
        return new RemoteOperationRequestValidator(capabilityPolicy,
                properties.getApi().getMaxTargets(), properties.getApi().getMaxRequestedFields());
    }
}
