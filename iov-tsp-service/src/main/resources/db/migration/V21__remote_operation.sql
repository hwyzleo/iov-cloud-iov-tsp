-- V21__remote_operation.sql
-- IOV-TSP-DSN-CR-023 §5.1～§5.4：远程操作三表（操作主表 / 事实账本 / 逐目标结果）。
-- 边界：
--   1) 仅 CREATE TABLE + 索引；无 ALTER、无数据回填、不改既有表（tb_cmd_record 保留不删）；
--   2) active_vin_key 为生成列 + UNIQUE，是「同 VIN 至多 1 条进行中」的数据库级最终防线
--      （对齐 CR-017 active_vin；MySQL 不支持 STORED 生成列时退化为行锁 + 条件插入，见 DQ-02）；
--   3) uk_ro_idempotency = (caller_scope, account_id, vin, operation_type, idempotency_key) 为幂等最终防线；
--   4) 时间列一律 DATETIME(3)，业务绝对时刻按 UTC 显式落库；
--   5) 若目标 MySQL 版本不支持生成列引用后续列，等价写法见数据库文档偏差登记。

CREATE TABLE IF NOT EXISTS tb_remote_operation (
    id                        BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    operation_id              VARCHAR(40)  NOT NULL COMMENT '操作业务ID（RMT+ULID）',
    caller_scope              VARCHAR(16)  NOT NULL COMMENT '调用方作用域，本期固定 MOBILE',
    account_id                VARCHAR(64)  NOT NULL COMMENT '可信账号（SGW/CIAM 令牌）',
    vin                       VARCHAR(32)  NOT NULL COMMENT 'VIN（归一后大写）',
    operation_type            VARCHAR(32)  NOT NULL COMMENT '操作类型',
    state                     VARCHAR(24)  NOT NULL COMMENT '九态之一',
    idempotency_key           VARCHAR(128) NOT NULL COMMENT '幂等键',
    request_digest            CHAR(64)     NOT NULL COMMENT '请求内容摘要 SHA-256',
    operation_params          JSON         NULL COMMENT '参数规范化快照',
    requested_fields          JSON         NULL COMMENT '请求字段集合（升序）',
    target_keys               JSON         NULL COMMENT '目标集合（升序）',
    capability_version        VARCHAR(32)  NULL COMMENT '受理时能力目录版本',
    field_dictionary_version  VARCHAR(32)  NULL COMMENT '车端字段字典版本（vss-fields-1 对应版本）',
    accepted_at               DATETIME(3)  NOT NULL COMMENT '受理时刻（UTC）',
    expires_at                DATETIME(3)  NOT NULL COMMENT '操作有效期截止（UTC）',
    state_changed_at          DATETIME(3)  NOT NULL COMMENT '最近状态迁移时刻（UTC）',
    dispatched_at             DATETIME(3)  NULL COMMENT '技术接管时刻',
    acknowledged_at           DATETIME(3)  NULL COMMENT '车端Ack时刻',
    executing_at              DATETIME(3)  NULL COMMENT 'Progress.EXECUTING 时刻',
    finished_at               DATETIME(3)  NULL COMMENT '终态形成时刻',
    timed_out_at              DATETIME(3)  NULL COMMENT '超时判定时刻',
    dispatch_technical_status VARCHAR(16)  NULL COMMENT 'ACCEPTED/REJECTED/OFFLINE/UNKNOWN',
    gateway_trace_id          VARCHAR(64)  NULL COMMENT '网关技术追踪号',
    outcome                   VARCHAR(16)  NULL COMMENT 'SUCCEEDED/PARTIAL/FAILED',
    reason_code               VARCHAR(64)  NULL COMMENT '受控业务原因码（§3.7.1）',
    vehicle_reason_code       BIGINT       NULL COMMENT '车端原始数字码（原值保留）',
    vehicle_result_at         DATETIME(3)  NULL COMMENT '车端结果事实时刻',
    vehicle_state_confirmed   TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '车况是否已由有效事实确认',
    not_dispatched            TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1=可确认未下发',
    late_outcome              VARCHAR(16)  NULL COMMENT '超时后迟到结果（不改写state）',
    late_vehicle_result_at    DATETIME(3)  NULL COMMENT '迟到结果事实时刻',
    wake_required             TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否需要唤醒',
    wake_state                VARCHAR(24)  NULL COMMENT 'WakeState',
    wake_requested_at         DATETIME(3)  NULL COMMENT '唤醒请求时刻',
    wake_accepted_at          DATETIME(3)  NULL COMMENT '唤醒通道受理时刻',
    session_restored_at       DATETIME(3)  NULL COMMENT '可信会话恢复时刻',
    wake_timeout_at           DATETIME(3)  NULL COMMENT '唤醒等待超时时刻',
    wake_reason               VARCHAR(64)  NULL COMMENT '唤醒相关原因码',
    retry_count               INT          NOT NULL DEFAULT 0 COMMENT '同操作下发重试次数（P0 恒 0）',
    active_vin_key            VARCHAR(32)  GENERATED ALWAYS AS
        (CASE WHEN row_valid = 1 AND state IN ('CREATED','WAITING_CONNECTION','DISPATCHED','ACKNOWLEDGED','EXECUTING')
              THEN vin ELSE NULL END) STORED COMMENT '同VIN进行中互斥键',
    description               VARCHAR(255) NULL COMMENT '描述',
    create_time               DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    create_by                 VARCHAR(64)  NULL COMMENT '创建者',
    modify_time               DATETIME(3)  NULL COMMENT '修改时间',
    modify_by                 VARCHAR(64)  NULL COMMENT '修改者',
    row_version               INT          NOT NULL DEFAULT 1 COMMENT '乐观锁版本',
    row_valid                 TINYINT      NOT NULL DEFAULT 1 COMMENT '逻辑删除标记',
    PRIMARY KEY (id),
    UNIQUE KEY uk_ro_operation_id (operation_id),
    UNIQUE KEY uk_ro_idempotency (caller_scope, account_id, vin, operation_type, idempotency_key),
    UNIQUE KEY uk_ro_active_vin (active_vin_key),
    KEY idx_ro_account_accepted (account_id, accepted_at),
    KEY idx_ro_vin_state (vin, state, accepted_at),
    KEY idx_ro_state_expires (state, expires_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '远程车辆操作（IOV-TSP-DSN-CR-023）';

CREATE TABLE IF NOT EXISTS tb_remote_operation_event (
    id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    operation_id   VARCHAR(40)  NOT NULL COMMENT '操作业务ID',
    event_seq      BIGINT       NOT NULL COMMENT '操作内单调序号',
    event_type     VARCHAR(32)  NOT NULL COMMENT 'ACCEPTED/DISPATCH_FACT/TBOX_ACK/PROGRESS/RESULT/TIMEOUT/WAKE_REQUESTED/WAKE_ACCEPTED/SESSION_RESTORED/WAKE_TIMEOUT/STATE_REPORT/LATE_RESULT',
    source         VARCHAR(16)  NOT NULL COMMENT 'VAGW/TBOX/SYSTEM',
    source_ref     VARCHAR(128) NOT NULL COMMENT '来源 message_id（幂等键组成部分）',
    occurred_at    DATETIME(3)  NULL COMMENT '事实发生时刻（来源提供）',
    received_at    DATETIME(3)  NOT NULL COMMENT '云端接收时刻（UTC）',
    applied        TINYINT(1)   NOT NULL COMMENT '1=已推进状态/快照；0=未应用',
    ignore_reason  VARCHAR(64)  NULL COMMENT 'STATE_NOT_ADVANCEABLE/DUPLICATE/OUT_OF_ORDER/TIME_SKEW/TERMINAL_PROTECTED/CONTRACT_VIOLATION/WAKE_GATE_OBSERVED',
    payload_digest CHAR(64)     NULL COMMENT '载荷摘要',
    payload_excerpt JSON        NULL COMMENT '脱敏摘录：仅白名单六键 payload_type/message_id(摘要)/outcome/reasonCode/vehicleReasonCode/fieldCode',
    description    VARCHAR(255) NULL COMMENT '描述',
    create_time    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    create_by      VARCHAR(64)  NULL COMMENT '创建者',
    PRIMARY KEY (id),
    UNIQUE KEY uk_roe_source_ref (operation_id, source, source_ref),
    KEY idx_roe_operation_seq (operation_id, event_seq)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '远程操作事实与回执账本（IOV-TSP-DSN-CR-023）';

CREATE TABLE IF NOT EXISTS tb_remote_operation_target (
    id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    operation_id VARCHAR(40)  NOT NULL COMMENT '操作业务ID',
    target_key   VARCHAR(64)  NOT NULL COMMENT '目标键，如 WINDOW:FRONT_LEFT',
    target_state VARCHAR(16)  NOT NULL COMMENT 'PENDING/SUCCEEDED/FAILED/UNKNOWN',
    reason_code  VARCHAR(64)  NULL COMMENT '目标级受控原因码',
    updated_at   DATETIME(3)  NOT NULL COMMENT '目标结果更新时刻（UTC）',
    description  VARCHAR(255) NULL COMMENT '描述',
    create_time  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    modify_time  DATETIME(3)  NULL COMMENT '修改时间',
    modify_by    VARCHAR(64)  NULL COMMENT '修改者',
    row_version  INT          NOT NULL DEFAULT 1 COMMENT '乐观锁版本',
    row_valid    TINYINT      NOT NULL DEFAULT 1 COMMENT '逻辑删除标记',
    PRIMARY KEY (id),
    UNIQUE KEY uk_rot_operation_target (operation_id, target_key),
    KEY idx_rot_operation_state (operation_id, target_state)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '远程操作逐目标结果（IOV-TSP-DSN-CR-023）';
