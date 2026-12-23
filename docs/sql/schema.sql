-- ============================================================
-- wrench-i18n 控制面库（MySQL 8.0，utf8mb4）
-- 说明：词典/规则/快照只存本库与分发目录（或 S3 兼容对象存储），不使用配置中心。
-- ============================================================
CREATE DATABASE IF NOT EXISTS `wrench_i18n` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE `wrench_i18n`;

-- 1. 语言注册
CREATE TABLE IF NOT EXISTS `i18n_locale`
(
    `locale_tag`     VARCHAR(35)  NOT NULL COMMENT 'BCP 47 规范标签，如 zh-CN / en-US',
    `alias_codes`    VARCHAR(255) NOT NULL DEFAULT '' COMMENT '逗号分隔别名，如 CN,zh-Hans-CN',
    `fallback`       VARCHAR(35)  NULL COMMENT '显式回退父级；空表示走通用裁剪回退',
    `direction`      VARCHAR(3)   NOT NULL DEFAULT 'ltr' COMMENT 'ltr / rtl',
    `enabled`        TINYINT      NOT NULL DEFAULT 1,
    `display_name`   VARCHAR(64)  NOT NULL DEFAULT '',
    `sort`           INT          NOT NULL DEFAULT 0,
    `create_time`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `update_time`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`locale_tag`)
) ENGINE = InnoDB COMMENT = '语言注册表';

-- 2. 命名空间
CREATE TABLE IF NOT EXISTS `i18n_namespace`
(
    `namespace`               VARCHAR(64)  NOT NULL,
    `app_channel`             VARCHAR(64)  NOT NULL DEFAULT '',
    `missing_policy`          VARCHAR(16)  NOT NULL DEFAULT 'DEFAULT_LOCALE' COMMENT 'DEFAULT_LOCALE / EMPTY / READABLE_KEY',
    `embedded_marker_enabled` TINYINT      NOT NULL DEFAULT 0 COMMENT '是否允许字符串内嵌入标记',
    `description`             VARCHAR(255) NOT NULL DEFAULT '',
    `enabled`                 TINYINT      NOT NULL DEFAULT 1,
    `create_time`             DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `update_time`             DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`namespace`)
) ENGINE = InnoDB COMMENT = '命名空间（场景分组）';

-- 3. 词条定义
CREATE TABLE IF NOT EXISTS `i18n_key`
(
    `id`              BIGINT       NOT NULL AUTO_INCREMENT,
    `namespace`       VARCHAR(64)  NOT NULL,
    `module`          VARCHAR(64)  NOT NULL,
    `name`            VARCHAR(64)  NOT NULL,
    `full_key`        VARCHAR(200) NOT NULL COMMENT 'namespace.module.name',
    `legacy_keys`     VARCHAR(512) NOT NULL DEFAULT '' COMMENT '旧标记别名，逗号分隔，如 ${category.#9999}',
    `key_type`        VARCHAR(16)  NOT NULL DEFAULT 'UI' COMMENT 'UI / ERROR / CONTENT_META',
    `description`     VARCHAR(255) NOT NULL DEFAULT '',
    `context`         VARCHAR(255) NOT NULL DEFAULT '',
    `placeholder_sig` VARCHAR(512) NOT NULL DEFAULT '' COMMENT '参数签名，如 n:NUMBER,g:SELECT',
    `max_length`      INT          NOT NULL DEFAULT 0 COMMENT '译文最大长度（0 不限制）',
    `lifecycle`       VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / DEPRECATED',
    `row_version`     INT          NOT NULL DEFAULT 0,
    `created_by`      VARCHAR(64)  NOT NULL DEFAULT '',
    `create_time`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_by`      VARCHAR(64)  NOT NULL DEFAULT '',
    `update_time`     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_key_full_key` (`full_key`),
    KEY `idx_key_namespace` (`namespace`)
) ENGINE = InnoDB COMMENT = '词条定义';

-- 4. 译文
CREATE TABLE IF NOT EXISTS `i18n_translation`
(
    `id`          BIGINT       NOT NULL AUTO_INCREMENT,
    `key_id`      BIGINT       NOT NULL,
    `locale`      VARCHAR(35)  NOT NULL,
    `channel`     VARCHAR(64)  NOT NULL DEFAULT '',
    `tenant`      VARCHAR(64)  NOT NULL DEFAULT '',
    `value`       TEXT         NOT NULL,
    `format`      VARCHAR(8)   NOT NULL DEFAULT 'PLAIN' COMMENT 'PLAIN / ICU',
    `status`      VARCHAR(16)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT / REVIEWED',
    `source`      VARCHAR(16)  NOT NULL DEFAULT 'HUMAN' COMMENT 'HUMAN / MT / IMPORT',
    `updated_by`  VARCHAR(64)  NOT NULL DEFAULT '',
    `create_time` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `update_time` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_translation_key_locale` (`key_id`, `locale`, `channel`, `tenant`),
    KEY `idx_translation_locale` (`locale`)
) ENGINE = InnoDB COMMENT = '译文（key × locale 独立行）';

-- 5. 规则
CREATE TABLE IF NOT EXISTS `i18n_rule`
(
    `id`             BIGINT       NOT NULL AUTO_INCREMENT,
    `scope`          VARCHAR(64)  NOT NULL DEFAULT 'default',
    `priority`       INT          NOT NULL DEFAULT 100 COMMENT '升序，先命中先生效',
    `enabled`        TINYINT      NOT NULL DEFAULT 1,
    `name`           VARCHAR(128) NOT NULL DEFAULT '',
    `condition_json` JSON         NOT NULL,
    `action_json`    JSON         NOT NULL,
    `remark`         VARCHAR(255) NOT NULL DEFAULT '',
    `row_version`    INT          NOT NULL DEFAULT 0,
    `updated_by`     VARCHAR(64)  NOT NULL DEFAULT '',
    `create_time`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `update_time`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_rule_scope_priority` (`scope`, `priority`)
) ENGINE = InnoDB COMMENT = '转换规则';

-- 6. 映射集
CREATE TABLE IF NOT EXISTS `i18n_mapping_set`
(
    `id`                VARCHAR(64)  NOT NULL,
    `namespace`         VARCHAR(64)  NOT NULL,
    `match_whole_value` TINYINT      NOT NULL DEFAULT 0 COMMENT '0=按字段选择器作用，1=整值匹配',
    `enabled`           TINYINT      NOT NULL DEFAULT 1,
    `description`       VARCHAR(255) NOT NULL DEFAULT '',
    `row_version`       INT          NOT NULL DEFAULT 0,
    `updated_by`        VARCHAR(64)  NOT NULL DEFAULT '',
    `create_time`       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `update_time`       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`)
) ENGINE = InnoDB COMMENT = '映射集';

-- 7. 映射条目
CREATE TABLE IF NOT EXISTS `i18n_mapping_entry`
(
    `id`           BIGINT        NOT NULL AUTO_INCREMENT,
    `set_id`       VARCHAR(64)   NOT NULL,
    `source_value` VARCHAR(255)  NOT NULL,
    `locale`       VARCHAR(35)   NOT NULL,
    `target_value` VARCHAR(1024) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_mapping_source_locale` (`set_id`, `source_value`, `locale`)
) ENGINE = InnoDB COMMENT = '映射条目（精确值）';

-- 8. 发布版本（不可变）
CREATE TABLE IF NOT EXISTS `i18n_release`
(
    `version`           BIGINT       NOT NULL COMMENT '单调递增版本号',
    `status`            VARCHAR(16)  NOT NULL COMMENT 'BUILDING / READY / FAILED',
    `manifest_checksum` VARCHAR(80)  NOT NULL DEFAULT '',
    `shard_count`       INT          NOT NULL DEFAULT 0,
    `key_count`         INT          NOT NULL DEFAULT 0,
    `summary_json`      JSON         NULL,
    `created_by`        VARCHAR(64)  NOT NULL DEFAULT '',
    `create_time`       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `note`              VARCHAR(500) NOT NULL DEFAULT '',
    PRIMARY KEY (`version`)
) ENGINE = InnoDB COMMENT = '发布版本';

-- 9. 发布分片明细
CREATE TABLE IF NOT EXISTS `i18n_release_shard`
(
    `id`         BIGINT      NOT NULL AUTO_INCREMENT,
    `version`    BIGINT      NOT NULL,
    `namespace`  VARCHAR(64) NOT NULL,
    `locale`     VARCHAR(35) NOT NULL,
    `bucket`     INT         NOT NULL,
    `sha256`     VARCHAR(80) NOT NULL,
    `key_count`  INT         NOT NULL DEFAULT 0,
    `size_bytes` BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_shard_version` (`version`)
) ENGINE = InnoDB COMMENT = '发布分片明细';

-- 10. 生效指针（单行 CAS）
CREATE TABLE IF NOT EXISTS `i18n_active_pointer`
(
    `scope`              VARCHAR(64) NOT NULL DEFAULT 'default',
    `active_version`     BIGINT      NOT NULL DEFAULT 0 COMMENT '0 表示尚无可用快照',
    `previous_version`   BIGINT      NULL,
    `emergency_disabled` TINYINT     NOT NULL DEFAULT 0 COMMENT '应急总闸：1=数据面全部跳过转换',
    `row_version`        INT         NOT NULL DEFAULT 0,
    `updated_by`         VARCHAR(64) NOT NULL DEFAULT '',
    `update_time`        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`scope`)
) ENGINE = InnoDB COMMENT = '生效版本指针';

-- 11. 审计
CREATE TABLE IF NOT EXISTS `i18n_audit_log`
(
    `id`          BIGINT       NOT NULL AUTO_INCREMENT,
    `target_type` VARCHAR(32)  NOT NULL,
    `target_id`   VARCHAR(64)  NOT NULL DEFAULT '',
    `action`      VARCHAR(32)  NOT NULL,
    `before_json` JSON         NULL,
    `after_json`  JSON         NULL,
    `operator`    VARCHAR(64)  NOT NULL DEFAULT '',
    `trace_id`    VARCHAR(64)  NOT NULL DEFAULT '',
    `create_time` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_audit_target` (`target_type`, `target_id`),
    KEY `idx_audit_time` (`create_time`)
) ENGINE = InnoDB COMMENT = '审计日志';

-- ============================================================
-- 初始化数据
-- ============================================================
INSERT IGNORE INTO `i18n_locale` (`locale_tag`, `alias_codes`, `fallback`, `direction`, `enabled`, `display_name`, `sort`)
VALUES ('zh-CN', 'CN,zh-Hans-CN,zh', NULL, 'ltr', 1, '简体中文', 1),
       ('en-US', 'US,en', NULL, 'ltr', 1, 'English', 2);

INSERT IGNORE INTO `i18n_namespace` (`namespace`, `app_channel`, `missing_policy`, `embedded_marker_enabled`, `description`)
VALUES ('default', '', 'DEFAULT_LOCALE', 0, '默认命名空间'),
       ('web', 'web', 'DEFAULT_LOCALE', 1, 'Web 前端文案'),
       ('err', '', 'DEFAULT_LOCALE', 0, '错误消息');

INSERT IGNORE INTO `i18n_active_pointer` (`scope`, `active_version`, `previous_version`, `emergency_disabled`, `row_version`, `updated_by`)
VALUES ('default', 0, NULL, 0, 0, 'system');
