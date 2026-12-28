# wrench-i18n

扳手项目（Wrench）可复用的多语言组件：**控制面在线热配置 + 数据面运行时转换（代理接入或标准 transform 接口）**，DDD 六边形架构。

- 包名：`vip.changpeng.myi18n`
- JDK 17 · Spring Boot 3.5.16 · Maven 多模块
- 当前进度：**M0–M3 已完成**（组件 89 个单测 + 控制台 Testcontainers 端到端集成测试通过）；交付 `Dockerfile`、运维手册、Spring Cloud Gateway 薄钩子、CI/发布流水线与私服发布能力；不包含旧项目兼容/迁移

## 设计决策

| 项 | 结论 |
|---|---|
| 接入方式 | 网关没有后置扩展点也不能缓冲响应 → **翻译代理壳**：网关只把需要国际化的路由目标指向数据面，数据面转发原上游并在回程转换；标准 `POST /inner/v1/transform` 保留 |
| 词典存储/分发 | 控制面 MySQL 存草稿/规则；快照产物按 `sha256` 内容寻址写**本地目录**（默认）或 **S3 兼容对象存储（MinIO）**；数据面经分发接口 HTTP 拉取。**不使用配置中心**，v1 不使用 Redis |
| 大词库 | 按 `(namespace, locale, bucket)` 分片、只传变化分片、侧车本地盘缓存 + 内存 LRU + 惰性编译 |
| 失败策略 | 翻译侧任何异常一律原样透传；生产不泄露原始标记；应急总闸开启后统一按默认语言（`en-US`）渲染并秒级生效 |
| 旧项目 | 全新设计，不兼容旧 myi18n 的标记、旧语言头与旧表；统一使用 `$i18n{namespace.module.name}` 与 BCP 47 语言标签 |

完整设计见 [`docs/design.md`](docs/design.md)，表结构由独立控制台项目的 Flyway 迁移脚本统一维护（`wrench-i18n-console/wrench-i18n-console-admin/src/main/resources/db/migration`），本仓库 `docs/sql/schema.sql` 仅保留指引。

## 与管理控制台的关系

管理控制台（配置页面 + 登录/用户/角色/菜单 + 发布回滚操作界面）是独立项目，位于 `D:/IdeaProjects/wrench-i18n-console`，前端和后台都在那个工程里，通过 Maven 依赖引入本组件的控制面库（`wrench-i18n-{types,api,domain,case,infrastructure,trigger}`，传递依赖 `wrench-i18n-runtime`）。本仓库不包含任何控制台模块，也不单独提供控制面启动壳，保持纯组件定位：**核心库、数据面、网关薄钩子都不依赖控制台**；管理 API、发布/回滚与分发接口的实现仍在控制面库（`trigger.http.admin/distribution` + `cases`/`domain`/`infrastructure`），由控制台进程装配启动。

## 模块

```
wrench-i18n/
├── wrench-i18n-types            # 统一响应、响应码、业务异常
├── wrench-i18n-protocol         # 对外/数据面协议：协议常量 · 内部 DTO · 压缩工具 · 标记构造器（无控制面依赖）
├── wrench-i18n-core             # 控制面/数据面共享内核：快照清单·规则/映射模型·语言标签与模板值对象（无 Web/ORM）
├── wrench-i18n-api              # 管理端 DTO（仅控制面使用）
├── wrench-i18n-runtime          # 数据面运行时：domain.runtime · cases.runtime · 快照缓存/分发 · inner/proxy 接口与任务
├── wrench-i18n-domain           # 控制面领域：catalog · policy · release（依赖 core 共享内核，不依赖 runtime）
├── wrench-i18n-case             # 控制面用例：catalog · policy · release
├── wrench-i18n-infrastructure   # 控制面适配：dao(+po) · mapper · adapter · gateway · config
├── wrench-i18n-trigger          # 控制面入口：http/{admin,distribution}
├── wrench-i18n-sidecar-app      # 数据面启动壳（只依赖 runtime）:18080
├── wrench-i18n-gateway-hook     # 可选：Spring Cloud Gateway 薄钩子（hook-core + 过滤器 + 自动装配）
└── docs/                        # design.md · runbook.md · sql/ · dev-ops/
```

依赖方向：`sidecar-app → runtime → api/protocol/core/types`（`api` 仍携带控制面模拟 DTO，阶段 2 再迁出）；控制面 `trigger → case → domain → core`，`infrastructure → domain/core`，**控制面四模块不再依赖 `runtime`**；`runtime` 不依赖 MyBatis/MySQL/MinIO/控制面，`domain` 不依赖 Web/ORM/JSON/基础设施。`gateway-hook` 是独立可选模块，只依赖 `protocol`（协议常量/内部 DTO/压缩工具）+ JDK `HttpClient`，不依赖 `api`/`domain`/`case`/`runtime`/`sidecar`。

## 快速开始

```bash
# 1) 编译并运行单测（当前 89 个）
mvn test

# 2) 打包数据面启动壳
mvn -DskipTests package

# 3) 启动控制面：使用独立控制台项目（默认 8080，提供管理 API、发布与分发接口）
#    先按 D:/IdeaProjects/wrench-i18n-console/README.md 初始化数据库并执行 mvn -B -DskipTests package 后启动

# 4) 启动数据面（默认 127.0.0.1:18080，首次启动即从控制面拉取快照；远程多实例改 server.address=0.0.0.0）
java -jar wrench-i18n-sidecar-app/target/wrench-i18n-sidecar-app-1.0.0-SNAPSHOT.jar \
  --wrench.i18n.sidecar.internal-token=smoke-token \
  --wrench.i18n.sidecar.distribution.base-url=http://127.0.0.1:8080

# 5) 查看数据面状态（ready/version/应急总闸/已加载分片）
curl -s http://127.0.0.1:18080/inner/v1/status
```

**数据面行为要点**

- 快照按指针同步：启动先读本地缓存（`data-dir/{pointer.json,manifests,blobs}`），可离线启动；轮询周期 10s + 随机抖动，只补拉本地缺失的 blob，校验 sha256 后整本原子替换。
- 分片按 `(namespace, locale, bucket)` 惰性加载并受 `index.memory-budget-mb` LRU 限制；可配置 `index.preload-namespaces` / `index.preload-locales` 在启动/刷新时预热匹配分片（空列表表示不限制对应维度，两者都空不预热）；升级/回滚/应急总闸在下一次轮询自动生效，无需重启。
- 应急总闸开启时不再透传原文：忽略请求语言与规则门禁，统一按 `transform.emergency-locale`（默认 `en-US`）渲染标记与字段映射/格式化，缺词降级为可读 key，不返回 `$i18n{...}` 原始标记。
- 转换失败一律原样透传；无快照时返回 `degraded` 并把有效 `$i18n{key}` 清洗为可读 key（不返回原始标记），不可翻译/已带 `X-I18n-Applied`/请求 `X-I18n: off`/超限/非 JSON 返回 `skip`，无标记且无字段规则返回 `miss`；命中返回 `hit` + 新 body + 头改写说明。
- 缺失词条统计：渲染缺词时按 `namespace|key|locale` 在内存累计，`missing-report.interval-ms`（默认 15s）批量上报 `POST /inner/v1/distribution/missing-keys`，控制台落 `i18n_missing_key_stat` 并在「缺失词条」页展示。
- 转换模拟器：数据面新增 `POST /inner/v1/simulate`（复用同一转换管线，额外返回命中规则、渲染/缺失词条、映射/格式化命中数与最终 body）；控制台 `/api/v1/admin/simulate` 代理调用数据面并保存调试样例到 `i18n_simulate_sample`，配置 `wrench.i18n.control.simulate.sidecar-url`（默认 `http://127.0.0.1:18080`）与 `timeout-ms`（默认 3000）。
- 多作用域（品牌/租户）：控制面 `/api/v1/admin/scopes` 维护作用域，发布/回滚/审批/应急按 `scope` 隔离；数据面通过 `wrench.i18n.sidecar.release-scope`（`I18N_RELEASE_SCOPE`，默认 `default`）绑定作用域。
- 翻译协作：`/api/v1/admin/collab/**` 提供术语库、翻译记忆、机翻（`wrench.i18n.control.collab.mt.endpoint`）与审校任务；优选术语由发布门禁强制生效。
- 可观测：数据面暴露 `/actuator/health`、`/actuator/metrics`、`/actuator/prometheus`，含 `wrench_i18n_transform_total{verdict}`、`wrench_i18n_transform_duration`、`wrench_i18n_transform_missing_total`、`wrench_i18n_snapshot_ready/version/emergency/loaded_shards`、`wrench_i18n_snapshot_refresh_total{result}`。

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
- 响应：JSON/`+json`/text、`identity` 或 `gzip`/`deflate` 编码（超出上限则回退透传）、未带 `X-I18n-Applied`、未 `X-I18n: off` 且不超过 `body.max-bytes` 时缓冲（必要时有界解压）调用转换，改写后移除 `Content-Encoding` 并重算长度；命中写新 body + `Content-Language`/`X-I18n-Applied`/`X-I18n-Status`、合并 `Vary`、删 `ETag/Content-MD5` 并重算 `Content-Length`；未命中返回原文与原响应头；超限、压缩、非文本、SSE 或流式响应直接透传。
- 错误：未命中路由 `404`、请求体过大 `413`、上游不可达 `502`、上游超时 `504`；上游 4xx/5xx 与响应体原样透传。
- 数据面异常不会返回给用户：转换失败沿用上游原文，只有代理本身不可用才由网关/调用方感知。

## M1 控制面 API（`/api/v1/admin`，统一返回 `Response<T>`）

> 接口实现位于核心库；运行态由独立控制台项目装配并提供服务（默认 8080，`/api/v1/admin/**` 需控制台登录令牌）。

| 方法 | 路径 | 说明 |
|---|---|---|
| GET/PUT | `/namespaces` | 命名空间列表/保存 |
| GET/PUT | `/locales` | 语言注册列表/保存（校验别名互斥、回退存在且无环） |
| GET/POST | `/keys`、`/keys/{id}` | 词条列表/详情/新建更新（校验格式、ICU 语法、占位符签名一致、长度） |
| PUT | `/keys/{id}/translations/{locale}` | 单条译文保存（值/格式未变保留原审校状态） |
| POST | `/keys/{id}/translations/{locale}/review`、`/keys/{id}/deprecate` | 审校 / 废弃 |
| GET/PUT | `/rules` | 规则集读取 / 整表保存（顺序即优先级，遮蔽冲突拦截） |
| GET/PUT/DELETE | `/mapping-sets` | 映射集（精确值，重复冲突拦截） |
| POST | `/releases/validate`、`/releases/publish`、`/releases/{version}/rollback?reason=...` | 校验 / 发布（审批开启时需 `approvalId`）/ 回滚（记录原因） |
| GET | `/releases`、`/releases/{version}`、`/releases/diff?from=&to=`、`/releases/draft-diff?from=`、`/pointer`、`/pointer/status`、`/audits` | 版本、版本差异、草稿与生效版本差异、指针（`/pointer/status` 任意登录用户可读应急状态）、审计查询 |
| GET/POST | `/releases/approvals`、`/releases/approvals/{id}/approve\|reject\|cancel` | 发布审批与定时发布（提交 `publishAt` 可选；审批需 `i18n:release:approve`，审批人不能与申请人相同） |
| GET/POST | `/keys/export?format=csv\|json`、`/keys/import` | 词条导出/导入（CSV/JSON，multipart，`overwrite` 控制覆盖） |
| POST | `/keys/batch/review`、`/keys/batch/deprecate`、`/keys/batch/copy-translations` | 批量审校、批量废弃、按语言复制译文 |
| GET | `/missing-keys` | 线上缺失词条统计（按次数倒序） |
| POST/GET/DELETE | `/simulate`、`/simulate/samples` | 转换模拟器（返回最终 body 与命中规则/词条/映射/格式化诊断）与调试样例管理 |
| POST | `/pointer/emergency-disable?reason=...&until=...`、`/pointer/emergency-enable` | 应急总闸（开启必须填写原因，可选 `until` 到期自动恢复，均写入审计） |

权限与审计：管理接口按 `i18n:*` 权限串鉴权（控制台 `@ss.hasPermi` + 角色菜单）；控制台初始化脚本预置「国际化管理员/国际化编辑/国际化译员」三个角色，译员仅可维护与审校译文，编辑不能操作应急总闸；词条、译文、命名空间、语言、规则、映射、导入导出、发布/回滚/应急的全部写操作都会写入审计日志（操作人来自 `X-Operator`，控制台自动补登录用户名）。控制台默认开启 `require-reviewed=true`，存在未审校译文时发布会校验失败。

操作人通过请求头 `X-Operator` 传入（默认 `admin`）。数据面分发接口：`GET /inner/v1/distribution/{pointer|manifests/{version}|blobs/{sha256}}`（`X-Internal-Token`，与 `I18N_INTERNAL_TOKEN` 对应）。

**内部接口令牌**：配置 `wrench.i18n.sidecar.internal-token`（环境变量 `I18N_INTERNAL_TOKEN`）后，数据面的 `/inner/v1/{transform,simulate,status,locale/resolve}` 必须携带相同 `X-Internal-Token`，缺失或不一致返回 `401`。网关薄钩子通过 `wrench.i18n.hook.internal-token` 携带，控制台模拟器通过 `wrench.i18n.control.simulate.internal-token`（默认复用控制面 `I18N_INTERNAL_TOKEN`）携带。未配置令牌时仅建议回环/本地开发；生产 profile 数据面与控制台均会拒绝启动。

**分发存储切换**：默认 `wrench.i18n.control.distribution.type=local`（写 `local-dir` 目录）；设为 `s3` 时使用 MinIO / S3 兼容存储（`distribution.s3.*`，环境变量 `MINIO_ENDPOINT/MINIO_ACCESS_KEY/MINIO_SECRET_KEY/MINIO_BUCKET/MINIO_REGION`），分发接口从对象存储读取并转发，数据面无需感知。

## 数据面端口与路径

| 路径 | 用途 |
|---|---|
| `/inner/v1/transform` | 标准转换接口（原始 body + `X-I18n-*` 元数据头；响应 `X-I18n-Changed/Verdict/Version/Delta`；需 `X-Internal-Token`，未配置令牌时除外） |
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
- 只处理白名单路由内、JSON/`+json`/`text/plain`、`identity`/`gzip`/`deflate` 编码（解压后超限或失败回退原样透传）、未带 `X-I18n-Applied` 的响应；其余流式透传；
- 有界缓冲：≤ `max-body-bytes` 尝试转换，未知长度/超限自动切为流式透传；
- 异步调用 + 超时 + 轻量熔断；失败/超时/熔断/数据面无快照一律返回上游原文，不改状态码；
- 不改业务上游代码；与代理模式同一协议、同一份快照，只是调用位置从数据面转到网关插件。
- 压缩顺序：钩子 order=-100 早于 `NettyWriteResponseFilter`，推荐由 Spring Boot `server.compression` 在钩子之后压缩；不要在钩子之前压缩响应；路由可加 `RemoveRequestHeader=Accept-Encoding` 减少一次解压（详见 `docs/performance-evaluation.md`）。

演示项目（独立目录）：`D:/IdeaProjects/wrench-i18n-scg-demo`（Spring Boot 3.2.12 / Spring Cloud 2023.0.3，`demo-gateway:18082` + `demo-upstream:19090`），启动与验证步骤见项目内 `README.md`。

## 交付与运维

- 镜像：根目录 `Dockerfile`，仅构建数据面 `--build-arg APP_MODULE=wrench-i18n-sidecar-app`；控制面镜像由控制台项目构建；
- 数据面包体：只含 `runtime/types/api` 与 Web/Actuator，不再包含控制面、MyBatis、MySQL、MinIO（fat jar 约 27MB，较拆分前 46MB 下降）；编排脚本：`scripts/e2e-smoke.sh`（主链路冒烟，14 项，含 gzip 响应）、`scripts/load-test.mjs`（转换吞吐/P99 基线，结果见 [`docs/load-baseline.md`](docs/load-baseline.md)）；CI 工作流见 `.github/workflows/ci.yml`（测试、打包、构建镜像、Trivy SBOM）；发布流水线见 `.github/workflows/release.yml`（`v*` tag 发布组件到私服、推送数据面镜像到 GHCR、SBOM）；
- 私服与集成测试：核心库发布到 Nexus/Artifactory 与凭据配置见 [`docs/private-maven-repo.md`](docs/private-maven-repo.md)；控制台 Testcontainers E2E（MySQL + Redis + 数据面同步/转换/热更新/回滚/应急/权限/多作用域/协作）位于控制台仓库 `ConsoleSidecarE2ETest`；
- 使用侧工具：`wrench-i18n-protocol` 的 `I18nMarker` 构造 `$i18n{key; args}`（仍可用 `wrench-i18n-api` 传递引入）；`GET /api/v1/admin/keys/constants?format=ts|java|json` 导出 key 常量；CI 校验脚本 `node scripts/key-check.mjs --src ./src,./web/src --keys i18n-keys.json`（导出词条：`GET /api/v1/admin/keys/export?format=json`）；支持环境变量/参数与自测 `node --test scripts/key-check.test.mjs`；
- 运维手册（配置、发布/回滚/应急、监控告警、故障处理、备份）：[`docs/runbook.md`](docs/runbook.md)；
- Spring Cloud Gateway 薄钩子演示项目：`D:/IdeaProjects/wrench-i18n-scg-demo`。

## 文档

- [设计说明（B 方案 · DDD）](docs/design.md)
- [数据库表结构说明（唯一维护源为控制台 Flyway 迁移）](docs/sql/schema.sql)
- [本地依赖 compose（MySQL + MinIO）](docs/dev-ops/docker-compose.yml)
- [压测基线](docs/load-baseline.md)
- [性能与压缩响应评估（AR-9）](docs/performance-evaluation.md)
- [私服发布与私有依赖消费 / Testcontainers 集成测试](docs/private-maven-repo.md)
- [运维手册（Runbook）](docs/runbook.md)

## 相关项目

- 管理控制台（前后端/初始化脚本）：`D:/IdeaProjects/wrench-i18n-console`
- Spring Cloud Gateway 薄钩子演示：`D:/IdeaProjects/wrench-i18n-scg-demo`
