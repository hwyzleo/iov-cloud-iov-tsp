-- V24__user_vehicle_preference.sql
-- IOV-TSP-DSN-CR-028 D028-01：用户车辆昵称偏好（账号 + VIN 唯一维度）。
-- 边界：
--   1) 仅新建表 + UK(account_id, vin)，无 ALTER、无回填，不改 V17～V23；
--   2) 昵称偏好与绑定生命周期解耦：解绑不删除本表行，仅以「当前账号 + VIN 存在 ACTIVE 关系」为读写门禁；
--   3) vehicle_nickname 只存规范化后的值（trim 后 Unicode 码点 ≤20），NULL 表示无昵称；
--   4) 昵称值不落普通日志/独立审计表，变更事实通过 modify_time/modify_by 记录；
--   5) 时间列为 DATETIME(3)，业务绝对时刻显式按 UTC 落库。

CREATE TABLE IF NOT EXISTS tb_user_vehicle_preference (
    id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    account_id        VARCHAR(64)  NOT NULL COMMENT '可信账号标识（CIAM/SGW 上下文）',
    vin               VARCHAR(32)  NOT NULL COMMENT 'VIN（归一后大写）',
    vehicle_nickname  VARCHAR(20)  NULL COMMENT '车辆昵称（Unicode 码点 ≤20；NULL=无昵称）',
    description       VARCHAR(255) NULL COMMENT '描述',
    create_time       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    create_by         VARCHAR(64)  NULL COMMENT '创建者',
    modify_time       DATETIME(3)  NULL COMMENT '修改时间',
    modify_by         VARCHAR(64)  NULL COMMENT '修改者',
    row_version       INT          NOT NULL DEFAULT 1 COMMENT '乐观锁版本',
    row_valid         TINYINT      NOT NULL DEFAULT 1 COMMENT '逻辑删除标记',
    PRIMARY KEY (id),
    UNIQUE KEY uk_uvp_account_vin (account_id, vin)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户车辆昵称偏好（IOV-TSP-DSN-CR-028）';
