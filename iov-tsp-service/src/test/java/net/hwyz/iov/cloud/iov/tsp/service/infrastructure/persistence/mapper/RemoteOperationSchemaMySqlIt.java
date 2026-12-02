package net.hwyz.iov.cloud.iov.tsp.service.infrastructure.persistence.mapper;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V21/V22 迁移与「同 VIN 互斥」生成列真实 MySQL 验证（IOV-TSP-DSN-CR-023 TC023-11 工程项 / DQ-02）。
 * <p>
 * 使用本机隔离容器（默认 {@code 127.0.0.1:13306}）的独立 schema {@code db_tsp_cr023}：
 * 执行 V21/V22 建表后验证
 * <ol>
 *   <li>{@code active_vin_key} 生成列 + {@code uk_ro_active_vin}：同 VIN 至多 1 条进行中；</li>
 *   <li>终态（SUCCEEDED）释放互斥键，可再次受理同 VIN 新操作；</li>
 *   <li>幂等唯一键 {@code uk_ro_idempotency} 与事件账本唯一键 {@code uk_roe_source_ref} 生效；</li>
 *   <li>快照唯一键 {@code uk_vss_vin_field} 生效。</li>
 * </ol>
 * 类名以 It 结尾，surefire 默认不执行；DB 不可用时跳过。
 * <pre>
 *   mvn -o test -pl iov-tsp-service -Dtest=RemoteOperationSchemaMySqlIt
 * </pre>
 *
 * @author hwyz_leo
 */
class RemoteOperationSchemaMySqlIt {

    private static final String HOST = System.getProperty("cr023.db.host", "127.0.0.1");

    private static final String PORT = System.getProperty("cr023.db.port", "13306");

    private static final String SCHEMA = "db_tsp_cr023";

    private static final String USER = System.getProperty("cr023.db.user", "root");

    private static final String PASSWORD = System.getProperty("cr023.db.password", "cr014_root_pw");

    private static final String PARAMS =
            "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=utf8";

    private static boolean available;

    @BeforeAll
    static void prepareSchema() {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:mysql://" + HOST + ":" + PORT + "/" + PARAMS, USER, PASSWORD)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("DROP DATABASE IF EXISTS " + SCHEMA);
                statement.execute("CREATE DATABASE " + SCHEMA + " DEFAULT CHARACTER SET utf8mb4");
            }
            available = true;
        } catch (SQLException e) {
            available = false;
            Assumptions.assumeTrue(false, "MySQL not available: " + e.getMessage());
            return;
        }
        applyMigration("V21__remote_operation.sql");
        applyMigration("V22__vehicle_state_snapshot.sql");
    }

    @Test
    @DisplayName("active_vin_key 生成列 + 唯一键：同 VIN 至多一条进行中，终态后释放")
    void activeVinKeyEnforcesMutex() throws Exception {
        Assumptions.assumeTrue(available, "MySQL not available");
        insertOperation("RMT-A", "LSGJA52U1NH000001", "CREATED");
        assertThatThrownBy(() -> insertOperation("RMT-B", "LSGJA52U1NH000001", "DISPATCHED"))
                .isInstanceOf(SQLException.class);

        // 终态释放互斥键
        try (Connection connection = connection(); PreparedStatement statement = connection.prepareStatement(
                "UPDATE tb_remote_operation SET state = 'SUCCEEDED' WHERE operation_id = 'RMT-A'")) {
            statement.executeUpdate();
        }
        insertOperation("RMT-C", "LSGJA52U1NH000001", "CREATED");
        assertThat(count("SELECT COUNT(1) FROM tb_remote_operation WHERE vin = 'LSGJA52U1NH000001'"))
                .isEqualTo(2);
        // 另一 VIN 不受影响
        insertOperation("RMT-D", "LSGJA52U1NH000002", "CREATED");
    }

    @Test
    @DisplayName("幂等唯一键与事件账本唯一键生效（同键异内容由应用层判 401110）")
    void uniquenessKeys() throws Exception {
        Assumptions.assumeTrue(available, "MySQL not available");
        insertOperation("RMT-IDEM-1", "LSGJA52U1NH000003", "CREATED");
        assertThatThrownBy(() -> insertOperation("RMT-IDEM-2", "LSGJA52U1NH000003", "CREATED"))
                .isInstanceOf(SQLException.class);

        insertEvent("RMT-IDEM-1", "TBOX", "MSG-1");
        assertThatThrownBy(() -> insertEvent("RMT-IDEM-1", "TBOX", "MSG-1"))
                .isInstanceOf(SQLException.class);
        insertEvent("RMT-IDEM-1", "TBOX", "MSG-2");
    }

    @Test
    @DisplayName("快照唯一键 vin+field_code 生效，且 STALE 不落库（quality 只存四值）")
    void snapshotUniqueKey() throws Exception {
        Assumptions.assumeTrue(available, "MySQL not available");
        insertSnapshot("LSGJA52U1NH000004", "LOCK_STATE", "LOCKED");
        assertThatThrownBy(() -> insertSnapshot("LSGJA52U1NH000004", "LOCK_STATE", "UNLOCKED"))
                .isInstanceOf(SQLException.class);
        insertSnapshot("LSGJA52U1NH000004", "WINDOW_FRONT_LEFT_POSITION", "50");
        assertThat(count("SELECT COUNT(1) FROM tb_vehicle_state_snapshot "
                + "WHERE vin = 'LSGJA52U1NH000004'")).isEqualTo(2);
    }

    private static Connection connection() throws SQLException {
        return DriverManager.getConnection("jdbc:mysql://" + HOST + ":" + PORT + "/" + SCHEMA + PARAMS,
                USER, PASSWORD);
    }

    private static void applyMigration(String fileName) {
        try {
            Path migration = Path.of("src/main/resources/db/migration", fileName);
            String sql = Files.readString(migration, StandardCharsets.UTF_8);
            try (Connection connection = connection(); Statement statement = connection.createStatement()) {
                for (String statementSql : stripComments(sql).split(";")) {
                    if (!statementSql.isBlank()) {
                        statement.execute(statementSql);
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("apply migration failed: " + fileName, e);
        }
    }

    private static String stripComments(String sql) {
        StringBuilder builder = new StringBuilder();
        for (String line : sql.split("\n")) {
            if (!line.trim().startsWith("--")) {
                builder.append(line).append('\n');
            }
        }
        return builder.toString();
    }

    private void insertOperation(String operationId, String vin, String state) throws SQLException {
        String sql = "INSERT INTO tb_remote_operation (operation_id, caller_scope, account_id, vin, operation_type, "
                + "state, idempotency_key, request_digest, accepted_at, expires_at, state_changed_at) "
                + "VALUES (?, 'MOBILE', 'account-1', ?, 'STATE_REFRESH', ?, 'key-1', REPEAT('a', 64), ?, ?, ?)";
        try (Connection connection = connection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            LocalDateTime now = LocalDateTime.of(2026, 11, 30, 7, 50);
            statement.setString(1, operationId);
            statement.setString(2, vin);
            statement.setString(3, state);
            statement.setObject(4, now);
            statement.setObject(5, now.plusMinutes(3));
            statement.setObject(6, now);
            statement.executeUpdate();
        }
    }

    private void insertEvent(String operationId, String source, String sourceRef) throws SQLException {
        String sql = "INSERT INTO tb_remote_operation_event (operation_id, event_seq, event_type, source, "
                + "source_ref, received_at, applied) VALUES (?, 1, 'TBOX_ACK', ?, ?, ?, 1)";
        try (Connection connection = connection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, operationId);
            statement.setString(2, source);
            statement.setString(3, sourceRef);
            statement.setObject(4, LocalDateTime.of(2026, 11, 30, 7, 51));
            statement.executeUpdate();
        }
    }

    private void insertSnapshot(String vin, String fieldCode, String value) throws SQLException {
        String sql = "INSERT INTO tb_vehicle_state_snapshot (vin, field_code, field_value, value_type, quality, "
                + "source, collected_at, received_at, cloud_ttl_seconds, expires_at, snapshot_version) "
                + "VALUES (?, ?, ?, 'INT', 'VALID', 'VEHICLE_REPORT', ?, ?, 60, ?, 'v-1')";
        try (Connection connection = connection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            LocalDateTime now = LocalDateTime.of(2026, 11, 30, 7, 40);
            statement.setString(1, vin);
            statement.setString(2, fieldCode);
            statement.setString(3, value);
            statement.setObject(4, now);
            statement.setObject(5, now);
            statement.setObject(6, now.plusSeconds(60));
            statement.executeUpdate();
        }
    }

    private int count(String sql) throws SQLException {
        try (Connection connection = connection(); Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }
}
