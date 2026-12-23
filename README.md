# wrench-i18n

扳手项目（Wrench）可复用的多语言组件：**控制面在线热配置 + 数据面运行时转换（代理接入或标准 transform 接口）**，DDD 六边形架构。

- 包名：`vip.changpeng.myi18n`
- JDK 17 · Spring Boot 3.5.16 · Maven 多模块
- 当前进度：**M0–M3 已完成**（`mvn package` 通过，61 个单测通过；控制面/数据面/代理壳冒烟通过）；另交付 `Dockerfile`、运维手册与可选的 Spring Cloud Gateway 薄钩子模块；不包含旧项目兼容/迁移

## 设计决策

| 项 | 结论 |
|---|---|
| 接入方式 | 网关没有后置扩展点也不能缓冲响应 → **翻译代理壳**：网关只把需要国际化的路由目标指向数据面，数据面转发原上游并在回程转换；标准 `POST /inner/v1/transform` 保留 |
| 词典存储/分发 | 控制面 MySQL 存草稿/规则；快照产物按 `sha256` 内容寻址写**本地目录**（默认）或 **S3 兼容对象存储（MinIO）**；数据面经分发接口 HTTP 拉取。**不使用配置中心**，v1 不使用 Redis |
| 大词库 | 按 `(namespace, locale, bucket)` 分片、只传变化分片、侧车本地盘缓存 + 内存 LRU + 惰性编译 |
| 失败策略 | 翻译侧任何异常一律原样透传；生产不泄露原始标记；应急总闸秒级生效 |
| 旧项目 | 全新设计，不兼容旧 myi18n 的标记、旧语言头与旧表；统一使用 `$i18n{namespace.module.name}` 与 BCP 47 语言标签 |

完整设计见 [`docs/design.md`](docs/design.md)，表结构见 [`docs/sql/schema.sql`](docs/sql/schema.sql)。

## 控制台（Wrench i18n Console）

- 前端：`docs/wrench-i18n-console-web`（基于 Vue3 + Vite + Element Plus 改造，已清理为最小壳并新增国际化页面：词条译文、命名空间、语言、映射、规则、发布回滚、审计），页面标题与包名统一为 `Wrench i18n` / `wrench-i18n-console`。
- 后端：`wrench-i18n-console-{common,system,framework,admin}` 四个模块（控制台 Spring Boot 3.5.16 底座，端口 8080），复用本工程核心库（types/domain/api/case/infrastructure/trigger），同时托管控制台系统管理接口与国际化控制面 `/api/v1/admin/**`、分发接口 `/inner/v1/distribution/**`；数据面 `wrench-i18n-sidecar-app` 只依赖核心库，不依赖控制台模块。

## 模块

```
wrench-i18n/
├── wrench-i18n-types            # 统一响应、响应码、业务异常
├── wrench-i18n-domain           # shared · catalog · policy · release · runtime
├── wrench-i18n-api              # 协议常量、DTO
├── wrench-i18n-case             # 用例编排
├── wrench-i18n-infrastructure   # adapter/{port,repository} · dao(+po) · gateway(+dto) · config
├── wrench-i18n-trigger          # http/{admin,inner,distribution,proxy} · job
├── wrench-i18n-console-common   # 控制台通用工具（控制台底座）
├── wrench-i18n-console-system   # 控制台系统管理（用户/角色/菜单/日志）
├── wrench-i18n-console-framework# 控制台安全/数据源/缓存配置
├── wrench-i18n-console-admin    # 启动壳 1：控制台 + 控制面 :8080
├── wrench-i18n-sidecar-app      # 启动壳 2：数据面 + 代理壳 :18080
├── wrench-i18n-gateway-hook     # 可选：Spring Cloud Gateway 薄钩子（hook-core + 过滤器 + 自动装配）
└── docs/                        # design.md · runbook.md · dev-ops/ · console/ · sql/ · wrench-i18n-console-web/
```

依赖方向：`app → trigger → api → case → domain → types`，`infrastructure → domain`；`domain` 不依赖 Web/ORM/JSON/基础设施。`gateway-hook` 是独立可选模块，只依赖 `api`（协议常量/DTO）+ JDK `HttpClient`，不依赖 `domain`/`case`/`sidecar`。

## 快速开始

```bash
# 1) 编译并运行单测（当前 61 个：共享内核 25 + 领域 24 + 用例 2 + 基础设施 3 + gateway-hook 7）
mvn test

# 2) 打包两个启动壳
mvn -DskipTests package

# 3) 本地依赖（MySQL 8；MinIO 仅 distribution.type=s3 时需要）
cd docs/dev-ops && docker compose up -d mysql

# 4) 准备控制台数据库（MySQL + Redis）：控制台底座表 + 国际化表 + 菜单
#    mysql -uroot -p <docs/sql/console/console_base.sql 所在库>
#    按 docs/sql/console/README 说明依次导入 console_base.sql、wrench_i18n_tables.sql、wrench_i18n_console_menu.sql
MYSQL_PORT=3306 MYSQL_USER=root MYSQL_PASSWORD=root REDIS_PORT=6379 \
I18N_INTERNAL_TOKEN=smoke-token \
  java -jar wrench-i18n-console-admin/target/wrench-i18n-console-admin.jar

# 5) 启动数据面（默认 127.0.0.1:18080，首次启动即从控制台分发接口拉取快照；远程多实例改 server.address=0.0.0.0）
java -jar wrench-i18n-sidecar-app/target/wrench-i18n-sidecar-app-1.0.0-SNAPSHOT.jar \
  --wrench.i18n.sidecar.internal-token=smoke-token \
  --wrench.i18n.sidecar.distribution.base-url=http://127.0.0.1:8080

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

## Spring Cloud Gateway 薄钩子（可选）

网关具备响应后置扩展点时，可以不再走代理路由，改为在网关响应出口加一个薄过滤器，调用已有 `/inner/v1/transform`：

```xml
<dependency>
    <groupId>vip.changpeng</groupId>
    <artifactId>wrench-i18n-gateway-hook</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

```yaml
wrench:
  i18n:
    hook:
      enabled: true
      sidecar-url: http://127.0.0.1:18080
      connect-timeout-ms: 50
      read-timeout-ms: 30        # 单次调用总超时上限，生产建议 30-50ms
      max-body-bytes: 262144
      route-patterns:
        - /api/order/**
      circuit-breaker-threshold: 5
      circuit-breaker-open-ms: 5000
```

- 自动装配 `I18nGatewayHookFilter`（Spring Cloud Gateway `GlobalFilter`，order=-100，早于 `NettyWriteResponseFilter`）；
- 只处理白名单路由内、JSON/`+json`/`text/plain`、`identity` 编码、未带 `X-I18n-Applied` 的响应；其余流式透传；
- 有界缓冲：≤ `max-body-bytes` 尝试转换，未知长度/超限自动切为流式透传；
- 异步调用 + 超时 + 轻量熔断；失败/超时/熔断/数据面无快照一律返回上游原文，不改状态码；
- 不改业务上游代码；与代理模式同一协议、同一份快照，只是调用位置从数据面转到网关插件。

演示项目（独立目录）：`D://IdeaProjects//wrench-i18n-scg-demo`（Spring Boot 3.2.12 / Spring Cloud 2023.0.3，`demo-gateway:18082` + `demo-upstream:19090`），启动与验证步骤见项目内 `README.md`。

## 交付与运维

- 镜像：根目录 `Dockerfile`，`--build-arg APP_MODULE=wrench-i18n-console-admin|wrench-i18n-sidecar-app` 复用；
- 运维手册（配置、发布/回滚/应急、监控告警、故障处理、备份）：[`docs/runbook.md`](docs/runbook.md)；
- Spring Cloud Gateway 薄钩子演示项目：`D://IdeaProjects//wrench-i18n-scg-demo`。

## 文档

- [设计说明（B 方案 · DDD）](docs/design.md)
- [数据库表结构](docs/sql/schema.sql)
- [本地依赖 compose（MySQL + MinIO）](docs/dev-ops/docker-compose.yml)
- [运维手册（Runbook）](docs/runbook.md)

## 控制台后端（整合控制台）

- 模块：`wrench-i18n-console-common / system / framework / admin`，统一继承本仓库父 POM（Spring Boot 3.5.16），artifactId 改为 `wrench-i18n-console-*`，Java 包名保留 `vip.changpeng.myi18n.console.*`。
- 启动类 `vip.changpeng.myi18n.console.WrenchI18nConsoleApplication` 精确扫描 `vip.changpeng.myi18n.console` 与国际化控制面包（admin/distribution/exception/catalog/policy/release/infrastructure control），不加载 runtime/proxy。
- 控制面分发与国际化管理接口解释：管理接口 `/api/v1/admin/**` 走控制台登录鉴权，操作人缺省取当前登录用户名；分发接口 `/inner/v1/distribution/**` 匿名可达但校验 `X-Internal-Token`。
- 初始化脚本：`docs/sql/console/console_base.sql` → `wrench_i18n_tables.sql` → `wrench_i18n_console_menu.sql`；说明见 `docs/console/README.md`。
- 运行依赖：MySQL（默认库 `wrench_i18n_console`）与 Redis（登录令牌）；环境变量见 `docs/console/README.md`。
