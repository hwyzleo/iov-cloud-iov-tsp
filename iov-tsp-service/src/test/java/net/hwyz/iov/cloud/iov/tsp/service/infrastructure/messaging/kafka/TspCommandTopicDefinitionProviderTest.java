package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.messaging.kafka;

import net.hwyz.iov.cloud.framework.kafka.topic.KafkaTopicDefinition;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspRemoteOperationProperties;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.config.TspUserVehicleProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TSP Topic 定义测试（终审修复 B-5：激活事实 Topic 副本因子独立可配置）。
 * <p>
 * 断言口径：
 * <ul>
 *   <li>激活事实 Topic 默认副本因子 2（生产高可用），可被配置/环境变量覆盖为 1（本地单 Broker E2E）；</li>
 *   <li>{@code tbox-vagw-cmd} 副本因子恒为 1，不受激活事实配置影响；</li>
 *   <li>激活事实 Topic 声明 {@code min.insync.replicas=1}（且不超过副本因子）；</li>
 *   <li>投递关闭时只声明 {@code tbox-vagw-cmd}。</li>
 *   <li>rvo 两个 Topic（{@code tsp.rvo.downlink} / {@code tsp.rvo.wake}，IOV-TSP-DSN-CR-023）
 *       在 {@code tsp.remote-operation.enabled=true} 时声明：分区 3、副本因子 1，
 *       与适配器类型及 {@code wake.enabled} 无关（VAGW 消费者常驻）。</li>
 * </ul>
 *
 * @author hwyz_leo
 */
@DisplayName("TspCommandTopicDefinitionProvider 测试（B-5 副本因子 / rvo Topic 预创建）")
class TspCommandTopicDefinitionProviderTest {

    private static final String TBOX_TOPIC = "tbox-vagw-cmd";
    private static final String FACT_TOPIC = "tsp.user-vehicle-activation-fact";
    private static final String RVO_DOWNLINK_TOPIC = "tsp.rvo.downlink";
    private static final String RVO_WAKE_TOPIC = "tsp.rvo.wake";

    private TspUserVehicleProperties properties(short replicationFactor) {
        TspUserVehicleProperties properties = new TspUserVehicleProperties();
        properties.getActivationFact().setReplicationFactor(replicationFactor);
        return properties;
    }

    private Map<String, KafkaTopicDefinition> definitions(TspUserVehicleProperties properties) {
        return definitions(properties, new TspRemoteOperationProperties());
    }

    private Map<String, KafkaTopicDefinition> definitions(TspUserVehicleProperties properties,
                                                         TspRemoteOperationProperties remoteOperationProperties) {
        return new TspCommandTopicDefinitionProvider(properties, remoteOperationProperties).topicDefinitions().stream()
                .collect(Collectors.toMap(KafkaTopicDefinition::name, Function.identity()));
    }

    @Test
    @DisplayName("rvo 两个 Topic 默认声明：3 分区、副本因子 1，对齐 VAGW 消费侧")
    void rvoTopicsDeclaredWithThreePartitions() {
        Map<String, KafkaTopicDefinition> definitions = definitions(new TspUserVehicleProperties());

        assertThat(definitions).containsKeys(RVO_DOWNLINK_TOPIC, RVO_WAKE_TOPIC);
        assertThat(definitions.get(RVO_DOWNLINK_TOPIC).partitions()).isEqualTo(3);
        assertThat(definitions.get(RVO_DOWNLINK_TOPIC).replicationFactor()).isEqualTo((short) 1);
        assertThat(definitions.get(RVO_DOWNLINK_TOPIC).configs()).isEmpty();
        assertThat(definitions.get(RVO_WAKE_TOPIC).partitions()).isEqualTo(3);
        assertThat(definitions.get(RVO_WAKE_TOPIC).replicationFactor()).isEqualTo((short) 1);
    }

    @Test
    @DisplayName("rvo Topic 名取自生产端配置（dispatch.topic / wake.request-topic）")
    void rvoTopicNamesFollowProducerProperties() {
        TspRemoteOperationProperties remoteOperation = new TspRemoteOperationProperties();
        remoteOperation.getWake().setEnabled(true);
        remoteOperation.getWake().setAdapter("KAFKA");
        remoteOperation.getDispatch().setAdapter("STUB");

        Map<String, KafkaTopicDefinition> definitions = definitions(new TspUserVehicleProperties(), remoteOperation);

        // 适配器 KAFKA/STUB 与 wake.enabled 均不影响声明：VAGW 消费者常驻，Topic 必须始终存在
        assertThat(definitions).containsKeys("tsp.rvo.downlink", "tsp.rvo.wake");
        assertThat(definitions.get("tsp.rvo.wake").partitions()).isEqualTo(3);
    }

    @Test
    @DisplayName("远控模块关闭：不声明 rvo Topic（回滚开关一致）")
    void rvoTopicsAbsentWhenRemoteOperationDisabled() {
        TspRemoteOperationProperties remoteOperation = new TspRemoteOperationProperties();
        remoteOperation.setEnabled(false);

        Map<String, KafkaTopicDefinition> definitions = definitions(new TspUserVehicleProperties(), remoteOperation);

        assertThat(definitions).doesNotContainKeys(RVO_DOWNLINK_TOPIC, RVO_WAKE_TOPIC);
        assertThat(definitions).containsKeys(TBOX_TOPIC, FACT_TOPIC);
    }

    @Test
    @DisplayName("默认：激活事实 Topic 副本因子 2（与 tbox-vagw-cmd 的 1 解耦）")
    void activationFactTopicDefaultsToReplicationFactorTwo() {
        Map<String, KafkaTopicDefinition> definitions = definitions(new TspUserVehicleProperties());

        assertThat(definitions).containsKeys(TBOX_TOPIC, FACT_TOPIC);
        assertThat(definitions.get(FACT_TOPIC).replicationFactor()).isEqualTo((short) 2);
        assertThat(definitions.get(FACT_TOPIC).partitions()).isEqualTo(6);
        assertThat(definitions.get(TBOX_TOPIC).replicationFactor()).isEqualTo((short) 1);
    }

    @Test
    @DisplayName("覆盖为 1：本地 E2E（TSP_ACTIVATION_FACT_REPLICATION_FACTOR=1）生效，tbox-vagw-cmd 不受影响")
    void activationFactTopicReplicationFactorOverridableToOne() {
        Map<String, KafkaTopicDefinition> definitions = definitions(properties((short) 1));

        assertThat(definitions.get(FACT_TOPIC).replicationFactor()).isEqualTo((short) 1);
        assertThat(definitions.get(TBOX_TOPIC).replicationFactor()).isEqualTo((short) 1);
    }

    @Test
    @DisplayName("非法配置（<=0）回落默认 2，不影响 tbox-vagw-cmd")
    void activationFactTopicReplicationFactorFallsBackToDefault() {
        Map<String, KafkaTopicDefinition> definitions = definitions(properties((short) 0));

        assertThat(definitions.get(FACT_TOPIC).replicationFactor()).isEqualTo((short) 2);
        assertThat(definitions.get(TBOX_TOPIC).replicationFactor()).isEqualTo((short) 1);
    }

    @Test
    @DisplayName("激活事实 Topic 声明 min.insync.replicas=1，且不超过副本因子")
    void activationFactTopicDeclaresMinInsyncReplicas() {
        assertThat(definitions(new TspUserVehicleProperties()).get(FACT_TOPIC).configs())
                .containsEntry("min.insync.replicas", "1");

        TspUserVehicleProperties local = properties((short) 1);
        assertThat(definitions(local).get(FACT_TOPIC).configs())
                .containsEntry("min.insync.replicas", "1");

        // 配置的 min.insync.replicas 大于副本因子时收敛到副本因子（Kafka 约束 IC <= RF）
        TspUserVehicleProperties oversized = properties((short) 2);
        oversized.getActivationFact().setMinInsyncReplicas((short) 5);
        assertThat(definitions(oversized).get(FACT_TOPIC).configs())
                .containsEntry("min.insync.replicas", "2");
    }

    @Test
    @DisplayName("tbox-vagw-cmd 不携带激活事实的 Topic 级配置")
    void tboxTopicHasNoActivationFactConfigs() {
        assertThat(definitions(new TspUserVehicleProperties()).get(TBOX_TOPIC).configs()).isEmpty();
        assertThat(definitions(new TspUserVehicleProperties()).get(TBOX_TOPIC).partitions()).isEqualTo(6);
    }

    @Test
    @DisplayName("投递关闭：只声明 tbox-vagw-cmd，且其副本因子仍为 1")
    void activationFactTopicAbsentWhenPublishDisabled() {
        TspUserVehicleProperties properties = properties((short) 2);
        properties.getActivationFact().setPublishEnabled(false);

        Map<String, KafkaTopicDefinition> definitions = definitions(properties);

        assertThat(definitions).doesNotContainKey(FACT_TOPIC);
        assertThat(definitions).containsKeys(TBOX_TOPIC, RVO_DOWNLINK_TOPIC, RVO_WAKE_TOPIC);
        assertThat(definitions.get(TBOX_TOPIC).replicationFactor()).isEqualTo((short) 1);
    }
}
