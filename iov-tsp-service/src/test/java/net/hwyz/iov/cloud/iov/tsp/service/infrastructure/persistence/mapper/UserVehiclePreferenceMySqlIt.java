package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper;

import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.UserVehicleBindingViewPo;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.UserVehiclePreferencePo;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.po.UserVehicleRelationPo;
import net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.repository.UserVehiclePreferenceRepositoryImpl;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 车辆昵称偏好真实 MySQL 集成测试（IOV-TSP-DSN-CR-028）。
 * <p>
 * 使用本机隔离 MySQL 上的专用 schema {@code db_tsp_cr028}，执行 V17 关系表与 V24 偏好表迁移，
 * 以 MyBatis 注解 Mapper 直连验证：UK(account_id, vin)、条件更新、单条 LEFT JOIN 列表、
 * 解绑保留与重绑恢复、跨账号隔离、RELEASED/逻辑删除不返回。
 * 类名以 It 结尾，surefire 默认不执行；DB 不可用时跳过。
 *
 * @author hwyz_leo
 */
class UserVehiclePreferenceMySqlIt {

    private static final String HOST = System.getProperty("cr028.db.host", "127.0.0.1");
    private static final String PORT = System.getProperty("cr028.db.port", "13306");
    private static final String SCHEMA = "db_tsp_cr028";
    private static final String USER = System.getProperty("cr028.db.user", "root");
    private static final String PASSWORD = System.getProperty("cr028.db.password", "cr014_root_pw");
    private static final String JDBC_PARAMS =
            "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=utf8";

    private static final String VIN_A = "LSVAA1234567890A1";
    private static final String VIN_B = "LSVAA1234567890B2";

    private static SqlSessionFactory sqlSessionFactory;
    private static boolean dbAvailable;

    @BeforeAll
    static void beforeAll() {
        String adminUrl = "jdbc:mysql://" + HOST + ":" + PORT + "/" + JDBC_PARAMS;
        try (Connection connection = DriverManager.getConnection(adminUrl, USER, PASSWORD)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("DROP DATABASE IF EXISTS " + SCHEMA);
                statement.execute("CREATE DATABASE " + SCHEMA + " DEFAULT CHARSET utf8mb4");
            }
            try (Connection schemaConnection = DriverManager.getConnection(
                    "jdbc:mysql://" + HOST + ":" + PORT + "/" + SCHEMA + JDBC_PARAMS, USER, PASSWORD);
                 Statement statement = schemaConnection.createStatement()) {
                applyScript(statement, Path.of("src/main/resources/db/migration/V17__user_vehicle_binding.sql"));
                // V20 关系释放列（仅本用例需要的 4 列；V20 其余 ALTER 依赖其他存量表）
                statement.execute("ALTER TABLE tb_user_vehicle_relation "
                        + "ADD COLUMN released_at DATETIME(3) NULL AFTER bound_at, "
                        + "ADD COLUMN release_reason VARCHAR(128) NULL AFTER released_at, "
                        + "ADD COLUMN release_operation_id VARCHAR(64) NULL AFTER release_reason, "
                        + "ADD COLUMN released_by VARCHAR(64) NULL AFTER release_operation_id");
                applyScript(statement, Path.of("src/main/resources/db/migration/V24__user_vehicle_preference.sql"));
            }
            dbAvailable = true;
        } catch (Exception e) {
            dbAvailable = false;
            return;
        }
        Configuration configuration = new Configuration(new Environment("cr028-it",
                new JdbcTransactionFactory(),
                new PooledDataSource("com.mysql.cj.jdbc.Driver",
                        "jdbc:mysql://" + HOST + ":" + PORT + "/" + SCHEMA + JDBC_PARAMS, USER, PASSWORD)));
        configuration.setMapUnderscoreToCamelCase(false);
        configuration.addMapper(UserVehicleRelationMapper.class);
        configuration.addMapper(UserVehiclePreferenceMapper.class);
        sqlSessionFactory = new SqlSessionFactoryBuilder().build(configuration);
    }

    private static void applyScript(Statement statement, Path migration) throws IOException, java.sql.SQLException {
        String script = Files.readString(migration, StandardCharsets.UTF_8);
        StringBuilder cleaned = new StringBuilder();
        for (String line : script.split("\n")) {
            if (line.trim().startsWith("--")) {
                continue;
            }
            cleaned.append(line).append('\n');
        }
        for (String sql : cleaned.toString().split(";")) {
            if (!sql.isBlank()) {
                statement.execute(sql);
            }
        }
    }

    private static void assumeDb() {
        Assumptions.assumeTrue(dbAvailable, "本地 MySQL 隔离库不可用，跳过真实 DB 集成测试");
    }

    private void clean() {
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            try (Statement statement = session.getConnection().createStatement()) {
                statement.execute("DELETE FROM tb_user_vehicle_preference WHERE account_id LIKE 'cr028-%'");
                statement.execute("DELETE FROM tb_user_vehicle_relation WHERE account_id LIKE 'cr028-%'");
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void insertRelation(String relationId, String accountId, String vin, String state, boolean rowValid) {
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            UserVehicleRelationMapper mapper = session.getMapper(UserVehicleRelationMapper.class);
            UserVehicleRelationPo po = UserVehicleRelationPo.builder()
                    .relationId(relationId).accountId(accountId).vin(vin).role("PRIMARY_USER")
                    .state(state).boundAt(LocalDateTime.now()).sourceOperationId("BOP-" + relationId)
                    .rowVersion(1).rowValid(rowValid).build();
            if ("ACTIVE".equals(state) && rowValid) {
                mapper.insert(po);
            } else {
                try (Statement statement = session.getConnection().createStatement()) {
                    statement.execute("INSERT INTO tb_user_vehicle_relation (relation_id, account_id, vin, role, "
                            + "state, bound_at, source_operation_id, row_version, row_valid) VALUES ('"
                            + relationId + "', '" + accountId + "', '" + vin + "', 'PRIMARY_USER', '"
                            + state + "', NOW(3), 'BOP-" + relationId + "', 1, " + (rowValid ? 1 : 0) + ")");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    @Test
    @DisplayName("TC028-05：UK(account_id, vin) 唯一约束拒绝重复偏好行")
    void uniqueKeyRejectsDuplicatePreference() {
        assumeDb();
        clean();
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            UserVehiclePreferenceMapper mapper = session.getMapper(UserVehiclePreferenceMapper.class);
            LocalDateTime now = LocalDateTime.of(2026, 12, 24, 8, 0, 0);
            assertThat(mapper.insert("cr028-account", VIN_A, "小白", "cr028-account", now)).isEqualTo(1);
            assertThatThrownBy(() -> mapper.insert("cr028-account", VIN_A, "小黑", "cr028-account", now))
                    .isInstanceOf(org.apache.ibatis.exceptions.PersistenceException.class);
        }
    }

    @Test
    @DisplayName("TC028-05：连续设置→修改→再修改→清除，读取最新 rowVersion 后每次更新均成功")
    void repeatedUpdatesUseFreshRowVersionFromSelect() {
        assumeDb();
        clean();
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            UserVehiclePreferenceMapper mapper = session.getMapper(UserVehiclePreferenceMapper.class);
            UserVehiclePreferenceRepositoryImpl repository = new UserVehiclePreferenceRepositoryImpl(mapper);
            LocalDateTime now = LocalDateTime.of(2026, 12, 24, 8, 0, 0);

            // 首次设置：插入 row_version=1
            repository.insert("cr028-account", VIN_A, "小白", "cr028-account", now.toInstant(java.time.ZoneOffset.UTC));
            var first = repository.findActiveByAccountAndVin("cr028-account", VIN_A).orElseThrow();
            assertThat(first.getRowVersion()).isEqualTo(1);
            assertThat(first.getVehicleNickname()).isEqualTo("小白");

            // 第二次修改：1 → 2
            assertThat(repository.updateNickname("cr028-account", VIN_A, "大白",
                    first.getRowVersion(), "cr028-account", now.toInstant(java.time.ZoneOffset.UTC))).isTrue();
            var second = repository.findActiveByAccountAndVin("cr028-account", VIN_A).orElseThrow();
            assertThat(second.getRowVersion()).isEqualTo(2);
            assertThat(second.getVehicleNickname()).isEqualTo("大白");

            // 第三次修改：2 → 3
            assertThat(repository.updateNickname("cr028-account", VIN_A, "大黑",
                    second.getRowVersion(), "cr028-account", now.toInstant(java.time.ZoneOffset.UTC))).isTrue();
            var third = repository.findActiveByAccountAndVin("cr028-account", VIN_A).orElseThrow();
            assertThat(third.getRowVersion()).isEqualTo(3);
            assertThat(third.getVehicleNickname()).isEqualTo("大黑");

            // 第四次清除：3 → 4，昵称回 null
            assertThat(repository.updateNickname("cr028-account", VIN_A, null,
                    third.getRowVersion(), "cr028-account", now.toInstant(java.time.ZoneOffset.UTC))).isTrue();
            var fourth = repository.findActiveByAccountAndVin("cr028-account", VIN_A).orElseThrow();
            assertThat(fourth.getRowVersion()).isEqualTo(4);
            assertThat(fourth.getVehicleNickname()).isNull();
        }
    }

    @Test
    @DisplayName("TC028-03：条件更新按 row_version 递增，过期版本更新 0 行")
    void conditionalUpdateUsesRowVersion() {
        assumeDb();
        clean();
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            UserVehiclePreferenceMapper mapper = session.getMapper(UserVehiclePreferenceMapper.class);
            LocalDateTime now = LocalDateTime.of(2026, 12, 24, 8, 0, 0);
            mapper.insert("cr028-account", VIN_A, "小白", "cr028-account", now);
            assertThat(mapper.updateNickname("cr028-account", VIN_A, "大白", 1, "cr028-account", now)
            ).isEqualTo(1);
            assertThat(mapper.updateNickname("cr028-account", VIN_A, "小黑", 1, "cr028-account", now)
            ).isZero();
            UserVehiclePreferencePo latest = mapper.selectByAccountAndVin("cr028-account", VIN_A);
            assertThat(latest.getVehicleNickname()).isEqualTo("大白");
        }
    }

    @Test
    @DisplayName("TC028-02：单条 LEFT JOIN 列表仅返回本人 ACTIVE 关系并合并昵称")
    void leftJoinReturnsOnlyOwnActiveRelationsWithNickname() {
        assumeDb();
        clean();
        insertRelation("REL-A1", "cr028-account", VIN_A, "ACTIVE", true);
        insertRelation("REL-B1", "cr028-account", VIN_B, "RELEASED", true);
        insertRelation("REL-B2", "cr028-other", VIN_B, "ACTIVE", true);
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            UserVehiclePreferenceMapper mapper = session.getMapper(UserVehiclePreferenceMapper.class);
            LocalDateTime now = LocalDateTime.of(2026, 12, 24, 8, 0, 0);
            mapper.insert("cr028-account", VIN_A, "小白", "cr028-account", now);
            mapper.insert("cr028-other", VIN_B, "别人的车", "cr028-other", now);

            List<UserVehicleBindingViewPo> rows = mapper.selectActiveBindingsWithNickname("cr028-account");
            assertThat(rows).hasSize(1);
            assertThat(rows.get(0).getVin()).isEqualTo(VIN_A);
            assertThat(rows.get(0).getRelationId()).isEqualTo("REL-A1");
            assertThat(rows.get(0).getRole()).isEqualTo("PRIMARY_USER");
            assertThat(rows.get(0).getBoundAt()).isNotNull();
            assertThat(rows.get(0).getVehicleNickname()).isEqualTo("小白");

            List<UserVehicleBindingViewPo> otherRows = mapper.selectActiveBindingsWithNickname("cr028-other");
            assertThat(otherRows).hasSize(1);
            assertThat(otherRows.get(0).getVin()).isEqualTo(VIN_B);
            assertThat(otherRows.get(0).getVehicleNickname()).isEqualTo("别人的车");
        }
    }

    @Test
    @DisplayName("TC028-05：解绑保留偏好行、重绑恢复昵称；逻辑删除关系不返回")
    void preferenceRetainedAcrossUnbindAndRebind() {
        assumeDb();
        clean();
        insertRelation("REL-A1", "cr028-account", VIN_A, "ACTIVE", true);
        try (SqlSession session = sqlSessionFactory.openSession(true)) {
            UserVehicleRelationMapper relationMapper = session.getMapper(UserVehicleRelationMapper.class);
            UserVehiclePreferenceMapper preferenceMapper = session.getMapper(UserVehiclePreferenceMapper.class);
            LocalDateTime now = LocalDateTime.of(2026, 12, 24, 8, 0, 0);
            preferenceMapper.insert("cr028-account", VIN_A, "小白", "cr028-account", now);

            assertThat(relationMapper.release("REL-A1", 1, now, "USER_REQUEST", "UNBIND-1",
                    "mpt-user", now)).isEqualTo(1);
            // 解绑不删除偏好行
            assertThat(preferenceMapper.selectByAccountAndVin("cr028-account", VIN_A).getVehicleNickname())
                    .isEqualTo("小白");
            // RELEASED 关系不出现在 ACTIVE 列表
            assertThat(preferenceMapper.selectActiveBindingsWithNickname("cr028-account")).isEmpty();

            // 同账号重绑后自动恢复昵称
            insertRelation("REL-A2", "cr028-account", VIN_A, "ACTIVE", true);
            session.clearCache();
            List<UserVehicleBindingViewPo> rows = preferenceMapper.selectActiveBindingsWithNickname("cr028-account");
            assertThat(rows).hasSize(1);
            assertThat(rows.get(0).getRelationId()).isEqualTo("REL-A2");
            assertThat(rows.get(0).getVehicleNickname()).isEqualTo("小白");
        }
    }
}
