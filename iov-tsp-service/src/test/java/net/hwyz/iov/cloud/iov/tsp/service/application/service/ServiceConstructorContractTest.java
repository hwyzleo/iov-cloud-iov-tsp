package net.hwyz.iov.cloud.iov.tsp.service.application.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spring 注入点构造器契约（IOV-TSP-DSN-CR-027 发布回归）。
 * <p>
 * 事故背景：`VehicleStateSnapshotQueryAppService` 曾同时存在手写 9 参构造器与 Lombok
 * `@RequiredArgsConstructor` 生成的 10 参构造器；单测手工 new 全部通过，但容器启动时因
 * 「多个构造器且无 @Autowired」抛 {@code NoSuchMethodException: <init>()} 导致部署失败并回滚。
 * <p>
 * 断言：由 Spring 注入的服务必须有且仅有一个构造器（需要多构造器时必须显式 @Autowired，
 * 本测试即拦截此类静默回归）。
 *
 * @author hwyz_leo
 */
class ServiceConstructorContractTest {

    @Test
    @DisplayName("TC027-10 VehicleStateSnapshotQueryAppService 构造器唯一（Spring 可唯一推断注入）")
    void snapshotQueryServiceHasSingleConstructor() {
        assertThat(VehicleStateSnapshotQueryAppService.class.getDeclaredConstructors())
                .as("多构造器且无 @Autowired 会导致容器启动失败")
                .hasSize(1);
    }

    @Test
    @DisplayName("TC027-10 快照读模型与远程操作编排服务构造器唯一")
    void relatedServicesHaveSingleConstructor() {
        assertThat(RemoteVehicleOperationAppService.class.getDeclaredConstructors()).hasSize(1);
        assertThat(MptVehicleStateQueryAppService.class.getDeclaredConstructors()).hasSize(1);
        assertThat(MptVehicleStateTestOverrideAppService.class.getDeclaredConstructors()).hasSize(1);
    }
}
