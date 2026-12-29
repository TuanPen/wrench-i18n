# wrench-i18n 设计说明（B 方案 · DDD 六边形架构）

> 代码根：`D:\IdeaProjects\wrench-i18n`　包名：`vip.changpeng.myi18n`　artifactId 前缀：`wrench-i18n`
> 规范：`xfg-ddd-skills`（Trigger → API → Case → Domain ← Infrastructure；`domain/{ctx}/adapter/{port,repository}`；infrastructure 禁止 `persistent` 包）
> 状态：**M0–M3 已完成，可选 Spring Cloud Gateway 薄钩子已交付**（`mvn package` 通过，61 个单测；控制面/数据面/代理壳冒烟通过；SCG 钩子演示项目端到端通过）；另交付 `Dockerfile`、`docs/runbook.md` 运维手册；不包含旧项目兼容/迁移

---

## 1. 决策记录（已确认）

| # | 决策 | 说明 |
|---|---|---|
| D1 | **全新工程，不兼容旧项目** | 目录 `D:/IdeaProjects/wrench-i18n`，与 `D:/IdeaProjects/myi18n` 无代码与数据依赖；只使用 `$i18n{namespace.module.name}` 与 BCP 47 语言标签，不兼容旧标记/旧语言头/旧表 |
| D2 | **包名 `vip.changpeng.myi18n`** | 所有模块统一；groupId `vip.changpeng`，artifactId `wrench-i18n[-module]` |
| D3 | **接入形态 = 翻译代理壳** | 扳手网关**没有**响应后置扩展点，也**不能**缓冲响应 → B 方案的"网关薄钩子"放不进去。改为：网关零代码，只把需要国际化的路由目标指向数据面；数据面转发到原上游并在回程执行同一转换管线。标准 `POST /inner/v1/transform` 接口仍保留，将来网关支持钩子可无缝切回 |
| D4 | **快照分发：本地目录 + 分发接口为默认，另支持开源对象存储（S3 兼容 / MinIO）** | 控制面 `distribution.type=local|s3`；数据面始终只访问 `distribution.base-url` 的 HTTP 分发接口（控制面从本地目录读文件，或从 S3 流式转发），数据面不持有对象存储凭据 |
| D5 | **不使用配置中心存储，v1 不使用 Redis** | 草稿/规则存控制面 MySQL；快照产物按内容寻址写分发目录/S3；发布互斥用指针表 CAS；数据面只读本地磁盘缓存 + 内存索引 |
| D6 | **大词库** | 分片 + 分桶（`(namespace, locale, bucket)`，桶内按 module 哈希）；内容寻址只传变化分片；侧车本地盘缓存 + LRU 内存预算 + 惰性编译；发布流式构建 |

---

## 2. 总体架构

```
┌──────────────────── 控制面（独立控制台项目 wrench-i18n-console :8080）─────────────────────────┐
│ 控制台页面 / 管理 API /api/v1/admin/**               内部接口 /inner/v1/**                     │
│  Trigger → Case → Domain[ catalog · policy · release ] ← Infrastructure(MySQL / 文件 / S3)      │
│  发布：门禁责任链 → 流式构建分片 → 写产物(local 目录 或 MinIO/S3) → 指针 CAS → 审计              │
└──────────────────────────────────────────────┬───────────────────────────────────────────────┘
                                               │ 后台轮询：pointer / manifest / blob（HTTP）
                                               ▼
┌── 网关（零代码，只改路由）──┐        ┌──────────── 数据面 wrench-i18n-sidecar-app :18080 ─────────────┐
│  路由 /api/order/** ────────┼──────▶ │  代理入口 /api/order/**  → 转发原上游 → 回程转换 → 回给网关      │
│  （路由目标 = 数据面）       │        │  标准入口 POST /inner/v1/transform（保留给未来钩子/其他调用方）  │
└───────────────────────────┘        │  runtime: Locale 协商 → 规则判定 → Admission→Scan→Render→      │
                                      │           Mapping→Format→Rewrite 责任链                       │
                                      │  L1 内存：编译分片索引(LRU)   L2 本地盘：blobs/manifests/pointer │
                                      └────────────────────────────────┬────────────────────────────────┘
                                                                       │ 转发原请求
                                                                       ▼
                                                              上游业务服务（零改造）
```

- **控制面**独立部署、可挂；挂了只影响改配置，不影响数据面翻译（数据面用本地缓存版本）。
- **数据面**同一份程序两种距离：同机/同 Pod（`127.0.0.1:18080`，网关路由指向它）或远程多实例（`0.0.0.0:18080`，网关路由指向 Service/地址列表）。代理形态和 `/inner/v1/transform` 共用同一 runtime 管线。

---

## 3. 模块与依赖

```
wrench-i18n/
├── wrench-i18n-types            # Response<T>、ResponseCode、AppException
├── wrench-i18n-protocol         # 对外/数据面协议：I18nProtocolConstants、inner DTO、HttpCompressionSupport、I18nMarker
├── wrench-i18n-core             # 控制面/数据面共享内核：domain.shared.*、domain.policy.model.*、domain.release.model.valobj.*、MissingPolicyEnumVO
├── wrench-i18n-runtime          # 数据面运行时：domain.runtime · cases.runtime · 快照缓存与分发 · inner/proxy/http.common · job · SidecarProperties
├── wrench-i18n-sidecar-app      # 数据面启动壳（只依赖 runtime）
├── wrench-i18n-gateway-hook     # 可选：Spring Cloud Gateway 薄钩子（只依赖 protocol）
└── docs/                        # design.md · runbook.md · sql/schema.sql · dev-ops/docker-compose.yml
（管理端 DTO、控制面领域/用例/基础设施/管理接口已迁入 wrench-i18n-console 的 wrench-i18n-console-i18n 模块）
```

依赖规则：`sidecar-app → runtime → protocol/core/types`；`gateway-hook → protocol`（+ JDK HttpClient，网关依赖 optional），不依赖 `runtime`/`sidecar`；`runtime` 不依赖控制面、MyBatis、MySQL、MinIO。控制面在控制台 `wrench-i18n-console-i18n`（依赖 `core/protocol/types`，不依赖 `runtime`），控制面 Bean 不在数据面类路径中；sidecar 类路径仅含 `runtime/protocol/core/types`。

**关键包布局**

| 模块 | 包（自 `vip.changpeng.myi18n` 起） |
|---|---|
| types | `types.common` / `types.enums` / `types.exception` |
| api | `api.constant.I18nProtocolConstants`；`api.dto.admin` / `api.dto.inner`（DTO 全以 `DTO` 结尾） |
| runtime | `domain.runtime.*`、`domain.shared.*`、`domain.catalog.model.valobj.MissingPolicyEnumVO`、规则/映射/快照模型、`cases.runtime.*`、`infrastructure.adapter.{port,repository}.runtime`、`infrastructure.gateway.runtime`、`infrastructure.config.SidecarProperties`、`trigger.http.{inner,proxy,common}`、`trigger.job.*` |
| domain | `domain.{catalog,policy,release}.{adapter.repository,adapter.port,model.aggregate,model.entity,model.valobj,service}` |
| case | `cases.{catalog,policy,release}` + `impl.{Xxx}CaseImpl` |
| infrastructure | 控制面：`infrastructure.adapter.{port,repository}.control`、`dao`、`dao.po`、`gateway.control`、`config.ControlProperties`、`mybatis/mapper` |
| trigger | 控制面：`trigger.http.{admin,distribution}` |

**命名**：领域服务 `I{Xxx}Service`/`{Xxx}ServiceImpl`；仓储 `I{Xxx}Repository`/`{Xxx}Repository`（无 Impl）；端口 `I{Xxx}Port`/`{Xxx}Port`；用例 `I{Xxx}Case`/`{Xxx}CaseImpl`；DAO/PO `I{Xxx}Dao`/`{Xxx}PO`。

---

## 4. 领域模型概览

| 上下文 | 聚合 / 关键对象 | 领域服务与模式 |
|---|---|---|
| `catalog` | `KeyAggregate`（译文状态机 DRAFT→REVIEWED、废弃、占位符签名）、`LocaleRegistryAggregate`（别名、回退、方向、回退成环校验）、`NamespaceAggregate`（缺失策略、嵌入标记开关）、`TranslationEntity` | `IKeyService` + 校验责任链（`KeyFormatFilter` → `TemplateSyntaxFilter` → `PlaceholderConsistencyFilter` → `LengthBudgetFilter`）、`ILocaleRegistryService`、`INamespaceService` |
| `policy` | `RuleSetAggregate`（有序规则）、`RuleEntity`（`RuleConditionVO`/`RuleActionVO`）、`MappingSetAggregate`（精确值、冲突校验） | `IRuleService`（遮蔽/不可达检测）、`IMappingService` |
| `release` | `ReleaseAggregate`（不可变版本 READY/FAILED）、`ActivePointerAggregate`（`activate`/`rollbackTo`/`setEmergency` 走 CAS）、`AuditRecordEntity` | `IReleaseService`、`ISnapshotBuildService`（按 `(ns, locale, bucket)` 流式构建、内容寻址）、`IReleaseValidateService` + 7 个 GateFilter |
| `runtime` | `CompiledSnapshotAggregate`（只读）、`LocaleContextVO`、`RuleDecisionVO`、`TransformCommandEntity`、`TransformContextEntity`、`TransformResultVO`、`HeaderDeltaVO` | `ILocaleResolveService`、`ISnapshotManageService`、`ISnapshotCompileService`、`IRuleDecisionService`、`ITransformService`（6 段责任链：`AdmissionFilter` → `MarkerScanFilter` → `RenderFilter` → `MappingFilter` → `FormatFilter` → `RewriteFilter`）、`IFormatService`、标记方言策略（`I18nMarkerDialectStrategy`） |
| 共享内核 | `LocaleTagVO`、`MessageTemplateVO`、`PlaceholderSignatureVO`、`PlaceholderKindEnumVO` | `LocaleTagVO.fallbackChain()`（精确→去地区→去文字）；`MessageTemplateVO` 解析/校验/线程安全渲染（ICU 子集：`{x}`、number/date/time、plural/select/selectordinal、`#`、转义 `\{`/`\}`/`\\`）；签名比对只看参数名+种类（复数类别因语言而异，不纳入比对） |

**两条显式 ADR 例外**（其余严格遵循技能包结构，禁止 `persistent/`）：
1. `SnapshotCacheRepository`（`infrastructure/adapter/repository`）：数据面本地磁盘快照缓存，自包含 JDK NIO（blobs / manifests / pointer.json），接口 `ISnapshotCacheRepository` 定义在 domain。
2. `BodyCodecPort`（`infrastructure/adapter/port`）：请求体 JSON 扫描/字符串重写，纯本地编解码库实现，token 级保留数字/null/结构；接口 `IBodyCodecPort` 定义在 domain。

---

## 5. 接入形态：翻译代理壳（已确认 D3）

### 5.1 网关侧只做一件事：改路由目标

以"路由/前缀 → 数据面地址"为例（扳手网关按其路由模型配置，不需要代码扩展）：

| 网关路由 | 原目标 | 改后目标 | 路径是否改写 |
|---|---|---|---|
| `/api/order/**` | `order-service` | `http://wrench-i18n-sidecar:18080`（同机 `127.0.0.1:18080`） | 不改写，原路径+query 透传 |
| `/api/other/**` | 其他服务 | 保持不动 | — |

数据面侧用配置声明"路径前缀 → 原上游"映射（不允许客户端指定上游，避免 SSRF）：

```yaml
wrench:
  i18n:
    sidecar:
      proxy:
        enabled: true
        connect-timeout-ms: 1000
        read-timeout-ms: 5000
        routes:
          - id: order
            match-prefix: /api/order/
            upstream: http://order-service:8080
```

### 5.2 一次代理请求的完整流程

```
Client ─▶ 网关（路由 /api/order/detail 目标 = 数据面）
           └─▶ 数据面 ProxyController（trigger.http.proxy）
                ① 路由匹配：match-prefix 最长匹配 → routeId + upstream base URL
                   （/inner/** 与 /api/v1/** 永远不走代理；未命中任何代理路由 → 404）
                ② 语言信号采集（来自客户端请求，不信任上游）：
                   query locale/lang > X-Locale > 用户偏好头（可由扳手网关注入，如 X-User-Locale）
                   > cookie locale > Accept-Language > 路由默认 > 全局默认
                   （规则里配置的 header 名可在 proxy 配置中改名）
                ③ 转发原上游：方法、路径、query、请求体、业务头（剔除 hop-by-hop 与内部头）
                   Content-Encoding 原样透传；不缓存请求体
                ④ 读取上游响应（受 max-body-bytes=256KB 约束）：
                   - 准入通过（状态码允许、Content-Type 为 json/plain、Content-Encoding=identity、
                     非流式、大小 ≤ 上限、未被标记已翻过、请求未带 X-I18n: off）→ 缓冲响应体
                   - 不满足（超限 / 流式 / 压缩 / 非文本 / 签名类）→ 不缓冲，直接流式透传原响应
                ⑤ 调 ITransformCase（与 /inner/v1/transform 同一管线）：
                   LocaleResolveService → RuleDecisionService → Admission→Scan→Render→Mapping→Format→Rewrite
                   读取当前快照版本（请求内固定一个版本）
                ⑥ 回写：
                   - changed=true：写新 body，重算 Content-Length，应用 HeaderDelta（设 Content-Language、
                     追加 Vary、删 ETag/Content-MD5），追加 X-I18n-Applied: {version}
                   - changed=false（miss/skip/degraded）：把缓冲的原响应原样写回
                ⑦ 记录：verdict、耗时、版本、missing key 数（不记译文/用户数据）
```

- **翻译侧失败**（缺词、模板异常、快照未加载）永远不改变上游响应的语义：返回 `changed=false` + 原文，或 `degraded` 后原文。
- **上游失败/超时**：按代理配置超时返回 504/502（这是代理自身可用性语义，与翻译降级无关）；不重试非幂等请求。
- **与 `X-I18n-Applied`**：已带该头的上游响应不再转换（防多层代理/网关重复翻译）。
- **`Vary` 与缓存**：转换后的响应追加 `Vary: Accept-Language, X-Locale`；上游可带 `Cache-Control`，但转换结果不进入共享缓存；带强 `ETag`/`If-None-Match` 的可缓存接口建议在规则中列为 SKIP（v1 行为：命中转换时移除 `ETag`、`Content-MD5`）。

### 5.3 标准数据面入口（保留）

`POST /inner/v1/transform`：原始响应字节为 body，元数据放 `X-I18n-*` 头；响应 `X-I18n-Changed / Verdict / Locale / Version / Delta`。协议常量在 `api.constant.I18nProtocolConstants`。未来网关支持后置扩展点、或需要远程实时翻译时，直接切回调用该接口即可，领域与管线不变。

`POST /inner/v1/locale/resolve`、`GET /inner/v1/status` 同样保留。

---

## 6. 数据面运行时（执行要点）

- `SnapshotPollJob`（每 10s + 0–3s 抖动）：`GET {base-url}/inner/v1/distribution/pointer` → 版本或 `emergencyDisabled` 变化 → 拉 manifest → 只下载本地没有的 `sha256` blob → 校验 → 编译热分片 → 单飞锁内**原子替换** `volatile CompiledSnapshotAggregate` → 清理超出 `retention-versions` 的旧版本。
- 启动：先读本地 `pointer.json` + 缓存 manifest/blob；无缓存则同步拉一次；失败保持空快照（全部 `degraded` 透传）并重试，不阻塞端口监听。
- 运行期缺分片：只从本地磁盘缓存加载（LRU 淘汰后复载），不访问网络；缓存文件缺失时才同步下载一次并计数。
- 词典查找：`(namespace, locale, bucket=hash(module)%bucketCount)` → 分片索引（有序 key 数组 + 编译模板）→ 命中；`materializeFallback=true` 时缺译文在构建期已回退物化，运行时不走回退链。
- 性能预算：命中增量 P99 ≤ 1.5ms（本机代理形态含上游以外仅本机处理）；热态外部调用 0；内存 `memory-budget-mb` 默认 512；单请求 body 上限 256KB。

---

## 7. 分发与快照存储（已确认 D4/D5）

```
{s3 或 local-dir}/
├── pointers/{scope}.json            # {"activeVersion":100,"emergencyDisabled":false,"manifestChecksum":"sha256:...","updatedAt":"..."}
├── manifests/{version}.json         # 版本清单：locales、namespaces、bucketCounts、rules、mappings、shards[]
└── blobs/{sha256}.json.gz           # 内容寻址不可变产物：词典分片、rules.json、mappings/{setId}.json
```

- **`distribution.type=local`**（默认）：产物写 `local-dir` 目录，`DistributionController` 直接读文件流式返回。
- **`distribution.type=s3`**（开源对象存储 MinIO 等 S3 兼容）：`SnapshotArtifactGatewayService` 以 S3 API 写入同结构的 key；`DistributionController` 从 S3 取流回给数据面（数据面只需 `base-url` + `X-Internal-Token`，不持有存储凭据）。若对象存储已做内网直出，也可把 `base-url` 直接指向它。
- 内容寻址：`sha256` 使用 64 位十六进制（无 `sha256:` 前缀）；`blobs/{sha256}` 内容为 gzip 压缩的 JSON，分发响应 `Content-Type: application/gzip` + `X-Checksum: sha256:<hex>`，不设 `Content-Encoding`（由消费方解压）；发布只写新 `sha256`；旧版本保留 `retention-versions`（默认 5）且 ≥ 7 天。
- 应急总闸：`i18n_active_pointer.emergency_disabled=1`，数据面下一轮轮询后忽略请求语言与规则门禁，统一按 `transform.emergency-locale`（默认 `en-US`）渲染，缺词降级为可读 key，不返回原始 `$i18n{...}` 标记；不依赖发布新版本。
- 分发接口：`GET /inner/v1/distribution/pointer|manifests/{version}|blobs/{sha256}`，需 `X-Internal-Token`（`I18N_INTERNAL_TOKEN` 环境变量注入）。

---

## 8. 契约速查

| 项 | 内容 |
|---|---|
| 标记 | `$i18n{key}` / `$i18n{key; n=3, name="Tom"}`；key = `namespace.module.name`；转义 `$$i18n{`；渲染产物不再扫描 |
| 模板 | ICU 子集：`{arg}`、`{arg, number[, integer|percent|currency|pattern]}`、`{arg, date|time[, short|medium|long|full|pattern]}`、`plural`、`select`、`selectordinal`、`#`；长度 ≤ 1000、参数 ≤ 16、嵌套 ≤ 4；plural 类必须含 `other` |
| 语言优先级 | query `locale`/`lang` > `X-Locale` > 用户偏好 > cookie `locale` > `Accept-Language` > 路由默认 > 全局默认（均为 BCP 47 标签） |
| 回退链 | 精确 → 去地区 → 去文字 → 语言（注册表变体映射：`zh-TW→zh-Hant`、`zh-CN→zh-Hans` 等） |
| 响应头 | `Content-Language`、`Vary`、`X-I18n-Applied: {version}`、`X-I18n-Status`（可选） |
| 管理 API | `/api/v1/admin/{namespaces,locales,keys,rules,mapping-sets,releases,pointer,audits}`（统一 `Response<T>`） |

---

## 9. 配置摘要

- 控制面：配置位于独立控制台项目（`wrench.i18n.control.*`）—— `distribution.type=local|s3`、`local-dir`、`release.*`、内部/管理令牌；本仓库不再包含控制面启动壳（见 §19）。
- 数据面：`application.yml`（`wrench.i18n.sidecar.*`）—— `bind/port`、`data-dir`、`distribution.*`、`poll.*`、`body.*`、`index.*`、`transform.*`、`proxy.*`。
- 安全：`I18N_INTERNAL_TOKEN`、`I18N_ADMIN_TOKEN` 通过环境变量注入；仓库不存任何明文凭据。

---

## 10. 数据库

迁移脚本唯一维护源在独立控制台项目 `wrench-i18n-console/wrench-i18n-console-admin/src/main/resources/db/migration`（`V1__baseline.sql` 为控制台基础表 + 国际化 13 张表 + 初始菜单/角色，`V2__phase1_improvements.sql` 起为增量），控制台启动时由 Flyway 自动迁移（已有库自动 baseline 后执行增量）；组件 `docs/sql/schema.sql` 仅保留指引。国际化为 `i18n_locale`、`i18n_namespace`、`i18n_key`、`i18n_translation`（key × locale 独立行）、`i18n_rule`、`i18n_mapping_set`、`i18n_mapping_entry`、`i18n_release`、`i18n_release_shard`、`i18n_active_pointer`、`i18n_audit_log`、`i18n_missing_key_stat`、`i18n_simulate_sample` 共 13 张表。Mapper XML 位于 `wrench-i18n-infrastructure/src/main/resources/mybatis/mapper/`。

---

## 11. 与旧项目 myi18n 的关系

- 原 `D:/IdeaProjects/myi18n` **不做任何修改**，也不做数据或标记兼容。
- 新组件只使用现代标记 `$i18n{namespace.module.name}`、BCP 47 语言标签（`zh-CN`、`en-US` 等）与独立表结构；旧系统的 `${module.label}`、`language: CN/US/GB`、`t_i18n_allocate` 不导入、不解析。
- 旧项目的实现（`TranslationAspect`、`I18nUtils`、`MyRedisCacheImpl`、`TimerTask`）仅作为设计反例参考，不复用。

---

## 12. 里程碑与当前状态

| 里程碑 | 状态 | 内容 / 退出标准 |
|---|---|---|
| **M0 骨架与契约** | ✅ 已完成 | 8 模块 Maven 工程（Java 17 / Boot 3.2.12）、`types`、`api` 协议常量、共享内核 `LocaleTagVO` + `MessageTemplateVO`、启动壳、`docs/dev-ops/docker-compose.yml`（MySQL + MinIO）、`docs/sql/schema.sql` 初始表结构；控制面启动壳后于 §19 移除，表结构维护源后迁至控制台 Flyway（§21） |
| **M1 控制面闭环** | ✅ 已完成 | 领域 catalog/policy/release 聚合、校验链与 6 个门禁、流式快照构建（分片 + 内容寻址）、MyBatis DAO/PO/XML 与仓储、管理 API（词条/译文/语言/命名空间/规则/映射/发布/回滚/指针/审计）、分发接口（local + s3/MinIO）。冒烟：建词条→发布 v1→分发 manifest/blob 校验通过→改译文发布 v2/v3→回滚→应急总闸→审计；S3 模式发布 v4 并成功从 MinIO 分发 |
| **M2 数据面闭环** | ✅ 已完成 | runtime 模型与服务（语言协商/规则判定/标记方言/字段映射/格式/6 段过滤器）、快照同步与本地磁盘缓存、分片惰性加载与 LRU、`/inner/v1/transform`、`/inner/v1/locale/resolve`、`/inner/v1/status`、轮询任务。冒烟：en-US/zh-CN 复数渲染、枚举映射、日期格式化、无标记 miss、未命中/关闭/已翻/压缩 skip、在线发布新版本自动切、应急总闸、回滚旧版、离线缓存启动、无快照 degraded 透传 |
| **M3 代理接入** | ✅ 已完成 | 代理路由配置与最长前缀匹配、`ProxyController` 转发 + 回程转换 + 流式/超限透传、错误码 404/413/502/504、控制面/数据面扫描隔离。冒烟：en-US/zh-CN 命中、POST 请求体与头过滤、超限/HTML/SSE/gzip/已翻/关闭透传、404/502/504、上游 500 透传 |
| **可选：SCG 薄钩子** | ✅ 已完成 | `wrench-i18n-gateway-hook`（`HookProperties`/`HookSkipDecider`/`HookClient`/`SimpleCircuitBreaker`/`I18nGatewayHookFilter`/自动装配）+ 独立演示项目 `D:/IdeaProjects/wrench-i18n-scg-demo`。冒烟：网关命中翻译、query 覆盖、无标记/HTML/关闭透传、超限自动切流式透传、sidecar 停止时失败透传 |
| **运维交付** | ✅ 已完成 | 根目录 `Dockerfile`/`.dockerignore`、`docs/runbook.md`（配置、发布/回滚/应急、监控告警、故障处理、备份、安全清单）；旧项目兼容与迁移按需求取消 |

---

## 13. 代理形态新增的注意事项

1. **代理自身是业务链路的一环**：上游超时/重试/连接池/keep-alive/请求体转发都要配好；数据面挂了会导致指向它的路由不可用（不像钩子形态"只是不翻"）。按路由灰度接入，先接低风险接口；sidecar 至少 2 实例（远程模式）或进程守护（同机）。
2. **请求体转发**：默认只支持"可重复读/一次性转发"的请求；大文件上传（multipart）建议不纳入代理路由。M3 支持普通 JSON/表单请求体（上限可配，默认 1MB）。
3. **响应类型**：只有 `application/json` 与 `text/plain` 走转换；其余（HTML/文件/SSE/压缩/超限）流式透传。
4. **缓存与幂等**：转换后的响应不共享缓存；`GET` 幂等可直接重试上游，`POST` 不自动重试。
5. **HTTPS**：网关到数据面走内网 HTTP，数据面到上游按上游实际协议。

---

## 14. 编码约定

- 注释简单能看懂即可：只写约束、不变量、契约要点或"为什么"，不复述代码；中文短句；不写 AI 相关字样。
- 提交按主题分批：骨架 / 类型与协议 / 共享内核 / 启动壳 / 文档 / 每个功能增量各为一个提交。
- 模块内命名、包结构与依赖方向见第 3、4 节；禁止 `persistent` 包；ADR 例外只允许第 4 节两处。

---

## 15. M2 数据面实现说明

**代码落点**

- `domain.runtime.model.{valobj,entity,aggregate}`：`CompiledSnapshotAggregate`（不可变版本元数据 + 分片 LRU）、`TransformCommandEntity`、`TransformSessionEntity`，以及标记/语言/映射/格式/结果值对象。
- `domain.runtime.adapter.{port,repository}`：`IBodyCodecPort`、`ISnapshotDistributionPort`、`ISnapshotDecodePort`、`IShardLoaderPort`、`ISnapshotCacheRepository`。
- `domain.runtime.service`：`transform`（编排）、`locale`（协商）、`rule`（规则判定）、`marker`（`$i18n{}` 方言）、`format`（date/time/number）、`snapshot`（同步/编译）、`filter`（`AdmissionFilter` → `MarkerScanFilter` → `RenderFilter` → `MappingFilter` → `FormatFilter` → `RewriteFilter`）。
- `infrastructure` 下新增 `adapter.port.runtime`（`BodyCodecPort`、`SnapshotDecodePort`、`SnapshotDistributionPort`）、`adapter.repository.runtime`（`SnapshotCacheRepository`）、`gateway.runtime`（HTTP 拉取）、`config/SidecarProperties`；全部位于 `.runtime` 子包，sidecar 只扫描这些子包，不加载控制面 DAO/分发 Bean。
- `trigger.http.inner.InnerTransformController`、`trigger.job.SnapshotPollJob`；`cases.runtime` 提供 `ITransformCase`/`ISnapshotCase`。

**快照格式补充（向后兼容）**

- manifest 新增两个可选字段（旧 manifest 缺失时按默认处理）：
  - `namespaceMissingPolicies`：`namespace → DEFAULT_LOCALE|EMPTY|READABLE_KEY`
  - `embeddedMarkerNamespaces`：`namespace → true|false`（是否允许字符串内嵌标记）
- 分片内统一保存模板原文：`PLAIN` 已在构建期转义 `{`/`}`/`\`，运行时统一按 `MessageTemplateVO` 惰性解析；解析失败降级为可读 key 并计入 missing。

**转换管线细节**

- 语言协商顺序：`explicit`（query locale/lang 或 `X-I18n-Locale`）→ 用户偏好 → cookie（locale/lang）→ `Accept-Language`（按 q 降序）→ 旧 `language` 头 → 路由默认 → 全局默认；兼容 `CN→zh-CN`、`US→en-US`、`GB→en-GB` 等别名，回退链只包含匹配到的注册语言与默认语言。
- 准入跳过：快照为空 `degraded`；请求 `X-I18n: off`/已带 `X-I18n-Applied`/body 为空/超 `body.max-bytes`/`Content-Encoding` 非 identity/非 JSON、非 text/plain/无命中规则 → `skip`。
- 应急总闸开启时：强制语言协商结果为 `transform.emergency-locale`（默认 `en-US`，查找链仅该语言），规则未命中/跳过时按宽松 `TRANSLATE` 放行全部命名空间与内嵌标记，已命中规则保留字段映射/格式化；缺词输出可读 key，不泄露原始标记。
- 标记扫描阶段先字节扫描；无标记且规则无字段映射/格式化 → `miss`，不进入 body 解析。
- 渲染阶段只遍历一次 JSON：每个字符串值按「标记渲染 → 字段映射 → 字段格式化」处理；`BodyCodecPort` 以 token 级写回，原始数字字面量（`1.0`、大整数）、`null`、字段顺序保持不变；未命中时返回原字节。
- 整值标记默认允许；内嵌标记仅对 `embeddedMarkerEnabled=true` 的命名空间生效；`$$i18n{` 还原为字面 `$i18n{`。
- 缺词按策略处理（`EMPTY` 为空串，`READABLE_KEY`/`DEFAULT_LOCALE` 最后兜底为可读 key，不输出原始 `$i18n{...}`）；模板渲染异常按缺词降级并计 `missingCount`。
- 命中后 `HeaderDelta`：设 `Content-Language`、`X-I18n-Applied: {version}`、`X-I18n-Status: hit`；追加 `Vary: Accept-Language, X-Locale`；移除 `ETag`、`Content-MD5`。`/inner/v1/transform` 以 URL 编码 JSON 放入 `X-I18n-Delta`。

**本地缓存与同步**

- 目录：`data-dir/pointer.json`、`data-dir/manifests/{version}.json`、`data-dir/blobs/{sha256}`（blob 保持 gzip 原样）。写入先临时文件再原子移动。
- 启动先从本地缓存恢复当前版本，再尝试拉指针；控制面不可达时保留缓存版本继续服务，状态中记录 `lastError`。
- 同步顺序：指针 → 校验 manifest sha256 → 补拉缺失 blob 并校验 → 写 manifest → 从缓存解码规则/映射 → 构建聚合（分片不预载）→ 原子替换 `current` → 写本地指针 → 按 `retention-versions` 清理旧 manifest 与无引用 blob。
- 运行期缺分片只从本地磁盘复载，磁盘缺失时才同步拉一次；分片缓存为按访问顺序的 LRU，超出内存预算淘汰最久未用分片。

---

## 16. M3 代理壳实现说明

**配置与路由**

- `SidecarProperties.Proxy`：`enabled`（默认 true）、`connect-timeout-ms`、`read-timeout-ms`、`max-request-bytes`（默认 1MB）、`routes[]`（`id`、`match-prefix`、`upstream`、`default-locale`）。
- `domain.runtime` 增加 `ProxyRouteVO`/`ProxySettingsVO` 与 `IProxyConfigPort`；`infrastructure` 的 `ProxyConfigPort` 做绑定；`cases.runtime.ProxyRouteCaseImpl` 按最长前缀匹配（前缀缺前导 `/` 自动补齐）；`ProxyController` 只依赖用例与 API DTO。
- `/inner/**` 与 `/error` 不走代理；其它路径未命中路由返回 `404 {"code":404,"message":"..."}`。

**转发规则**

- 目标地址 = `upstream`（去掉末尾 `/`）+ 原始 `requestURI` + `?query`，不改写路径。
- 请求头：复制除 hop-by-hop（`Connection/Keep-Alive/TE/Trailer/Transfer-Encoding/Upgrade/Proxy-*`）、`Host`、`Content-Length`、`Accept-Encoding`、`Expect`、`X-I18n*`、`X-Internal-Token` 以外的请求头；重新生成 `X-Forwarded-For`、`X-Forwarded-Proto`。剥离 `Accept-Encoding` 是为了让上游返回明文 JSON 便于转换（代理当前不做压缩）。
- 请求体：`max-request-bytes`（默认 1MB）一次性读取后转发；超过返回 `413`；GET/HEAD 不带 body。
- 上游连接/读取分别用 `connect-timeout-ms`/`read-timeout-ms`；连接失败返回 `502`、超时返回 `504`；不自动重试；重定向不跟随，3xx 原样返回。

**响应处理决策**

| 条件 | 处理 |
|---|---|
| `Content-Type` 非 JSON/`+json`/`text/plain` | 直接流式透传 |
| `Content-Encoding` 非空且非 `identity` | 直接流式透传（不解压） |
| 上游已带 `X-I18n-Applied` 或客户端 `X-I18n: off` | 直接流式透传 |
| `Content-Length` 已知且 > `body.max-bytes` | 直接流式透传 |
| 以上均满足 | 从上游最多读 `body.max-bytes + 1` 字节；未超限则缓冲并调用 `ITransformCase.transform`；超限则先写已读部分再流式转发剩余 |

- 转换命中：复制上游响应头（剔除 hop-by-hop、`Content-Length`、`ETag`、`Content-MD5`），应用 Delta（`Content-Language`、`X-I18n-Applied`、`X-I18n-Status`），合并 `Vary`，设置新的 `Content-Length`，写新 body。
- 未命中/跳过/降级：写上游原始状态码、响应头（过滤 hop-by-hop）与原 body；保留上游 `Content-Length`（HEAD 响应也能保持）。
- 响应头多值（如多个 `Set-Cookie`）逐条保留；上游原始 4xx/5xx 状态码与 body 原样透传（只要满足类型条件仍会尝试规则转换，规则未命中则原样返回）。
- 语言信号取自原始请求：query `locale/lang` > `X-I18n-Locale` > `X-I18n-User-Locale` > cookie `locale/lang` > `Accept-Language` > `language` 头 > 路由 `default-locale` > 全局默认。`X-I18n-Tenant/Channel/User-Key` 供规则匹配，不透传给上游。
- 客户端断开或流式复制异常：若响应已提交则仅结束本次写；未提交返回 `502`。

**扫描隔离（配套修改）**

- 控制面实现类移入 `infrastructure.adapter.{port,repository}.control`、`infrastructure.gateway.control`，全局异常处理移入 `trigger.http.common`。
- `ControlApplication`（该无界面启动壳已在 §19 移除，扫描边界由控制台启动类沿用）只扫描 `trigger.http.{admin,distribution,common}`、`cases.{catalog,policy,release}`、`domain.{catalog,policy,release,shared}`、`infrastructure.*.control` 与 `config`；不再加载 runtime/代理 Bean，`/inner/v1/transform`、`/api/**` 在控制面返回 404。
- 未知路径由 `GlobalExceptionHandler` 处理 `NoResourceFoundException` 返回 HTTP 404 + `Response.fail(NOT_FOUND)`（此前会落到通用异常返回 HTTP 200 + 9999）。
- `SidecarApplication` 扫描 `trigger.http.{inner,proxy}`、`trigger.job`、`cases.runtime`、`domain.runtime`、`domain.shared`、`infrastructure.*.runtime` 与 `config`。

**冒烟结果（临时 MySQL + 控制面发布 v1 + 本地桩上游）**

- 代理 `/api/order/detail`：en-US 输出 `Paid / 3 items / Dec 22, 2026 / Cancel order / View details`，zh-CN 输出对应中文；响应头含 `Content-Language`、`X-I18n-Applied: 1`、`X-I18n-Status: hit`、`Vary`，上游 `ETag` 被移除、`Cache-Control` 保留、`Content-Length` 重算。
- `POST /api/order/echo?foo=bar&x=1`：上游收到方法/路径/query/body、`X-Custom`、`Cookie`、`Accept-Language` 与 `X-Forwarded-For/Proto`；未收到 `X-Internal-Token`、`X-I18n-*`、`Accept-Encoding`。
- 超限（>1024B）、HTML、SSE、gzip、上游已带 `X-I18n-Applied`、客户端 `X-I18n: off` 均原样透传且不翻译；大响应 `Content-Length` 保持 4059。
- 错误：无路由 404、请求体 >1MB 413、上游不可达 502、上游慢于 1s 返回 504、上游 500 透传；query `locale`、cookie `locale` 均按优先级生效；`/inner/v1/status`、`/inner/v1/locale/resolve` 在代理开启时仍可访问。
- 控制面隔离：`/inner/v1/transform` 与 `/api/order/detail` 在当时的控制面启动壳（18081）返回 404；管理接口 `/api/v1/admin/pointer` 正常。

---

## 17. 运维交付说明

- `Dockerfile`：单文件多阶段构建（`maven:3.9-eclipse-temurin-17` → `eclipse-temurin:17-jre`），仅构建数据面 `--build-arg APP_MODULE=wrench-i18n-sidecar-app`；`.dockerignore` 排除 `target/`、`data/`、IDE 与日志。控制面镜像由控制台项目构建。
- `docs/runbook.md`：组件与端口、控制面/数据面配置项、首次部署顺序、发布/回滚/应急总闸命令、`/inner/v1/status` 观测字段、监控告警阈值建议（状态轮询 + 日志关键字 + 代理错误率）、故障处理表、备份恢复与安全清单。
- 已知边界：管理接口当前未强制鉴权（需内网/网关限制）；代理不处理压缩响应；分发产物丢失时可从 MySQL 数据重新发布生成新版本。

---

## 18. 可选：Spring Cloud Gateway 薄钩子

**模块与依赖**

- `wrench-i18n-gateway-hook`：只依赖 `wrench-i18n-protocol`（协议常量、内部 DTO、压缩工具）+ JDK `HttpClient` + Jackson；`spring-cloud-starter-gateway` 为 optional（由宿主网关提供）。
- 包结构：`hook.config.HookProperties`、`hook.core.{HookSkipDecider,HookClient,SimpleCircuitBreaker}`、`hook.gateway.I18nGatewayHookFilter`、`hook.autoconfigure.I18nHookAutoConfiguration`；通过 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 自动装配。

**过滤器行为**

- 实现 `GlobalFilter, Ordered`，order = `-100`（早于 `NettyWriteResponseFilter(-1)` 包装响应对象），因此 `exchange.mutate().response(decorator)` 对后续路由/写出过滤器生效。
- 请求级准入：路由 Ant 白名单（`route-patterns`，空为全部）+ 客户端 `X-I18n: off` 跳过，不碰响应体。
- 响应级准入：JSON/`+json`/`text/plain`、`Content-Encoding` 为空/identity、未带 `X-I18n-Applied`、已知 `Content-Length` 不超过 `max-body-bytes`（未知长度允许进入有界缓冲）；不满足直接 `super.writeWith(body)` 流式透传。
- 有界缓冲：逐块读取（`BaseSubscriber` 每次请求 1 个 buffer）累计 ≤ `max-body-bytes`；正常结束则调用 `HookClient`；中途超限则把已缓冲字节与当前块交给 `Sinks.many().unicast().onBackpressureBuffer()`，后续块直接透传并完整结束响应（不丢弃、不 OOM）。
- `HookClient`：`HttpClient.sendAsync` 异步调用（不阻塞 Netty 事件循环），`HttpRequest.timeout = read-timeout-ms`；`SimpleCircuitBreaker` 连续失败达到阈值后短路 `circuit-breaker-open-ms`，仅放一个探测请求；任何失败/超时/非 200 返回 `changed=false` 原样透传。
- 回写：`changed=true` 时按 `X-I18n-Delta` 删头（`ETag`/`Content-MD5`）、设头（`Content-Language`/`X-I18n-Applied`/`X-I18n-Status`）、合并 `Vary`、删除 `Transfer-Encoding` 并重算 `Content-Length`；未改动保持上游原始字节与响应头。
- 语言信号与代理模式一致：query `locale/lang` > `X-I18n-Locale` > `X-I18n-User-Locale` > Cookie > `Accept-Language`；`X-I18n-Tenant/Channel/User-Key` 用于规则匹配（不强制要求请求带这些头，缺省由规则决定）。

**验证结果**

- 主工程 `mvn test`：61 个单测全部通过（gateway-hook 7 个：路由/准入/大小/标记判断、请求头映射与 Delta 解码、未命中、失败熔断、超时透传）。
- 演示项目 `D:/IdeaProjects/wrench-i18n-scg-demo`（Spring Boot 3.2.12 + Spring Cloud 2023.0.3）：
  - `GET /api/order/detail`（`Accept-Language: en-US`）经网关返回 `Paid / 3 items / Dec 22, 2026 / Cancel order / View details`，响应头含 `Content-Language`、`X-I18n-Applied: 1`、`X-I18n-Status: hit`、`Vary`，`Content-Length` 重算为 244；
  - zh-CN 返回对应中文；query `locale=en-US` 覆盖 `Accept-Language: zh-CN`；
  - 无标记 JSON 返回 `miss` 原文；HTML 响应直接透传；`X-I18n: off` 不调用数据面；
  - 上游 300KB chunked JSON 超过 `max-body-bytes=262144` 时自动切换为流式透传，完整返回 300072 字节且不改写；
  - 停止 sidecar 后请求 `detail` 仍返回 HTTP 200 原始未翻译 JSON（fail-open）。
- 已知限制：必须显式配置 `route-patterns` 白名单（空表示全部路由）；压缩响应、非 JSON/文本、`writeAndFlushWith` 流式写出不拦截；网关若在钩子之前压缩/签名/加密响应需调整过滤器顺序；`/inner/v1/transform` 已支持 `X-Internal-Token` 校验（§24）。


---

## 19. 控制台拆分（2026-12-23）

- 管理控制台（登录/用户/角色/菜单 + 国际化配置页面 + 发布回滚界面）独立为 `D:/IdeaProjects/wrench-i18n-console` 项目：4 个控制台后端模块 + 前端 `wrench-i18n-console-web` + 控制台 SQL 都在该项目内，依赖已发布到私服/本地仓库的 `wrench-i18n` 组件核心库（`wrench-i18n-{types,api,domain,case,infrastructure,trigger}`）。
- 本仓库回归纯组件：核心库 + 数据面 `wrench-i18n-sidecar-app`（:18080）+ 薄钩子 `wrench-i18n-gateway-hook`；管理 API / 发布 / 分发实现留在核心库，由控制台进程装配启动。
- 随后移除无界面控制面启动壳 `wrench-i18n-control-app`：其扫描范围与控制台启动类 `WrenchI18nConsoleApplication` 完全一致，保留即冗余；Dockerfile、README、design、runbook 与侧车默认 `distribution.base-url`（改为 `http://127.0.0.1:8080`）已同步。
- 依赖规则：核心库、数据面、钩子均不依赖控制台；控制台单向依赖核心库；控制台与数据面各自可独立部署，控制面不再提供独立启动壳。
- 包名统一：控制台使用 `vip.changpeng.myi18n.console.*`，配置前缀 `console.*`，不再出现原管理后台品牌字样；第三方许可声明随控制台项目保留。

---

## 20. 第一阶段改进落地（2026-12-24）

- **快照正确性**：同步比对版本号与 `manifestChecksum`，同版本不同内容强制重载；新增单元测试。
- **权限与审计**：管理接口按 `i18n:*` 权限串 `@PreAuthorize` 校验；预置国际化管理员/编辑/译员三角色与按钮权限；词条、译文、命名空间、语言、规则、映射、导入导出及发布/回滚/应急全部写审计；应急开启必须填写原因；生产 profile 启动检查弱密钥、空内部令牌、默认管理员密码。
- **可观测性**：控制台与数据面接入 Actuator + Micrometer Prometheus，提供转换判定/耗时/缺词、快照就绪/版本/刷新结果指标。
- **运营闭环**：词条 CSV/JSON 导入导出、批量审校/废弃/按语言复制译文、版本差异接口与控制台对比弹窗、缺失词条数据面聚合上报与控制台看板；控制台默认开启 `require-reviewed`。
- **转换模拟器（PM-4）**：数据面新增 `POST /inner/v1/simulate` 复用转换管线并输出规则/词条/映射/格式化诊断；控制台 `/api/v1/admin/simulate` 调用数据面并持久化调试样例（`i18n_simulate_sample`），页面展示最终 body 与诊断信息。
- **范围说明**：本阶段未拆 runtime/control 模块（AR-4），后续已于 §23 完成。

---

## 21. 工程化底座（AR-5 / AR-6 / AR-7，2026-12-24）

- **AR-5 多实例分发约束**：控制台启动检查 `distribution.type`；`local` 模式打印单实例/共享目录警示，设置 `I18N_DISTRIBUTION_STRICT=true` 时直接拒绝启动（多实例强制 s3 或共享卷）；runbook/README 补充部署约束。
- **AR-6 数据库迁移**：控制台引入 Flyway（`flyway-core` + `flyway-mysql`），唯一迁移源 `wrench-i18n-console-admin/src/main/resources/db/migration`：`V1__baseline.sql`（控制台表 + 国际化 13 张表 + 初始菜单/角色）、`V2__phase1_improvements.sql`（缺词统计、模拟样例、菜单角色更新）；`baseline-on-migrate=true` 兼容已有库（自动 baseline 到 V1 后执行增量），空库自动 V1→最新；删除控制台 `sql/` 重复脚本，组件 `docs/sql/schema.sql` 改为来源指引，compose 不再挂载 SQL。
- **AR-7 测试与交付**：两个仓库新增 GitHub Actions `ci.yml` 与 `release.yml`（`v*` tag 发布组件到私服、推送数据面/控制台镜像到 GHCR、Trivy CycloneDX SBOM）；控制台新增 Testcontainers 端到端集成测试 `ConsoleSidecarE2ETest`（MySQL+Redis+进程内数据面，覆盖权限、发布→分发→同步→转换、热更新、回滚、应急与审计）；组件根 POM 配置 `distributionManagement` 与源码包，控制台提供 `-Pprivate-repo` 私服依赖 profile（见 `docs/private-maven-repo.md`）；已保留 `scripts/e2e-smoke.sh` 与 `scripts/load-test.mjs` 基线。
- **AR-8 预热与降级兜底**：`SnapshotSyncOptionsVO` 增加 `preloadNamespaces/preloadLocales`（Binder 绑定 `index.preload-*`），`CompiledSnapshotAggregate.preload` 在同步/缓存加载时预热匹配分片；无快照时 `DegradedFallbackFilter` 将有效 `$i18n{key}` 清洗为可读 key 再返回（`X-I18n-Status: degraded`），不泄露原始标记。
- **AR-9 压缩与性能**：`HttpCompressionSupport` 提供 gzip/x-gzip/deflate 有界解压；代理与 SCG 钩子支持压缩响应解压后转换、成功移除 `Content-Encoding`、失败/超限原样透传；补充网关压缩顺序指引与轻量 JSON 重写/本地 SDK 评估（`docs/performance-evaluation.md`），并给出生产规格压测流程。

---

## 22. 发布流程与应急产品化（PM-2 / PM-5 / PM-3，2026-12-24）

- **草稿 vs 生效版本 Diff**：`ReleaseCaseImpl` 按快照构建同一套回退/物化规则在内存构造草稿内容（不落盘），与生效版本产物比较；接口 `GET /api/v1/admin/releases/draft-diff`，前端「草稿对比」展示新增/删除词条、译文变化、规则与映射集变化。
- **发布审批**：`wrench.i18n.control.release.require-approval`（默认 false，控制台 `I18N_REQUIRE_APPROVAL`）开启后发布必须传 `approvalId`；审批单落在新表 `i18n_release_approval`，记录申请时草稿指纹；审批通过/驳回/取消，审批人不能与申请人相同，审批权限串 `i18n:release:approve`（仅预置给国际化管理员）；发布时校验审批状态与当前草稿指纹，防审批后篡改内容。
- **定时发布**：提交审批时可指定 `publishAt`；审批通过后 `schedule_status=SCHEDULED`，控制台维护任务 `ConsoleMaintenanceJob` 定时扫描到期审批单执行发布，成功标记 `USED/EXECUTED`，失败记录 `FAILED` 与错误原因并写审计。
- **回滚原因**：回滚接口支持 `reason`，写入 `ROLLBACK` 审计记录；控制台回滚弹窗必填原因。
- **应急产品化**：`i18n_active_pointer` 增加 `emergency_reason` / `emergency_until`；开启应急须填原因、可选到期时间；控制台维护任务到期自动关闭应急并写 `EMERGENCY_AUTO_ENABLE` 审计；前端全局顶部横幅显示应急原因、到期时间与剩余倒计时；`/pointer/status` 供任意登录用户读取应急状态。
- **缺失词条补录**：缺失词条页支持一键跳转词条页并预填命名空间/模块/词条名，打开新增弹窗。
- **操作人修复**：`ConsoleOperatorFilter` 顺序调整到 Spring Security 过滤器链之后（`@Order(0)`），修复未显式传 `X-Operator` 时审计操作人为空/默认值的问题。
- **数据库迁移**：控制台新增 `V3__release_approval_and_emergency.sql`（指针应急字段、审批表、发布审批按钮权限）。

---

## 23. 运行时与控制面拆库（AR-4，2026-12-24）

- 新增 `wrench-i18n-runtime` 模块，承载数据面运行所需全部代码：`domain.runtime.*`、`domain.shared.*`、运行时依赖的规则/映射/快照模型（`MissingPolicyEnumVO`、`MappingSetAggregate`、`RuleSetAggregate`、`RuleEntity`、`MappingEntryEntity`、规则/映射 valobj、`SnapshotManifestVO`、`ShardRefVO`、`ArtifactRefVO`）、`cases.runtime.*`、`infrastructure.adapter.{port,repository}.runtime`、`infrastructure.gateway.runtime`、`SidecarProperties`、`trigger.http.{inner,proxy,common}`、`trigger.job.*`。包名保持不变。
- 控制面保留在原模块（`domain/case/infrastructure/trigger` 中的 catalog/policy/release + admin/distribution + `ControlProperties` + DAO/MyBatis/MySQL/MinIO），统一依赖 `runtime`，由控制台项目装配；未单独新建 `wrench-i18n-control` 聚合模块（控制面原本就是这 4 个库，避免多余壳模块）。
- `sidecar-app` 只依赖 `wrench-i18n-runtime`，不再传递 MyBatis、MySQL 驱动、MinIO、Spring Security 与控制面类；`SidecarApplication` 直接扫描 `vip.changpeng.myi18n`（类路径内只有运行时 Bean），去掉 DataSource/MyBatis 排除项。
- 启动壳不再需要按包名手工隔离；数据面 fat jar 从约 46MB 降至约 27MB，`BOOT-INF/lib` 仅含 `runtime/types/api`。
- 验证：组件 `mvn clean install` 89 个单测全部通过；控制台 `mvn package` 成功；控制台 Testcontainers 端到端测试通过；独立启动数据面 jar 验证健康检查、无快照 degraded 清洗、`/api/v1/admin/**` 返回 404。

---

## 24. AR-2 收尾：首次登录强制改密与内部接口令牌（2026-12-25）

- **首次登录强制改密**：`SysLoginController.getInfo` 返回 `forceChangePwd`（`sys_user.pwd_update_date` 为空，即从未改密或被管理员重置）；新增 `PasswordChangeRequiredFilter`（挂在 JWT 过滤之后），未改密时仅放行 `/getInfo`、`/getRouters`、`/logout`、`/captchaImage`、`/login`、`/register`、`/system/user/profile*`，其余请求返回 HTTP 403 `{"code":403,"msg":"首次登录必须修改初始密码"}`。`SysUserServiceImpl.resetPwd`（管理员重置）改用 `resetPwdRequireChange` 同时清空 `pwd_update_date`，用户下次登录必须改密；个人中心改密仍写当前时间。前端 `user` store 记录 `forceChangePwd`，路由守卫强制跳到个人中心「修改密码」页，改密成功后刷新信息并回首页。
- **数据迁移**：控制台新增 `V4__force_password_change.sql`，对仍使用种子默认密码的 `admin`/`ry` 清空 `pwd_update_date`（首次登录触发强制改密）。
- **内部接口令牌**：`InternalTokenVerifier`（`trigger.http.common`）定义受保护路径 `/inner/v1/{transform,simulate,locale/resolve,status}` 与恒定时间比较；`InternalTokenFilter` 在配置 `wrench.i18n.sidecar.internal-token` 后拦截上述路径，令牌缺失/不一致返回 HTTP 401（`code=4001`）；未配置令牌时放行并在启动时告警，生产 profile 由 `SidecarSafetyCheck` 拒绝启动。
- **调用方适配**：网关薄钩子新增 `wrench.i18n.hook.internal-token` 并随 `/inner/v1/transform` 请求携带 `X-Internal-Token`；控制台转换模拟器通过 `wrench.i18n.control.simulate.internal-token`（缺省复用 `wrench.i18n.control.internal-token`，即 `I18N_INTERNAL_TOKEN`）携带；冒烟/压测脚本支持 `I18N_INTERNAL_TOKEN` 环境变量带头。代理入口 `/**` 面向最终用户流量，不强制令牌，按网关网络边界保护。
- **验证**：组件 93 个单测通过（新增令牌校验 3 个、钩子令牌头 1 个）；控制台 Testcontainers E2E 通过（首次登录 403→改密→放行、数据面 `/status` 与 `/transform` 无令牌 401/带令牌 200、模拟器带令牌调用）；前端生产构建通过。

---

## 25. 翻译协作、多作用域与使用侧工具（PM-6 / PM-7 / PM-8，2026-12-25）

- **术语库与术语优先**：`i18n_glossary`（namespace/source_term/locale/target_term/preferred/description）与 `/api/v1/admin/collab/glossary` CRUD；发布校验链新增 `GlossaryConsistencyGateFilter`：优选术语的源术语出现在默认语言译文中时，目标语言译文必须包含目标术语，否则阻塞发布。
- **翻译记忆与机翻**：`GET /collab/memory?text=&sourceLocale=&targetLocale=` 从现有词条译文匹配（精确 100 / 包含 60 / 反向包含 50）；机翻通过 `IMachineTranslationPort` 解耦，`MachineTranslationGatewayService` 调用 `wrench.i18n.control.collab.mt.endpoint`（`{sourceLocale,targetLocale,texts}` → `{translations:[]}`），未配置返回明确错误；结果仅展示并标注「需人工审校」，不落库不改译文。
- **审校任务**：`i18n_review_task` 与 `/collab/review-tasks`（创建/列表/完成/取消/统计）；状态 `PENDING → DONE/CANCELLED`，写入审计；控制台「翻译协作」页面集中提供术语库、翻译记忆、机翻、审校任务四个标签；新增 `i18n:collab:view/edit/mt/task` 权限按钮，三个预置角色均授权。
- **多作用域发布**：`i18n_scope` 管理品牌/租户/环境（`/api/v1/admin/scopes`，`default` 不可停用/删除，新建自动初始化 `i18n_active_pointer` 行）；`i18n_release` 增加 `scope` 列，版本号全局唯一；发布/校验/回滚/差异/审批/应急全部按 scope 隔离，审批单与发布 scope 必须一致、跨 scope 版本回滚/查看被拒绝；定时发布与应急到期自动恢复遍历全部作用域；控制台发布页提供作用域选择。
- **数据面作用域绑定**：数据面配置 `wrench.i18n.sidecar.release-scope`（环境变量 `I18N_RELEASE_SCOPE`，默认 `default`），拉取指针带 `?scope=`，并校验响应指针 scope 与本地缓存 scope，避免同数据目录串用不同作用域；`/inner/v1/status` 返回 `scope` 字段。
- **使用侧 SDK 与 CI 校验**：`wrench-i18n-protocol` 提供 `vip.changpeng.myi18n.api.support.I18nMarker`（`key(...)`/`of(...).arg(...).build()`，数字/布尔裸值、字符串引号转义）；`GET /api/v1/admin/keys/constants?format=ts|java|json&namespace=` 基于 ACTIVE 词条生成常量（TS/Java/JSON），控制台词条页「导出常量」下载；`scripts/key-check.mjs` 扫描源码 `$i18n{...}` 标记，对照 `/keys/export?format=json` 校验 key 存在/状态与占位符参数一致，支持 `--src/--keys/--locales/--ext`，带 `node --test` 自测并接入组件 CI。
- **验证**：组件 95 单测 + key-check 4 项测试通过；控制台 Testcontainers E2E 覆盖 brand-a 独立发布且 default 指针不受影响、default 独立回滚、术语门禁拦截/放行、记忆命中、机翻未配置提示、任务完成与统计、常量导出；前端 `build:prod` 与后端打包通过。


---

## 26. 组件拆分阶段 0：拆分 protocol，瘦身 gateway-hook（2026-12-28）

- **新增模块 `wrench-i18n-protocol`**：从 `wrench-i18n-api` 迁出 `api.constant.I18nProtocolConstants`、`api.dto.inner.*`（8 个 inner DTO）、`api.util.HttpCompressionSupport`、`api.support.I18nMarker` 及对应 2 个单测；**包名保持不变**，调用方无需改 import。
- **依赖调整**：`wrench-i18n-gateway-hook` 依赖由 `wrench-i18n-api` 改为 `wrench-i18n-protocol`，依赖树中不再出现 `api` 的 44 个管理端 DTO；`wrench-i18n-api` 保留管理端 DTO 并传递依赖 `protocol` 以兼容现有调用方；`wrench-i18n-runtime` 显式依赖 `protocol` + `api`（`InnerTransformController` 仍引用 `SimulateRequestDTO/SimulateResultDTO`，阶段 2 随控制面迁移处理）。
- **验证**：组件 `mvn clean install` 全量通过（protocol 2 个 + 既有单测全部通过）；`demo-gateway` `mvn package` 成功（外部依赖坐标 `wrench-i18n-gateway-hook` 不变）；`dependency:tree` 确认 `gateway-hook` 仅依赖 `protocol`。


---

## 27. 组件拆分阶段 1：抽取共享内核 `wrench-i18n-core`（2026-12-28）

- **新增模块 `wrench-i18n-core`**（仅依赖 `types`，无 Spring/Web/ORM/Jackson）：从 `wrench-i18n-runtime` 迁出控制面与数据面共享的模型，**包名保持不变**：
  - `domain.shared.*`（`LocaleTagVO`、`MessageTemplateVO`、`PlaceholderKindEnumVO`、`PlaceholderSignatureVO`、`PluralRules`、`ShardBucketRule`、`TemplateRenderException`）；
  - `domain.policy.model.*`（`RuleSetAggregate`、`MappingSetAggregate`、`RuleEntity`、`MappingEntryEntity` 及 6 个 valobj）；
  - `domain.release.model.valobj.*`（`SnapshotManifestVO`、`ShardRefVO`、`ArtifactRefVO`）；
  - `domain.catalog.model.valobj.MissingPolicyEnumVO`；
  - 对应 4 个单测（`RuleSetAggregateTest`、`RuleConditionVOTest`、`LocaleTagVOTest`、`MessageTemplateVOTest`）一并迁入。
- **缺词统计归位控制面**：`MissingKeyStatEntity` 与 `IMissingKeyRepository`（仅控制面 `MissingKeyStatCaseImpl` 与 `MissingKeyRepository` 使用）移入 `wrench-i18n-domain`，包名不变。
- **依赖调整**：`domain`/`case`/`infrastructure`/`trigger` 的 `runtime` 依赖改为 `core`（`domain → types + core`，`case → api + domain + core`，`infrastructure → domain + core`，`trigger → api + case + core`）；`runtime` 显式依赖 `core`；控制台 `console-admin` 增加 `wrench-i18n-runtime` 的 **test scope** 依赖（仅 `ConsoleSidecarE2ETest` 内嵌启动 `SidecarTestApp` 使用），控制台根 pom 的 `dependencyManagement` 同步补充。
- **实际迁移面**：共享类只有 21 个（不是原先预估的 30+ 模板/编解码类）；控制面快照编码在 `infrastructure.adapter.port.control.SnapshotCodecPort`，不引用运行时的 `CompiledSnapshotAggregate`/`CompiledShardVO`，故模板渲染与编译模型仍留在 runtime。
- **验证**：组件 `mvn clean install` 全量通过（core 31 个测试 + 其余全部通过）；`dependency:tree` 确认 4 个控制面模块不再出现 `wrench-i18n-runtime`；控制台 `mvn test-compile`（含 E2E 测试源码）通过；`demo-gateway` 编译通过。


---

## 28. 组件拆分阶段 2：控制面迁入控制台 `wrench-i18n-console-i18n`（2026-12-29）

- **新增 `wrench-i18n-console` 模块 `wrench-i18n-console-i18n`**（单模块 + 内部包分层，包名保持 `vip.changpeng.myi18n.{api.dto.admin,domain,cases,infrastructure,trigger}.*` 不变）：
  - 原 `wrench-i18n-domain`（控制面领域）、`wrench-i18n-case`、`wrench-i18n-infrastructure`（含 18 个 `mybatis/mapper/*.xml`）、`wrench-i18n-trigger` 全部迁入；
  - 原 `wrench-i18n-api` 的 42 个管理端 DTO 迁入（保留 `api.dto.admin` 包名）；`SimulateRequestDTO`/`SimulateResultDTO` 因数据面 `/inner/v1/simulate` 也要用，移入 `wrench-i18n-protocol` 的 `api.dto.inner` 并同步 5 处 import；`SimulateSampleDTO` 留在 `api.dto.admin`（仅控制面）；
  - 控制面异常处理器 `I18nExceptionHandler` 复制一份到 `console-i18n` 的 `trigger.http.common`（保证管理接口 `Response.fail` 错误格式；数据面侧车仍用 runtime 中的同名类）；
  - 4 个控制面单测随迁入 `console-i18n`。
- **组件库精简为 6 个模块**：`types`、`protocol`、`core`、`runtime`、`sidecar-app`、`gateway-hook`；移除 `api`、`domain`、`case`、`infrastructure`、`trigger` 模块及根 pom 对应依赖管理；`runtime` 去掉 `api` 依赖（只依赖 `protocol/core/types`）。
- **控制台装配**：父 pom 增加 `console-i18n` 模块与依赖管理（移除原控制面组件依赖，新增 `protocol`/`core` 管理）；`console-admin` 依赖改为 `console-i18n + types`（另保留 `runtime` test scope 供 `ConsoleSidecarE2ETest` 启动 `SidecarTestApp`）；启动类 `scanBasePackages`、`@MapperScan("vip.changpeng.myi18n.infrastructure.dao")`、`mybatis.mapperLocations` 因包路径不变无需改动。
- **E2E 测试修正**：`ConsoleSidecarE2ETest` 创建审校任务补充 `keyIds`（适配审校任务关联词条与完成校验）；本地有百度机翻凭据时需以 `I18N_MT_PROVIDER=http I18N_MT_ENDPOINT=` 运行以匹配「未配置机翻」断言。
- **验证**：组件 `mvn install` 6 模块通过（93 个单测：protocol 7 + core 31 + runtime 47 + hook 8）；控制台全量 `clean package` 通过；`console-i18n` 16 个单测通过；`ConsoleSidecarE2ETest` 全链路通过（控制台配置→发布→侧车同步→转换→回滚/应急/协作/常量导出）；控制台 fat jar 仅含 `console-* + core/protocol/types`，不再含 `runtime`；demo-gateway 编译通过；控制台已用新 jar 在 8080 启动验证分发接口返回 200。
