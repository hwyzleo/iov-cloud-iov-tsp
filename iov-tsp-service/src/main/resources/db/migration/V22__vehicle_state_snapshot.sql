-- V22__vehicle_state_snapshot.sql
-- IOV-TSP-DSN-CR-023 §5.1～§5.7：车辆状态快照两表（当前值 / 写入历史）。
-- 边界：
--   1) 仅 CREATE TABLE + 索引；无 ALTER、无回填；
--   2) 当前值表逐字段存储（UK vin+field_code），质量只存 VALID/INVALID/UNSUPPORTED/UNKNOWN
--      （STALE 由读侧按云端 TTL 派生，不落库）；
--   3) field_value 只存云端受控表示（枚举=字符串、温度=一位小数摄氏度），禁止车端内码/0.1℃ 原值；
--   4) cloud_ttl_seconds 落库以便事后复算 expires_at 与解释历史 STALE；
--   5) 历史表 append-only，每次写入尝试（无论 applied）都落一行。

CREATE TABLE IF NOT EXISTS tb_vehicle_state_snapshot (
    id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    vin              VARCHAR(32)  NOT NULL COMMENT 'VIN',
    field_code       VARCHAR(64)  NOT NULL COMMENT '字段码（§3.4 目录）',
    field_value      VARCHAR(128) NULL COMMENT '值（规范化字符串：枚举存受控字符串，数值存定点十进制）',
    value_type       VARCHAR(16)  NOT NULL COMMENT 'ENUM/INT/DECIMAL/BOOLEAN/STRING',
    unit             VARCHAR(16)  NULL COMMENT '单位',
    quality          VARCHAR(16)  NOT NULL COMMENT '落库质量：VALID/INVALID/UNSUPPORTED/UNKNOWN（STALE 读时派生，不落库）',
    source           VARCHAR(24)  NOT NULL COMMENT 'VEHICLE_REPORT/REFRESH_RESULT',
    collected_at     DATETIME(3)  NULL COMMENT '车端采集时刻（事实时间）',
    received_at      DATETIME(3)  NOT NULL COMMENT '云端接收时刻',
    source_version   BIGINT       NULL COMMENT '来源内版本/序号（车端提供时）',
    cloud_ttl_seconds INT         NOT NULL COMMENT '本次写入使用的云端 TTL（秒），用于计算 expires_at 与复算',
    expires_at       DATETIME(3)  NULL COMMENT '有效期截止（collected_at + 云端 field-ttl）',
    snapshot_version VARCHAR(48)  NOT NULL COMMENT '写入后的快照聚合版本',
    reason_code      VARCHAR(64)  NULL COMMENT '原因码',
    description      VARCHAR(255) NULL COMMENT '描述',
    create_time      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    modify_time      DATETIME(3)  NULL COMMENT '修改时间',
    modify_by        VARCHAR(64)  NULL COMMENT '修改者',
    row_version      INT          NOT NULL DEFAULT 1 COMMENT '乐观锁版本',
    row_valid        TINYINT      NOT NULL DEFAULT 1 COMMENT '逻辑删除标记',
    PRIMARY KEY (id),
    UNIQUE KEY uk_vss_vin_field (vin, field_code),
    KEY idx_vss_vin_collected (vin, collected_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '车辆状态快照-当前值（IOV-TSP-DSN-CR-023）';

CREATE TABLE IF NOT EXISTS tb_vehicle_state_snapshot_log (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    vin               VARCHAR(32)  NOT NULL COMMENT 'VIN',
    field_code        VARCHAR(64)  NOT NULL COMMENT '字段码',
    new_value         VARCHAR(128) NULL COMMENT '本次候选值（云端受控表示）',
    new_quality       VARCHAR(16)  NULL COMMENT '本次候选质量',
    new_source        VARCHAR(24)  NULL COMMENT '本次来源',
    new_collected_at  DATETIME(3)  NULL COMMENT '本次候选采集时刻',
    received_at       DATETIME(3)  NOT NULL COMMENT '云端接收时刻',
    prev_value        VARCHAR(128) NULL COMMENT '原值',
    prev_collected_at DATETIME(3)  NULL COMMENT '原采集时刻',
    applied           TINYINT(1)   NOT NULL COMMENT '1=已覆盖主表；0=丢弃',
    ignore_reason     VARCHAR(64)  NULL COMMENT 'OUT_OF_ORDER/DUPLICATE/TIME_SKEW/MISSING_COLLECTED_AT/INVALID_NOT_OVERWRITE/NOT_SUPPORTED',
    operation_id      VARCHAR(40)  NULL COMMENT '来源操作；VehicleStateReport 置空',
    create_time       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_vssl_vin_field_time (vin, field_code, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '车辆状态快照写入历史（IOV-TSP-DSN-CR-023）';
