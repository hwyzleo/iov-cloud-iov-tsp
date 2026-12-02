-- V23__vehicle_state_test_override.sql
-- IOV-TSP-DSN-CR-026 D026-10 §12.3：车辆状态测试覆盖表（仅测试环境启用）。
--
-- 边界：
--   1) 仅 CREATE TABLE + 索引；不 ALTER V21/V22、不回填、不改写原始快照；
--   2) 一行一 VIN 一字段，编辑按 UNIQUE(vin, field_code) upsert；DELETE 可物理删除本 VIN 测试行
--      （测试数据可丢弃；MPT 审计必须保留）；
--   3) field_value 只存「直接校验后的云端受控表示」，禁止车端缩放整数/内码；
--   4) collected_at 仅测试语义（模拟采集时刻），received_at 为本次编辑服务端时刻；
--   5) cloud_ttl_seconds 固定当次配置，读取据此计算 expires_at，避免后续 TTL 配置变化无法解释旧覆盖。

CREATE TABLE IF NOT EXISTS tb_vehicle_state_test_override (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    vin               VARCHAR(32)  NOT NULL COMMENT 'VIN（归一后大写）',
    field_code        VARCHAR(64)  NOT NULL COMMENT 'P0字段目录码',
    field_value       VARCHAR(128) NULL COMMENT '测试覆盖值（云端受控表示，非车端原值）',
    quality           VARCHAR(16)  NOT NULL COMMENT 'VALID/INVALID/UNSUPPORTED/UNKNOWN',
    collected_at      DATETIME(3)  NULL COMMENT '模拟采集时刻（UTC，仅测试语义）',
    received_at       DATETIME(3)  NOT NULL COMMENT '测试覆盖写入/修改时刻（UTC）',
    cloud_ttl_seconds INT          NOT NULL COMMENT '本次覆盖采用的云端TTL秒数',
    description       VARCHAR(255) NULL COMMENT '描述',
    create_time       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    create_by         VARCHAR(64)  NULL COMMENT '创建者',
    modify_time       DATETIME(3)  NULL COMMENT '修改时间',
    modify_by         VARCHAR(64)  NULL COMMENT '修改者',
    row_version       INT          NOT NULL DEFAULT 1 COMMENT '乐观版本',
    row_valid         TINYINT      NOT NULL DEFAULT 1 COMMENT '逻辑删除标记',
    PRIMARY KEY (id),
    UNIQUE KEY uk_vsto_vin_field (vin, field_code),
    KEY idx_vsto_vin (vin)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='车辆状态测试覆盖（IOV-TSP-DSN-CR-026，仅测试环境启用）';
