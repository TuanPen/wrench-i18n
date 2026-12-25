# wrench-i18n 运维手册（Runbook）

## 1. 组成与端口

| 组件 | 默认端口 | 依赖 | 说明 |
|---|---|---|---|
| 控制台（独立项目 `wrench-i18n-console`） | 8080 | MySQL 8、Redis；本地目录或 S3 兼容存储（可选） | 控制面：控制台页面 + 管理 API、在线配置、发布/回滚、快照产物分发；挂了不影响线上翻译 |
| `wrench-i18n-sidecar-app` | 18080（默认仅 `127.0.0.1`） | 控制面分发接口（仅同步快照时访问） | 数据面：`/inner/v1/transform`、`/inner/v1/locale/resolve`、`/inner/v1/status`、代理入口 `/**` |
| MySQL | 3306 | — | 控制台库 `wrench_i18n_console`（控制台表 + 国际化 13 张表同库），只被控制台访问；表结构与种子由控制台 Flyway 启动时自动迁移（唯一维护源 `wrench-i18n-console/.../db/migration`） |
| Redis | 6379 | — | 仅控制台登录令牌与缓存使用，数据面不访问 |
| 分发存储 | — | 本地磁盘 `distribution.local-dir` 或 MinIO/S3 | 只被控制台写入与读取；数据面不直接访问 |

数据面按网关路由接入，至少部署 2 个实例（或进程守护）：数据面挂了会让指向它的路由不可用；控制面挂了只影响改配置。

> 控制台多实例部署约束：`distribution.type=local` 时产物写在控制台本机目录，多副本且目录不共享会出现分发 404；多实例请使用 `distribution.type=s3`（MinIO/S3）并设置 `I18N_DISTRIBUTION_STRICT=true` 强制校验。单实例或共享卷模式可保持 `local`。

## 2. 构建与镜像

```bash
# 本机打包
mvn -B package

# 数据面镜像（根目录执行）
docker build --build-arg APP_MODULE=wrench-i18n-sidecar-app -t wrench-i18n-sidecar:1.0.0 .
# 控制面镜像由独立控制台项目构建，见该项目 README
```

镜像内 jar 为 `/app/app.jar`，可用 `JAVA_OPTS` 调整堆；数据面本地缓存目录需挂载持久卷（默认 `./data/i18n`）。

## 3. 关键配置

### 3.1 控制面（配置位于独立控制台项目 `wrench-i18n-console`）

| 配置 | 默认 | 说明 |
|---|---|---|
| `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_USER` / `MYSQL_PASSWORD` | `localhost` / `3306` / `root` / `root` | 控制台数据源（库名 `wrench_i18n_console`） |
| `I18N_INTERNAL_TOKEN` | 空 | 分发接口 `X-Internal-Token` 校验；生产必须设置 |
| `I18N_ADMIN_TOKEN` | 空 | 预留管理令牌配置；`/api/v1/admin/**` 由控制台登录鉴权保护 |
| `wrench.i18n.control.distribution.type` / `local-dir` / `strict` | `local` / `./data/distribution` / `false` | `local` 或 `s3`；`strict=true` 时 local 模式拒绝启动；local 启动会打印单实例/共享卷警示 |
| `wrench.i18n.control.distribution.local-dir` | `./data/distribution` | `local` 模式产物目录（需持久化/备份） |
| `MINIO_ENDPOINT` / `MINIO_ACCESS_KEY` / `MINIO_SECRET_KEY` / `MINIO_BUCKET` / `MINIO_REGION` | `http://127.0.0.1:9000` 等 | `s3` 模式使用 |
| `wrench.i18n.control.release.default-locale` | `zh-CN` | 默认语言 |
| `wrench.i18n.control.release.materialize-fallback` | `true` | 构建时把回退译文物化进分片 |
| `wrench.i18n.control.release.require-reviewed` | `true` | 是否要求译文必须 REVIEWED 才能发布（控制台默认开启） |
| `wrench.i18n.control.release.require-approval` | `false` | 发布审批开关（控制台 `I18N_REQUIRE_APPROVAL`）；开启后发布必须携带已通过的 `approvalId`，审批人不能与申请人相同 |
| `console.maintenance.enabled` / `interval-ms` / `initial-delay-ms` | `true` / `10000` / `15000` | 控制台维护任务（定时发布扫描、应急总闸到期自动恢复）；多实例控制台只应在一个实例开启 `enabled=true` |
| `wrench.i18n.control.simulate.sidecar-url` / `timeout-ms` | `http://127.0.0.1:18080` / `3000` | 控制台「转换模拟器」调用的数据面地址与单次超时（环境变量 `I18N_SIDECAR_URL` / `I18N_SIMULATE_TIMEOUT_MS`）；需与控制台配套升级数据面以提供 `/inner/v1/simulate` |
| `wrench.i18n.control.collab.mt.endpoint` / `api-key` / `timeout-ms` | 空 / 空 / `3000` | 机翻 HTTP 接口（`I18N_MT_ENDPOINT` / `I18N_MT_API_KEY` / `I18N_MT_TIMEOUT_MS`）；请求 `{sourceLocale,targetLocale,texts}`，响应 `{translations:[]}`；为空时仅返回未配置错误，机翻结果必须人工审校 |
| `wrench.i18n.control.release.scope` | `default` | 未传 `scope` 参数时的默认发布作用域；控制面支持 `/api/v1/admin/scopes` 维护多作用域 |
| `wrench.i18n.control.simulate.connect-timeout-ms` / `max-retries` / `retry-backoff-ms` | `1000` / `2` / `100` | 模拟接口连接超时、失败重试次数（仅超时/连接失败/429/5xx 重试，总尝试 1+max-retries）与线性退避基数；默认最坏耗时约 9.3s，前端请求超时 15s |
| `wrench.i18n.control.release.max-shard-keys` / `max-shard-bytes` | `5000` / `524288` | 分片上限 |
| `wrench.i18n.control.release.retention-versions` | `5` | 数据面本地保留版本数 |

### 3.2 数据面（`wrench.i18n.sidecar.*`）

| 配置 | 默认 | 说明 |
|---|---|---|
| `server.address` | `127.0.0.1` | 同机部署保持回环；远程多实例改 `0.0.0.0` |
| `server.port` | `18080` | 数据面端口（同机需与网关不同端口） |
| `instance-id` | `local` | 实例标识，用于状态观测与版本收敛 |
| `data-dir` | `./data/i18n` | 本地缓存目录（`pointer.json`、`manifests/`、`blobs/`） |
| `internal-token` | 空 | 与控制面 `I18N_INTERNAL_TOKEN` 一致；配置后 `/inner/v1/{transform,simulate,status,locale/resolve}` 需 `X-Internal-Token`，缺失/不一致返回 401；未配置时生产 profile 拒绝启动并告警 |
| `release-scope` | `default` | 数据面绑定的发布作用域（环境变量 `I18N_RELEASE_SCOPE`），多品牌/租户部署时每个实例指向对应 scope |
| `distribution.base-url` | `http://127.0.0.1:8080` | 控制面地址（控制台服务）；远程模式指向控制台内网地址 |
| `distribution.connect-timeout-ms` / `read-timeout-ms` | `200` / `3000` | 分发调用超时 |
| `poll.enabled` / `poll.interval-ms` / `poll.jitter-ms` | `true` / `10000` / `3000` | 版本轮询 |
| `body.max-bytes` | `262144` | 转换响应体上限，超过直接透传 |
| `index.memory-budget-mb` | `512` | 分片内存缓存预算，超出 LRU 淘汰；建议 ≥ 预热分片总大小 |
| `index.preload-namespaces` / `index.preload-locales` | `[]` / `[]` | 启动/刷新时预热分片：支持 YAML 列表或逗号分隔；为空表示不限制对应维度，两者都为空不预热；例如 `preload-namespaces: [order]`、`preload-locales: [zh-CN, en-US]` |
| `index.retention-versions` | `5` | 本地保留快照版本数 |
| `transform.default-locale` | `zh-CN` | 无快照/无法协商时的兜底语言（无快照 `degraded` 时不翻译，仅将有效 `$i18n{key}` 清洗为可读 key，`X-I18n-Status: degraded`） |
| `transform.emergency-locale` | `en-US` | 应急总闸开启时统一渲染的目标语言（不返回原始标记） |
| `missing-report.enabled` / `interval-ms` | `true` / `15000` | 缺失词条统计上报开关与周期 |
| `management.endpoints.web.exposure.include` | `health,info,metrics,prometheus` | Actuator 暴露端点（生产建议仅内网访问） |
| `proxy.enabled` | `true` | 是否开启代理入口 |
| `proxy.connect-timeout-ms` / `read-timeout-ms` | `1000` / `5000` | 上游连接/读取超时 |
| `proxy.max-request-bytes` | `1048576` | 转发请求体上限，超过返回 413 |
| `body.max-bytes`（代理同时复用为响应上限） | `262144` | 转换与代理响应缓冲上限；上游 gzip/deflate 解压后超限或失败回退原始响应 |
| `proxy.routes[]` | 空 | `id` / `match-prefix` / `upstream` / `default-locale` |

### 3.3 网关薄钩子（可选，Spring Cloud Gateway）

仅当网关采用 Spring Cloud Gateway 且允许在网关进程内加过滤器时使用；此时网关路由直接指向上游，数据面关闭代理（`proxy.enabled=false`）只提供 `/inner/v1/transform`。

网关工程引入依赖：

```xml
<dependency>
  <groupId>vip.changpeng</groupId>
  <artifactId>wrench-i18n-gateway-hook</artifactId>
  <version>1.0.0-SNAPSHOT</version>
</dependency>
```

配置项（`wrench.i18n.hook.*`，自动装配）：

| 配置 | 默认 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否启用钩子自动装配 |
| `sidecar-url` | `http://127.0.0.1:18080` | 数据面地址；同机走回环 |
| `internal-token` | 空 | 调数据面 `/inner/v1/transform` 的 `X-Internal-Token`；数据面配置令牌时必填且保持一致 |
| `connect-timeout-ms` | `50` | 连接超时 |
| `read-timeout-ms` | `30` | 单次调用总超时上限（生产建议 30–50ms） |
| `max-body-bytes` | `262144` | 有界缓冲上限；超限自动切流式透传 |
| `route-patterns` | `[]` | 允许处理的路由 Ant 模式；建议配置白名单 |
| `marker-required` | `false` | 仅响应含 `$i18n{` 才调用（映射/格式化-only 规则保持 false） |
| `route-default-locale` | 空 | 路由默认语言 |
| `circuit-breaker-threshold` | `5` | 连续失败阈值，达到后熔断 |
| `circuit-breaker-open-ms` | `5000` | 熔断打开时长 |

注意：钩子只拦截正常 `writeWith` 响应（`writeAndFlushWith` 流式写出不拦截）；只处理 JSON/`+json`/`text/plain`，支持 `identity`、`gzip`/`x-gzip`、`deflate`（解压后超过 `max-body-bytes` 或失败回退原始响应，不支持 `br`/`zstd`）；失败/超时/熔断均原样透传上游响应，不改变状态码；同一路流量不要同时经过代理与钩子，避免重复转换（`X-I18n-Applied` 会跳过已翻响应）。

压缩顺序：钩子 `order=-100` 早于 `NettyWriteResponseFilter(-1)`；推荐使用 Spring Boot `server.compression`（在钩子之后压缩），不要在钩子之前加响应压缩过滤器；如需避免上游压缩可在路由配置 `RemoveRequestHeader=Accept-Encoding`。详见 `docs/performance-evaluation.md`。

## 4. 首次部署顺序

1. 准备 MySQL 空库 `wrench_i18n_console`（及 Redis），启动控制台后由 Flyway 自动执行迁移（空库 V1→最新；已有库自动 baseline 到 V1 后执行增量；可用 `FLYWAY_ENABLED=false` 关闭）。
2. 启动控制台（默认 8080）并登录，进入「国际化」菜单确认管理接口正常。
3. 配置命名空间、语言、词条、规则、映射集。
4. `POST /api/v1/admin/releases/validate` 通过后 `POST /api/v1/admin/releases/publish`。
5. 启动数据面，检查 `GET /inner/v1/status`：`ready=true` 且 `version` 为刚发布的版本。
6. 按接入形态二选一：
   - 代理接入：网关把目标路由指向数据面（同机 `127.0.0.1:18080`，远程多实例用内网 Service/地址列表），数据面 `proxy.routes` 配好路径前缀到原上游；
   - 薄钩子接入：网关路由直接指向原上游，网关工程引入 `wrench-i18n-gateway-hook` 并配置 `wrench.i18n.hook.*`，数据面 `proxy.enabled=false`。
7. 先接一条低风险路由验证：命中翻译、未命中透传、404/502/504、`X-I18n-Applied` 防二次翻译。

## 5. 日常操作

### 5.1 发布 / 回滚 / 应急

```bash
B=http://127.0.0.1:8080
# 先 POST /login 获取登录令牌，管理接口携带 Authorization: Bearer <token>
# 校验与发布
curl -s -X POST "$B/api/v1/admin/releases/validate" -H "Authorization: Bearer $TOKEN"
curl -s -X POST "$B/api/v1/admin/releases/publish?note=release%20v2" -H "Authorization: Bearer $TOKEN" -H "X-Operator: alice"
# 回滚到指定 READY 版本
curl -s -X POST "$B/api/v1/admin/releases/1/rollback" -H "Authorization: Bearer $TOKEN" -H "X-Operator: alice"
# 应急总闸：数据面下一轮轮询后忽略请求语言与规则，统一按默认语言 en-US 渲染（不返回原始标记），不依赖新发布
# 开启必须传 reason（写入审计），可选 until 到期由控制台维护任务自动关闭；关闭可不传 reason
curl -s -X POST "$B/api/v1/admin/pointer/emergency-disable?reason=rule-misconfig&until=2026-12-25T10:00:00" -H "Authorization: Bearer $TOKEN" -H "X-Operator: ops"
curl -s -X POST "$B/api/v1/admin/pointer/emergency-enable" -H "Authorization: Bearer $TOKEN" -H "X-Operator: ops"
```

- 发布成功即写新 manifest/分片并原子切换指针；数据面在 `poll.interval-ms + poll.jitter-ms` 内自动切换，请求内固定一个版本，不会半新半旧。
- 发布审批（`I18N_REQUIRE_APPROVAL=true` 时）：编辑提交申请 `POST /releases/approvals?note=...&publishAt=2026-12-25T10:00:00` → 管理员（需 `i18n:release:approve`）审批通过 → 按审批单 `POST /releases/publish?approvalId=<id>` 发布；指定 `publishAt` 的审批通过后由控制台维护任务到期自动发布，草稿在审批后被修改会导致发布/定时发布失败并记录原因。草稿改动可在发布前用 `GET /releases/draft-diff` 或控制台「草稿对比」确认。
- 回滚只改指针，旧版本产物与数据面本地缓存仍保留；目标回滚时间约一个轮询周期（建议 SLA ≤ 15s）。
- 应急总闸生效延迟同轮询周期（建议 SLA ≤ 15s）；开启后所有可翻译响应统一输出 `transform.emergency-locale`（默认 `en-US`），响应头 `Content-Language: en-US`，不会再透传 `$i18n{...}` 原始标记；需要立即生效可重启数据面（会先读本地缓存）。
- 应急总闸可设置 `until` 到期时间，控制台维护任务到点自动关闭并写 `EMERGENCY_AUTO_ENABLE` 审计；控制台所有页面顶部展示应急横幅（原因、到期时间与剩余倒计时），关闭后横幅自动消失。

### 5.2 观测

```bash
# 数据面状态（每个实例都看，确认版本收敛；配置了 I18N_INTERNAL_TOKEN 时需带头）
curl -s http://127.0.0.1:18080/inner/v1/status -H "X-Internal-Token: ${I18N_INTERNAL_TOKEN:-}"
# 控制面当前指针与发布列表（控制台 8080，需登录令牌）
curl -s http://127.0.0.1:8080/api/v1/admin/pointer -H "Authorization: Bearer $TOKEN"
curl -s http://127.0.0.1:8080/api/v1/admin/releases -H "Authorization: Bearer $TOKEN"
```

`/inner/v1/status` 字段：`ready`、`version`、`emergencyDisabled`、`defaultLocale`、`manifestChecksum`、`shardCount`、`keyCount`、`ruleCount`、`mappingSetCount`、`loadedShardCount`（配置预热后启动即可见 >0）、`lastRefreshAt`、`lastError`。

```bash
# Actuator 与 Prometheus（数据面 18080、控制台 8080 均开启，health/prometheus 匿名可访问，生产用内网限制）
curl -s http://127.0.0.1:18080/actuator/health
curl -s http://127.0.0.1:18080/actuator/prometheus | grep wrench_i18n
curl -s http://127.0.0.1:8080/actuator/prometheus | grep -E "jvm_|http_server"
```

## 6. 监控与告警建议

已接入 Actuator + Micrometer（Prometheus 格式）：系统健康、JVM/HTTP 指标、转换判定与耗时、缺失词条统计、快照版本/就绪/刷新结果。建议采集周期 10–15s，重点看板：`wrench_i18n_transform_total{verdict}`、`wrench_i18n_transform_duration`、`wrench_i18n_snapshot_ready`、`wrench_i18n_snapshot_version`、`wrench_i18n_snapshot_loaded_shards`、`wrench_i18n_snapshot_refresh_total{result="failure"}`、`wrench_i18n_transform_missing_total`。

| 告警 | 判定 | 级别 | 处置 |
|---|---|---|---|
| 数据面未就绪 | `/inner/v1/status` 连续 2 次 `ready=false` | P1 | 查 `lastError`、控制面/网络/凭据；必要时网关先把路由切回原上游 |
| 快照同步持续失败 | `lastError` 非空持续 > 1 分钟 | P2 | 查控制面存活、分发存储、token；数据面仍用旧版本服务 |
| 实例版本不一致 | 同组实例 `version` 差异持续 > 60s | P2 | 检查轮询是否被阻塞、控制面是否可达；必要时重启落后实例 |
| 应急总闸开启 | `emergencyDisabled=true` | P2 | 确认是否为计划操作；此期间响应统一按 en-US 渲染，确认后关闭恢复正常多语言 |
| 加载分片超预算 | `loadedShardCount` 持续增长或接近内存上限 | P3 | 调整 `index.memory-budget-mb` 或扩容；观察 GC |
| 控制面不可用 | `/api/v1/admin/pointer` 探活失败 | P2 | 不影响线上翻译；尽快恢复以继续改配置 |
| 代理上游错误率 | 502/504 占代理请求比例 > 1%（5 分钟） | P1 | 查上游存活/超时配置/连接池；必要时回切网关路由 |
| 代理 404 异常升高 | 404 占比突增 | P2 | 检查 `proxy.routes` 与网关路由目标是否一致 |
| 代理 413 | 413 持续出现 | P3 | 检查是否有大请求体误入代理；按需调整上限或排除路由 |
| 转换跳过/降级 | 日志 `proxy transform failed` 或 `snapshot refresh failed` 增多 | P3 | 查规则、模板、异常堆栈 |
| 磁盘/存储 | `data-dir` 或分发目录剩余空间 < 20% | P2 | 清理旧缓存/扩容；确认清理任务正常 |
| 证书/凭据 | 明文凭据扫描命中或临期 | P1 | 立即轮换并排查泄露面 |

日志关键字：`snapshot refresh failed`、`proxy transform failed`、`unexpected error`、`APPLICATION FAILED`。日志不记录译文与响应体，排障需要响应样本时请在测试环境复现。

## 7. 故障处理

| 现象 | 排查 | 处置 |
|---|---|---|
| 响应未翻译 | 看响应头 `X-I18n-Changed/X-I18n-Verdict/X-I18n-Applied`；检查 `/status` 是否 ready、`emergencyDisabled`；检查规则 `routePatterns/contentTypes/namespaces`；确认响应为 JSON/text、`Content-Encoding=identity`、≤ `body.max-bytes`；确认请求未带 `X-I18n: off`、上游未带 `X-I18n-Applied` | 修正配置后发布；应急时先关总闸或回切路由 |
| 数据面 502/503（网关看到） | 实例是否存活、端口/路由是否指向正确、是否 OOM | 重启实例（自动从本地缓存恢复）；网关临时回切原上游 |
| 代理 502/504 | 上游地址/端口、`proxy.connect-timeout-ms/read-timeout-ms`、上游负载 | 修正配置或调整超时；上游故障按业务预案处理 |
| 代理 404 | `proxy.routes` 的 `match-prefix` 与请求路径是否匹配；`proxy.enabled` 是否为 true | 修正路由配置并重启数据面（代理配置静态加载） |
| 控制面发布失败 | 看返回错误码/详情（校验失败、CAS 冲突、产物写入失败） | 修正数据或并发发布冲突后重试；产物存储写权限/容量 |
| 本地缓存损坏 | 日志/状态报解析或校验失败 | 停实例 → 备份后清空 `data-dir` → 启动重新同步；或保留 `pointer.json` 仅删损坏版本 |
| 分发产物丢失 | 控制面分发 404 | 从 MySQL 数据重新执行一次发布生成新版本（内容一致，版本号递增） |
| 内存持续升高 | `loadedShardCount`、JVM 指标 | 调小 `index.memory-budget-mb`；检查响应体上限；扩容实例 |

## 8. 备份与恢复

- **必须备份**：控制台 MySQL `wrench_i18n_console`（控制台表 + 国际化配置与发布元数据）；`local-dir` 产物目录（或 S3 bucket）。产物也可通过重新发布重建，但会生成新版本号。
- **可不备份**：数据面 `data-dir`（本地缓存，可从控制面重新拉取）。
- **迁移与升级**：表结构由控制台 Flyway 自动迁移（唯一迁移源 `wrench-i18n-console/wrench-i18n-console-admin/src/main/resources/db/migration`）；升级时先备份 MySQL，再启动新版本控制台；禁止手工改 `flyway_schema_history`，新增表结构只能追加 `V{n}__*.sql`。
- **回归验证**：发布前可执行 `bash scripts/e2e-smoke.sh`（主链路 14 项冒烟，含 gzip 响应）与 `node scripts/load-test.mjs`（压测基线对比 `docs/load-baseline.md`；生产规格压测流程见 `docs/performance-evaluation.md`）；控制台仓库可执行 `mvn -pl wrench-i18n-console-admin -am test -Dtest=ConsoleSidecarE2ETest -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false` 跑 Testcontainers 端到端集成测试（需 Docker）。
- 恢复顺序：MySQL → 产物目录（或重新发布）→ 启动控制面 → 启动数据面 → 检查 `/status` 版本与 `ready`。
- 发布前建议在测试环境执行 `validate`；生产避免高并发发布（指针 CAS 冲突会失败，不会破坏当前生效版本）。

## 9. 安全清单

- `I18N_INTERNAL_TOKEN` 必须随机且仅控制台/数据面/网关钩子知晓；不要提交到仓库；生产环境未设置时控制台与数据面启动失败。配置后数据面 `/inner/v1/{transform,simulate,status,locale/resolve}` 统一校验 `X-Internal-Token`（401）；分发与缺词上报接口同样校验。
- 数据面默认监听回环；远程模式需用内网/安全组限制仅网关可达，不要暴露公网；`/actuator/prometheus` 与 `/actuator/health` 同样仅内网开放。代理入口 `/**` 仍按网关网络边界保护，不能由最终用户直接访问。
- 权限模型：预置角色「国际化管理员（全部）/国际化编辑（配置+发布回滚）/国际化译员（仅译文编辑与审校）」，管理接口通过 `i18n:*` 权限串鉴权；所有配置写操作、发布/回滚/应急（含原因）均写审计日志。默认账号 `admin/admin123` 在生产 profile 启动时会被拦截；同时校验 `TOKEN_SECRET` 非默认与 `I18N_INTERNAL_TOKEN` 非空。控制台首次登录（或管理员重置密码后）强制修改初始密码：未改密前除 `/getInfo`、`/getRouters`、`/system/user/profile*`、`/logout` 外接口统一返回 403，前端自动跳到个人中心「修改密码」。
- 分发接口 `GET /inner/v1/distribution/**` 已校验 `X-Internal-Token`；控制面端口不要直接暴露公网。
- 数据库、Redis 等基础设施凭据不要写入仓库或镜像，定期轮换并限制来源网段。
