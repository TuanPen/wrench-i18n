# wrench-i18n

扳手项目（Wrench）可复用的多语言组件：**控制面在线热配置 + 数据面运行时转换（代理接入或标准 transform 接口）**，DDD 六边形架构。

- 包名：`vip.changpeng.myi18n`
- JDK 17 · Spring Boot 3.2.12 · Maven 多模块
- 当前进度：**M0–M4 已完成**（`mvn package` 通过，59 个单测通过；控制面/数据面/代理壳冒烟通过；旧数据导入脚本与 `${module.label}` 兼容方言验证通过）

## 设计决策

| 项 | 结论 |
|---|---|
| 接入方式 | 网关没有后置扩展点也不能缓冲响应 → **翻译代理壳**：网关只把需要国际化的路由目标指向数据面，数据面转发原上游并在回程转换；标准 `POST /inner/v1/transform` 保留 |
| 词典存储/分发 | 控制面 MySQL 存草稿/规则；快照产物按 `sha256` 内容寻址写**本地目录**（默认）或 **S3 兼容对象存储（MinIO）**；数据面经分发接口 HTTP 拉取。**不使用配置中心**，v1 不使用 Redis |
| 大词库 | 按 `(namespace, locale, bucket)` 分片、只传变化分片、侧车本地盘缓存 + 内存 LRU + 惰性编译 |
| 失败策略 | 翻译侧任何异常一律原样透传；生产不泄露原始标记；应急总闸秒级生效 |
| 旧项目 | 原 `D:\IdeaProjects\myi18n` 不修改，不复用其实现；旧数据 M4 通过导入脚本迁移 |

完整设计见 [`docs/design.md`](docs/design.md)，表结构见 [`docs/sql/schema.sql`](docs/sql/schema.sql)。

## 模块

```
wrench-i18n/
├── wrench-i18n-types            # 统一响应、响应码、业务异常
├── wrench-i18n-domain           # shared · catalog · policy · release · runtime
├── wrench-i18n-api              # 协议常量、DTO
├── wrench-i18n-case             # 用例编排
├── wrench-i18n-infrastructure   # adapter/{port,repository} · dao(+po) · gateway(+dto) · config
├── wrench-i18n-trigger          # http/{admin,inner,distribution,proxy} · job
├── wrench-i18n-control-app      # 启动壳 1：控制面（管理 API / 控制台 / 发布 / 分发）:18081
├── wrench-i18n-sidecar-app      # 启动壳 2：数据面 + 代理壳 :18080
└── docs/                        # design.md · sql/schema.sql · dev-ops/docker-compose.yml
```

依赖方向：`app → trigger → api → case → domain → types`，`infrastructure → domain`；`domain` 不依赖 Web/ORM/JSON/基础设施。

## 快速开始

```bash
# 1) 编译并运行单测（当前 59 个：共享内核 25 + 领域 29 + 用例 2 + 基础设施 3）
mvn test

# 2) 打包两个启动壳
mvn -DskipTests package

# 3) 本地依赖（MySQL 8；MinIO 仅 distribution.type=s3 时需要）
cd docs/dev-ops && docker compose up -d mysql

# 4) 初始化数据库（compose 已自动挂载；手工执行：docker exec -i <mysql容器> mysql -uroot -proot < docs/sql/schema.sql）
MYSQL_PORT=3306 MYSQL_USER=root MYSQL_PASSWORD=root \
  java -jar wrench-i18n-control-app/target/wrench-i18n-control-app-1.0.0-SNAPSHOT.jar

# 5) 启动数据面（默认 127.0.0.1:18080，首次启动即从控制面拉取快照；远程多实例改 server.address=0.0.0.0）
java -jar wrench-i18n-sidecar-app/target/wrench-i18n-sidecar-app-1.0.0-SNAPSHOT.jar \
  --wrench.i18n.sidecar.internal-token=smoke-token \
  --wrench.i18n.sidecar.distribution.base-url=http://127.0.0.1:18081

# 6) 查看数据面状态（ready/version/应急总闸/已加载分片）
curl -s http://127.0.0.1:18080/inner/v1/status
```

**数据面行为要点**

- 快照按指针同步：启动先读本地缓存（`data-dir/{pointer.json,manifests,blobs}`），可离线启动；轮询周期 10s + 随机抖动，只补拉本地缺失的 blob，校验 sha256 后整本原子替换。
- 分片按 `(namespace, locale, bucket)` 惰性加载并受 `index.memory-budget-mb` LRU 限制；升级/回滚/应急总闸在下一次轮询自动生效，无需重启。
- 转换失败一律原样透传：未就绪返回 `degraded`，不可翻译/已带 `X-I18n-Applied`/请求 `X-I18n: off`/超限/压缩/非 JSON 返回 `skip`，无标记且无字段规则返回 `miss`；命中返回 `hit` + 新 body + 头改写说明。

## M3 代理接入

网关只把需要国际化的路由目标指向数据面（不改写路径）；数据面按 `proxy.routes` 最长前缀匹配转发回原上游，并在回程翻译：

```yaml
wrench:
  i18n:
    sidecar:
      proxy:
        enabled: true
        connect-timeout-ms: 1000
        read-timeout-ms: 5000
        max-request-bytes: 1048576
        routes:
          - id: order
            match-prefix: /api/order/
            upstream: http://order-service:8080
            default-locale: zh-CN
```

- 请求：方法/路径/query/body 原样转发，剔除 hop-by-hop、`X-I18n-*`、`X-Internal-Token` 与 `Accept-Encoding`；重算 `X-Forwarded-For/Proto`；body 超 `max-request-bytes` 返回 `413`。
- 响应：JSON/`+json`/text、`identity` 编码、未带 `X-I18n-Applied`、未 `X-I18n: off` 且不超过 `body.max-bytes` 时缓冲调用转换；命中写新 body + `Content-Language`/`X-I18n-Applied`/`X-I18n-Status`、合并 `Vary`、删 `ETag/Content-MD5` 并重算 `Content-Length`；未命中返回原文与原响应头；超限、压缩、非文本、SSE 或流式响应直接透传。
- 错误：未命中路由 `404`、请求体过大 `413`、上游不可达 `502`、上游超时 `504`；上游 4xx/5xx 与响应体原样透传。
- 数据面异常不会返回给用户：转换失败沿用上游原文，只有代理本身不可用才由网关/调用方感知。

## M1 控制面 API（`/api/v1/admin`，统一返回 `Response<T>`）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET/PUT | `/namespaces` | 命名空间列表/保存 |
| GET/PUT | `/locales` | 语言注册列表/保存（校验别名互斥、回退存在且无环） |
| GET/POST | `/keys`、`/keys/{id}` | 词条列表/详情/新建更新（校验格式、ICU 语法、占位符签名一致、长度） |
| PUT | `/keys/{id}/translations/{locale}` | 单条译文保存（值/格式未变保留原审校状态） |
| POST | `/keys/{id}/translations/{locale}/review`、`/keys/{id}/deprecate` | 审校 / 废弃 |
| GET/PUT | `/rules` | 规则集读取 / 整表保存（顺序即优先级，遮蔽冲突拦截） |
| GET/PUT/DELETE | `/mapping-sets` | 映射集（精确值，重复冲突拦截） |
| POST | `/releases/validate`、`/releases/publish`、`/releases/{version}/rollback` | 校验 / 发布 / 回滚（指针 CAS） |
| GET | `/releases`、`/releases/{version}`、`/pointer`、`/audits` | 版本、指针、审计查询 |
| POST | `/pointer/emergency-disable`、`/pointer/emergency-enable` | 应急总闸 |

操作人通过请求头 `X-Operator` 传入（默认 `admin`）。数据面分发接口：`GET /inner/v1/distribution/{pointer|manifests/{version}|blobs/{sha256}}`（`X-Internal-Token`，与 `I18N_INTERNAL_TOKEN` 对应）。

**分发存储切换**：默认 `wrench.i18n.control.distribution.type=local`（写 `local-dir` 目录）；设为 `s3` 时使用 MinIO / S3 兼容存储（`distribution.s3.*`，环境变量 `MINIO_ENDPOINT/MINIO_ACCESS_KEY/MINIO_SECRET_KEY/MINIO_BUCKET/MINIO_REGION`），分发接口从对象存储读取并转发，数据面无需感知。

## 数据面端口与路径

| 路径 | 用途 |
|---|---|
| `/inner/v1/transform` | 标准转换接口（原始 body + `X-I18n-*` 元数据头；响应 `X-I18n-Changed/Verdict/Version/Delta`） |
| `/inner/v1/locale/resolve` | 语言协商（可选，入口提前判定） |
| `/inner/v1/status` | 版本、应急标志、缓存状态 |
| `/api/**`（按 `proxy.routes` 配置） | 代理入口：转发上游 → 回程转换 → 返回 |

## 旧数据迁移（M4）

旧 `t_i18n_allocate` → 新 `i18n_key` / `i18n_translation` 的导入脚本见 [`docs/migration/import_legacy_i18n.sql`](docs/migration/import_legacy_i18n.sql)：

- 语言码 `CN/US/GB` → `zh-CN/en-US/en-GB`；`to_web=1` → `web`，`module=exception` → `err`，其余 → `default`；
- 旧 `${module.label}` 写入 `legacy_keys` 并随快照构建进 `legacyAliases` 索引；数据面 `LegacyMarkerDialectStrategy` 只替换索引中存在的旧标记，用户内容里的 `${快递柜}` 等原样保留；
- 导入过程产生的问题（未知语言码、超长译文、规范化后 key 冲突）汇总在 `tmp_legacy_issues` 输出中；
- 下线步骤、灰度顺序与回滚点见 [`docs/migration/decommission-checklist.md`](docs/migration/decommission-checklist.md)。

## 交付与运维

- 镜像：根目录 `Dockerfile`，`--build-arg APP_MODULE=wrench-i18n-control-app|wrench-i18n-sidecar-app` 复用；
- 运维手册（配置、发布/回滚/应急、监控告警、故障处理、备份）：[`docs/runbook.md`](docs/runbook.md)。

## 文档

- [设计说明（B 方案 · DDD）](docs/design.md)
- [数据库表结构](docs/sql/schema.sql)
- [本地依赖 compose（MySQL + MinIO）](docs/dev-ops/docker-compose.yml)
- [运维手册（Runbook）](docs/runbook.md)
- [旧数据导入脚本](docs/migration/import_legacy_i18n.sql)
- [旧服务下线清单](docs/migration/decommission-checklist.md)
