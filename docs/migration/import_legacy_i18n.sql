-- ============================================================
-- 旧 myi18n.t_i18n_allocate -> wrench_i18n.i18n_key / i18n_translation
--
-- 使用前提：
--   1) 新库已执行 docs/sql/schema.sql
--   2) 旧表已恢复到同一 MySQL 实例的 myi18n 库（表名 myi18n.t_i18n_allocate）；
--      若旧库名不同，可先 CREATE DATABASE myi18n 并导入旧表，或替换下方 myi18n. 前缀
-- 执行方式：
--   mysql -uroot -p --default-character-set=utf8mb4 wrench_i18n < docs/migration/import_legacy_i18n.sql
--
-- 规则：
--   - 语言码 CN/US/GB -> zh-CN/en-US/en-GB；其它语言码记录到 issues 并跳过
--   - 命名空间：to_web=1 -> web；module=exception -> err；其余 -> default
--   - module/label 规范化为小写字母开头、仅含 a-z0-9_ 的新 module/name
--   - 旧标记 ${module.label} 写入 legacy_keys，供运行时兼容方言查找
--   - 导入译文格式 PLAIN、来源 IMPORT、状态 REVIEWED；超过 1000 字符的值记 issue 并跳过
--   - 可重复执行：按 full_key 与 (key_id,locale,channel,tenant) upsert
-- ============================================================

USE wrench_i18n;

-- 0. 语言注册（新库已含 zh-CN/en-US；补充 en-GB）
INSERT IGNORE INTO i18n_locale (locale_tag, alias_codes, fallback, direction, enabled, display_name, sort)
VALUES ('zh-CN', 'CN', NULL, 'ltr', 1, '简体中文', 1),
       ('en-US', 'US', NULL, 'ltr', 1, 'English', 2),
       ('en-GB', 'GB', NULL, 'ltr', 1, 'English (UK)', 3);

DROP TEMPORARY TABLE IF EXISTS tmp_legacy_lang_map;
CREATE TEMPORARY TABLE tmp_legacy_lang_map
(
    old_code   VARCHAR(16) NOT NULL PRIMARY KEY,
    locale_tag VARCHAR(35) NOT NULL
);
INSERT INTO tmp_legacy_lang_map (old_code, locale_tag)
VALUES ('CN', 'zh-CN'),
       ('US', 'en-US'),
       ('GB', 'en-GB');

DROP TEMPORARY TABLE IF EXISTS tmp_legacy_issues;
CREATE TEMPORARY TABLE tmp_legacy_issues
(
    pid    INT         NULL,
    reason VARCHAR(64) NOT NULL,
    detail VARCHAR(255) NULL
);

-- 1. 读源表
DROP TEMPORARY TABLE IF EXISTS tmp_legacy_src;
CREATE TEMPORARY TABLE tmp_legacy_src AS
SELECT pid,
       TRIM(IFNULL(type, ''))              AS old_type,
       TRIM(IFNULL(module, ''))            AS old_module,
       TRIM(IFNULL(label, ''))             AS old_label,
       langs,
       IFNULL(to_web, 0)                   AS to_web,
       CASE
           WHEN IFNULL(to_web, 0) = 1 THEN 'web'
           WHEN LOWER(TRIM(IFNULL(module, ''))) = 'exception' THEN 'err'
           ELSE 'default'
           END                             AS ns,
       LOWER(REGEXP_REPLACE(IF(TRIM(IFNULL(module, '')) = '', 'common', TRIM(IFNULL(module, ''))),
                            '[^a-z0-9_]+', '_')) AS module_raw,
       LOWER(REGEXP_REPLACE(TRIM(IFNULL(label, '')), '[^a-z0-9_]+', '_')) AS name_raw
FROM myi18n.t_i18n_allocate;

-- 2. 规范 module / name（合法: [a-z][a-z0-9_]{0,47}）
DROP TEMPORARY TABLE IF EXISTS tmp_legacy_keys;
CREATE TEMPORARY TABLE tmp_legacy_keys AS
SELECT pid,
       old_type,
       old_module,
       old_label,
       to_web,
       ns,
       CASE
           WHEN module_raw REGEXP '^[a-z]' THEN LEFT(module_raw, 48)
           WHEN module_raw = '' THEN 'common'
           ELSE CONCAT('m_', LEFT(module_raw, 46))
           END AS new_module,
       CASE
           WHEN TRIM(BOTH '_' FROM name_raw) REGEXP '^[a-z]' THEN LEFT(TRIM(BOTH '_' FROM name_raw), 48)
           WHEN TRIM(BOTH '_' FROM name_raw) = '' THEN 'k'
           ELSE CONCAT('k_', LEFT(TRIM(BOTH '_' FROM name_raw), 46))
           END AS new_name
FROM tmp_legacy_src;

-- 3. 计算 full_key / legacy_keys / key_type
DROP TEMPORARY TABLE IF EXISTS tmp_legacy_final;
CREATE TEMPORARY TABLE tmp_legacy_final AS
SELECT k.pid,
       k.ns,
       k.new_module,
       k.new_name,
       CONCAT(k.ns, '.', k.new_module, '.', k.new_name) AS full_key,
       CASE
           WHEN k.old_module = '' THEN CONCAT('.', k.old_label, ',', k.old_label)
           ELSE CONCAT(k.old_module, '.', k.old_label)
           END AS legacy_keys,
       CASE
           WHEN k.ns = 'web' THEN 'UI'
           WHEN LOWER(k.old_module) = 'exception' THEN 'ERROR'
           WHEN LOWER(k.old_module) IN ('products', 'category') THEN 'CONTENT_META'
           ELSE 'UI'
           END AS key_type,
       LEFT(CONCAT('legacy pid=', k.pid, ' type=', k.old_type, ' module=', k.old_module,
                   ' label=', k.old_label), 255) AS description
FROM tmp_legacy_keys k;

-- 规范化后 full_key 冲突时全部跳过并记录 issue（由人工确认后再导入）
DROP TEMPORARY TABLE IF EXISTS tmp_legacy_dups;
CREATE TEMPORARY TABLE tmp_legacy_dups AS
SELECT full_key FROM tmp_legacy_final GROUP BY full_key HAVING COUNT(*) > 1;

INSERT INTO tmp_legacy_issues (pid, reason, detail)
SELECT f.pid, 'DUPLICATE_FULL_KEY', f.full_key
FROM tmp_legacy_final f
         JOIN tmp_legacy_dups d ON f.full_key = d.full_key;

DELETE f
FROM tmp_legacy_final f
         JOIN tmp_legacy_dups d ON f.full_key = d.full_key;

-- 4. 展开 langs JSON，每个旧语言码一行
DROP TEMPORARY TABLE IF EXISTS tmp_legacy_lang_rows;
CREATE TEMPORARY TABLE tmp_legacy_lang_rows AS
SELECT f.pid,
       f.full_key,
       jt.old_code,
       JSON_UNQUOTE(JSON_EXTRACT(s.langs, CONCAT('$."', jt.old_code, '"'))) AS old_value
FROM tmp_legacy_final f
         JOIN tmp_legacy_src s ON s.pid = f.pid
         JOIN JSON_TABLE(JSON_KEYS(s.langs), '$[*]' COLUMNS (old_code VARCHAR(64) PATH '$')) jt;

-- 5. 记录导入问题
INSERT INTO tmp_legacy_issues (pid, reason, detail)
SELECT r.pid, 'UNKNOWN_LOCALE', r.old_code
FROM (SELECT DISTINCT pid, old_code FROM tmp_legacy_lang_rows) r
         LEFT JOIN tmp_legacy_lang_map m ON m.old_code = r.old_code
WHERE m.old_code IS NULL;

INSERT INTO tmp_legacy_issues (pid, reason, detail)
SELECT pid, 'VALUE_TOO_LONG', CONCAT(old_code, ':', CHAR_LENGTH(old_value))
FROM (SELECT DISTINCT pid, old_code, old_value FROM tmp_legacy_lang_rows WHERE CHAR_LENGTH(old_value) > 1000) t;

-- 5.1 有效的待导入译文
DROP TEMPORARY TABLE IF EXISTS tmp_legacy_translations;
CREATE TEMPORARY TABLE tmp_legacy_translations AS
SELECT DISTINCT r.full_key, m.locale_tag, r.old_value
FROM tmp_legacy_lang_rows r
         JOIN tmp_legacy_lang_map m ON m.old_code = r.old_code
WHERE r.old_value IS NOT NULL
  AND TRIM(r.old_value) <> ''
  AND CHAR_LENGTH(r.old_value) <= 1000;

-- 6. 写入词条
INSERT INTO i18n_key (namespace, module, name, full_key, legacy_keys, key_type, description, context,
                      placeholder_sig, max_length, lifecycle, row_version, created_by, create_time,
                      updated_by, update_time)
SELECT f.ns, f.new_module, f.new_name, f.full_key, f.legacy_keys, f.key_type, f.description, 'legacy import',
       '', 0, 'ACTIVE', 0, 'legacy-import', NOW(3), 'legacy-import', NOW(3)
FROM tmp_legacy_final f
ON DUPLICATE KEY UPDATE legacy_keys = VALUES(legacy_keys),
                        key_type    = VALUES(key_type),
                        description = VALUES(description),
                        updated_by  = 'legacy-import',
                        update_time = NOW(3);

-- 7. 写入译文（PLAIN / IMPORT / REVIEWED）
INSERT INTO i18n_translation (key_id, locale, channel, tenant, value, format, status, source,
                              updated_by, create_time, update_time)
SELECT k.id, t.locale_tag, '', '', t.old_value, 'PLAIN', 'REVIEWED', 'IMPORT',
       'legacy-import', NOW(3), NOW(3)
FROM tmp_legacy_translations t
         JOIN i18n_key k ON k.full_key = t.full_key
ON DUPLICATE KEY UPDATE value       = VALUES(value),
                        format      = 'PLAIN',
                        status      = 'REVIEWED',
                        source      = 'IMPORT',
                        updated_by  = 'legacy-import',
                        update_time = NOW(3);

-- 8. 汇总输出
SELECT 'legacy_rows'        AS metric, COUNT(*) AS value FROM tmp_legacy_src
UNION ALL
SELECT 'keys_imported', COUNT(*) FROM tmp_legacy_final
UNION ALL
SELECT 'translations_imported', COUNT(*) FROM tmp_legacy_translations
UNION ALL
SELECT 'issues', COUNT(*) FROM tmp_legacy_issues;

SELECT pid, reason, detail FROM tmp_legacy_issues ORDER BY pid, reason;
