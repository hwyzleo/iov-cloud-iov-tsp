package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 远程车辆操作配置（IOV-TSP-DSN-CR-023 §12.2 {@code tsp.remote-operation}）。
 * <p>
 * 硬约束（启动期校验，见 {@link RemoteOperationConfiguration}）：
 * <ul>
 *   <li>{@code snapshot.field-ttl} 必须 ≥ {@code snapshot.min-field-ttl}（下限 ≈2× 车端 10s 上报周期）；</li>
 *   <li>{@code dispatch.topic} 必须为 {@code tsp.rvo.downlink}，出现 {@code iov.vagw.down.rvo} → 启动失败；</li>
 *   <li>{@code wake.request-topic} 必须为 {@code tsp.rvo.wake}；{@code session-fact.event-enabled} 必须为 false；</li>
 *   <li>{@code rate-limit} 阈值 ≤0 → 启动失败（禁用限流须用 {@code enabled=false}）；</li>
 *   <li>能力目录与字段字典版本不得为空。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "tsp.remote-operation")
public class TspRemoteOperationProperties {

    /**
     * 模块总开关（false → 4 端点 401206，不新建操作、不下发）
     */
    private boolean enabled = true;

    /**
     * API 参数
     */
    private Api api = new Api();

    /**
     * 操作生命周期超时
     */
    private Operation operation = new Operation();

    /**
     * 唤醒通道
     */
    private Wake wake = new Wake();

    /**
     * 会话/连接事实
     */
    private SessionFact sessionFact = new SessionFact();

    /**
     * 下行投递
     */
    private Dispatch dispatch = new Dispatch();

    /**
     * 结果与码表
     */
    private Result result = new Result();

    /**
     * 车端字段字典
     */
    private FieldDictionary fieldDictionary = new FieldDictionary();

    /**
     * 能力目录
     */
    private Capability capability = new Capability();

    /**
     * 快照（云端展示 TTL）
     */
    private Snapshot snapshot = new Snapshot();

    /**
     * 限流
     */
    private RateLimit rateLimit = new RateLimit();

    /**
     * 结果触达（UMR，v0.10 本期接入；默认开启）
     */
    private Push push = new Push();

    /**
     * API 参数
     */
    @Getter
    @Setter
    public static class Api {

        /**
         * 幂等保留期（operation.ttl + PT24H）
         */
        private Duration idempotencyRetention = Duration.ofDays(1).plus(Duration.ofMinutes(3));

        /**
         * targets 上限
         */
        private int maxTargets = 8;

        /**
         * requestedFields 上限
         */
        private int maxRequestedFields = 40;
    }

    /**
     * 操作生命周期
     */
    @Getter
    @Setter
    public static class Operation {

        /**
         * 操作整体有效期（同时写入 Envelope expire_at_ms）
         */
        private Duration ttl = Duration.ofMinutes(3);

        /**
         * 技术投递接管超时
         */
        private Duration dispatchTimeout = Duration.ofSeconds(15);

        /**
         * 车端 Ack 超时（仅告警，不判终态）
         */
        private Duration ackTimeout = Duration.ofSeconds(30);

        /**
         * 车端结果超时
         */
        private Duration resultTimeout = Duration.ofSeconds(60);

        /**
         * 唤醒等待超时
         */
        private Duration wakeWaitTimeout = Duration.ofSeconds(45);

        /**
         * 同操作自动重试次数（P0 恒 0）
         */
        private int retryLimit = 0;

        /**
         * 结算扫描批大小
         */
        private int settleScanBatchSize = 200;

        /**
         * 结算扫描间隔
         */
        private long settleScanIntervalMs = 5000L;
    }

    /**
     * 唤醒通道（默认关闭，接线即桩）
     */
    @Getter
    @Setter
    public static class Wake {

        /**
         * 是否启用真实唤醒通道（false → 离线直接 FAILED(WAKE_NOT_SUPPORTED)）
         */
        private boolean enabled = false;

        /**
         * 适配器类型（STUB | KAFKA）
         */
        private String adapter = "STUB";

        /**
         * 唤醒请求 Topic（TSP 生产）
         */
        private String requestTopic = "tsp.rvo.wake";

        /**
         * 唤醒事实 Topic（VAGW 生产）
         */
        private String factTopic = "vagw.rvo.wake";

        /**
         * 默认等待秒数
         */
        private int defaultTimeoutSeconds = 45;

        /**
         * 合并窗口
         */
        private long mergeWindowMs = 3000L;

        /**
         * 幂等 TTL
         */
        private Duration idempotencyTtl = Duration.ofMinutes(10);
    }

    /**
     * 会话事实（本期唯一判据为 REST 轮询）
     */
    @Getter
    @Setter
    public static class SessionFact {

        /**
         * 适配器类型（VAGW = 真实调用 {@code GET /v1/vehicles/{vin}/status}；STUB = 恒 UNKNOWN）
         */
        private String adapter = "STUB";

        /**
         * VAGW 基础地址（空 → 走服务发现 {@code edd-vagw}）
         */
        private String vagwBaseUrl = "";

        /**
         * 模式（POLL 为唯一判据）
         */
        private String mode = "POLL";

        /**
         * 是否消费 {@code vagw.session.recovered}（本期必须 false）
         */
        private boolean eventEnabled = false;

        /**
         * VAGW 状态接口路径（查询面/过渡）
         */
        private String vagwStatusPath = "/v1/vehicles/{vin}/status";

        /**
         * 轮询间隔
         */
        private Duration pollInterval = Duration.ofSeconds(3);

        /**
         * 单次查询超时
         */
        private Duration timeout = Duration.ofSeconds(2);
    }

    /**
     * 下行投递
     */
    @Getter
    @Setter
    public static class Dispatch {

        /**
         * 适配器类型（KAFKA | STUB）；KAFKA 生产 {@code tsp.rvo.downlink}
         */
        private String adapter = "KAFKA";

        /**
         * 发送等待超时（毫秒；超时即视为本次未接管，不伪造成功）
         */
        private long sendTimeoutMs = 2000L;

        /**
         * 下行 Topic（生产者前缀制）
         */
        private String topic = "tsp.rvo.downlink";

        /**
         * 分区键字段
         */
        private String key = "vin";

        /**
         * Envelope service
         */
        private String service = "vehicle.rvo";

        /**
         * Envelope protocol_version
         */
        private String protocolVersion = "rvo-v1";
    }

    /**
     * 结果与码表
     */
    @Getter
    @Setter
    public static class Result {

        /**
         * 精确码表（键=车端数字码字符串，值=受控码名；禁止码段区间）
         */
        private Map<String, String> reasonCodes = new LinkedHashMap<>();

        /**
         * 上行消费开关（回滚：须同时停用受理）
         */
        private boolean ingressEnabled = true;

        /**
         * 上行消费组（三个 Topic 共用）
         */
        private String groupId = "iov-tsp-remote-operation";

        /**
         * 车端上行单流 Topic
         */
        private String uplinkTopic = "vagw.rvo.uplink";

        /**
         * 技术投递事实 Topic
         */
        private String deliveryTopic = "vagw.rvo.delivery";

        /**
         * 是否显式配置了码表
         *
         * @return true 表示已配置（需严格校验）
         */
        public boolean isReasonCodesConfigured() {
            return reasonCodes != null && !reasonCodes.isEmpty();
        }
    }

    /**
     * 车端字段字典
     */
    @Getter
    @Setter
    public static class FieldDictionary {

        /**
         * 字典版本（vss-fields-1 → CR-026 vss-fields-2 → CR-027 起 vss-fields-3）
         */
        private String version = "vss-fields-3";
    }

    /**
     * 能力目录
     */
    @Getter
    @Setter
    public static class Capability {

        /**
         * 目录版本（cap-v1 → CR-026 cap-v2 → CR-027 起 cap-v3）
         */
        private String version = "cap-v3";

        /**
         * 默认支持操作（P0）
         */
        private List<String> defaultOperations = new ArrayList<>(List.of("STATE_REFRESH", "FIND_VEHICLE"));

        /**
         * 默认支持字段（P0，CR-027 起 33 项：CR-026 的 29 项 + 座舱温度解冻 + 车外温度 + 内外 AQI；P2 空调状态/目标温度不加入）
         */
        private List<String> defaultFields = new ArrayList<>(List.of("LOCK_STATE",
                "WINDOW_FRONT_LEFT_POSITION", "WINDOW_FRONT_RIGHT_POSITION",
                "WINDOW_REAR_LEFT_POSITION", "WINDOW_REAR_RIGHT_POSITION",
                "BATTERY_SOC", "FUEL_LEVEL_PERCENT", "TOTAL_RANGE", "EV_RANGE",
                "DOOR_FRONT_LEFT_LOCK_STATE", "DOOR_FRONT_RIGHT_LOCK_STATE",
                "DOOR_REAR_LEFT_LOCK_STATE", "DOOR_REAR_RIGHT_LOCK_STATE",
                "DRIVING_STATE", "GEAR_STATE", "POWER_MODE", "CHARGING_STATE", "ODOMETER",
                "CHARGE_PORT_DOOR_STATE", "FUEL_DOOR_STATE",
                "TIRE_PRESSURE_FRONT_LEFT", "TIRE_PRESSURE_FRONT_RIGHT",
                "TIRE_PRESSURE_REAR_LEFT", "TIRE_PRESSURE_REAR_RIGHT",
                "LOCATION_LATITUDE", "LOCATION_LONGITUDE", "LOCATION_ALTITUDE", "VEHICLE_HEADING",
                "VEHICLE_SPEED",
                "CLIMATE_CABIN_TEMP", "OUTSIDE_TEMP", "CABIN_AIR_QUALITY", "OUTSIDE_AIR_QUALITY"));

        /**
         * 车型枚举但本车不支持字段
         */
        private List<String> unsupportedFields = new ArrayList<>();

        /**
         * required 集合（缺省 = default-fields）
         */
        private List<String> requiredFields = new ArrayList<>();

        /**
         * 车型级覆盖（P2 落库 + 运营维护）
         */
        private List<String> models = new ArrayList<>();
    }

    /**
     * 快照与云端展示 TTL
     */
    @Getter
    @Setter
    public static class Snapshot {

        /**
         * 快照读取开关（可独立于操作开启）
         */
        private boolean readEnabled = true;

        /**
         * 云端展示新鲜度（默认 60s ≈6× 车端 10s 上报周期）
         */
        private Duration fieldTtl = Duration.ofSeconds(60);

        /**
         * 云端 TTL 下限（≥2× 车端上报周期）
         */
        private Duration minFieldTtl = Duration.ofSeconds(20);

        /**
         * 按字段覆盖 TTL（秒）
         */
        private Map<String, Integer> fieldTtlOverrides = new LinkedHashMap<>();

        /**
         * 时钟偏移容差
         */
        private Duration clockSkewTolerance = Duration.ofMinutes(5);

        /**
         * 测试覆盖开关（IOV-TSP-DSN-CR-026 D026-10 §12.6）。
         * <p>
         * 默认 <b>false</b>：同时控制「读取是否合并 V23」与「MPT 编辑/清除入口」。
         * 仅 dev/test 开启；生产必须保持 false。关闭后已有覆盖数据立即失效但保留。
         */
        private boolean testOverrideEnabled = false;

        /**
         * 连接状态新鲜度窗口（IOV-TSP-DSN-CR-027 D027-02，默认 PT30S ≈3× 车端 10s 上报周期）。
         * <p>
         * 仅用于读侧派生 {@code linkStatus}（ONLINE/LIKELY_OFFLINE/UNKNOWN），不是真实 MQTT 会话状态。
         */
        private Duration linkOnlineWindow = Duration.ofSeconds(30);
    }

    /**
     * 限流（60s 固定窗口，对齐 UTC 分钟边界）
     */
    @Getter
    @Setter
    public static class RateLimit {

        /**
         * 开关
         */
        private boolean enabled = true;

        /**
         * 窗口长度
         */
        private Duration window = Duration.ofSeconds(60);

        /**
         * OPERATION_CREATE 阈值（/operations 与 /status/refresh 共享）
         */
        private int createLimit = 10;

        /**
         * OPERATION_QUERY 阈值（/operations/{id} 与 /vehicles/{vin}/status 共享）
         */
        private int queryLimit = 60;

        /**
         * 计数存储不可用时 fail-open 放行并告警
         */
        private boolean failOpenOnStoreError = true;
    }

    /**
     * 结果触达配置（EDD-UMR §13.1；只开关，不重复声明超时——超时由 Feign 配置承载）
     */
    @Getter
    @Setter
    public static class Push {

        /**
         * 总开关（false → 终态不调用 UMR，也不写 {@code RESULT_PUSH}；回滚开关）
         */
        private boolean enabled = true;
    }

    /**
     * 计算指定字段的云端 TTL（秒）
     *
     * @param fieldCode 字段码
     * @return TTL 秒
     */
    public int cloudTtlSeconds(String fieldCode) {
        Integer override = snapshot.getFieldTtlOverrides().get(fieldCode);
        return override != null ? override : (int) snapshot.getFieldTtl().toSeconds();
    }

    /**
     * 超时矩阵
     *
     * @return 超时矩阵
     */
    public net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationTimeouts timeouts() {
        return new net.hwyz.iov.cloud.iov.tsp.service.domain.model.remote.RemoteOperationTimeouts(
                operation.getDispatchTimeout(), operation.getResultTimeout(), operation.getWakeWaitTimeout(),
                operation.getTtl());
    }
}
