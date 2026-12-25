# Wrench i18n 评审与改进优先级

> 评审日期：2026-12-24　适用范围：`wrench-i18n` 组件仓库、`wrench-i18n-console` 控制台、`wrench-i18n-scg-demo` 演示工程  
> 视角：产品经理 + 架构师　结论：核心链路已跑通（热配置、发布/回滚、应急英文渲染、代理/SCG 钩子），可进入试点；下一阶段重点是补齐运营闭环、安全审计、可观测性与工程化交付。

---

## 1. 现状结论

已具备并验证的能力：

- 控制面：命名空间、语言、词条/译文、审校、规则、映射集、发布校验/发布/回滚、指针与应急总闸、审计查询；独立控制台提供登录、用户/角色/菜单及国际化管理页面。
- 数据面：快照轮询、本地磁盘缓存、离线启动、分片惰性加载与 LRU、`/inner/v1/transform`、`/inner/v1/locale/resolve`、`/inner/v1/status`、代理转发入口。
- 接入：翻译代理壳与 Spring Cloud Gateway 薄钩子（有界缓冲、超时、熔断、失败透传）；演示网关 + 上游端到端通过。
- 热更新：发布、回滚、应急总闸均在一个轮询周期（约 10–15s）内自动生效，无需重启。
- 应急总闸：开启后忽略请求语言与规则门禁，统一按 `wrench.i18n.sidecar.transform.emergency-locale`（默认 `en-US`）渲染，不返回 `$i18n{...}` 原始标记。
- 质量：组件 95 个单元测试通过 + key 校验脚本 4 项自测；控制台 Testcontainers 集成 E2E 通过（含首次登录强制改密、内部接口令牌、多作用域独立发布与回滚隔离、术语门禁、翻译记忆、机翻未配置提示、审校任务流转、key 常量导出）；全链路手工冒烟通过；`scripts/e2e-smoke.sh` 14 项冒烟通过；压测基线与性能评估见 `docs/load-baseline.md`、`docs/performance-evaluation.md`。

---

## 2. 优先级定义

| 级别 | 定义                              | 处理要求         |
| -- | ------------------------------- | ------------ |
| P0 | 影响线上正确性、安全合规或核心运营闭环；不解决会阻塞试点/上线 | 第一阶段完成，带验收用例 |
| P1 | 明显影响效率、可维护性或扩展性；试点期需排期          | 第二阶段完成       |
| P2 | 体验优化或规模化阶段能力；按业务节奏规划            | 第三阶段评估       |

工作量粗估：S（≤3 人日）、M（3–10 人日）、L（>10 人日）。

---

## 3. 产品经理视角

| 编号   | 优先级 | 问题/机会           | 现状依据                                        | 建议方案                                                | 工作量 | 验收标准                                   |
| ---- | --- | --------------- | ------------------------------------------- | --------------------------------------------------- | --- | -------------------------------------- |
| PM-1 | P0  | 缺少导入/导出与批量操作    | 控制台词条只能逐条新增/编辑，译文逐条保存/审校                    | 支持 Excel/CSV/JSON 导入导出；批量审校、批量废弃、按源语言复制译文           | M   | 1000 条词条导入 ≤10s；导入校验行级报错；导出内容可回导       |
| PM-2 | P0  | 发布流程缺少差异对比与审批   | 仅支持校验、发布、回滚；`require-reviewed` 只是开关，无发布差异视图 | 增加版本 Diff（新增/修改/删除的 key 与译文）、发布说明模板、可选审批角色、定时发布     | M   | 发布前可查看并确认 Diff；回滚记录原因；审批开关可配置          |
| PM-3 | P0  | 线上缺失词条没有反馈闭环    | 缺词只在响应里返回可读 key 并计入 `missingCount`，控制台不可见   | 数据面统计缺失 key/命名空间/语言/次数并上报控制面；控制台提供缺失词条看板与一键补录       | M   | 缺失发生 1 分钟内看板可见；支持按频次排序与跳转补录            |
| PM-4 | P1  | 缺少转换预览/调试工具     | 设计文档曾列 `/simulate`，实际未实现；前端无调试页             | 控制台增加「转换模拟器」：输入路由、语言、示例 JSON，展示命中的规则/词条/映射/格式化与最终结果 | M   | 可保存调试样例；结果与线上 `/inner/v1/transform` 一致 |
| PM-5 | P1  | 应急总闸产品化不足       | 已改为 en-US 渲染，但页面仅改文案，无全局态提示、原因与到期提醒         | 顶部全局应急横幅；开启时填写原因；审计展示；可选到期提醒/自动恢复                   | S   | 任意页面可见当前处于应急态；审计含操作人与原因                |
| PM-6 | P1  | 翻译协作能力有限        | 无术语库、翻译记忆、自动翻译、上下文说明                        | 映射集扩展为术语库；增加译员角色与审校任务分配；预留机翻接口（结果需人工审校）             | L   | 审校任务可分配/统计；术语优先于普通译文                   |
| PM-7 | P2  | 多 scope 发布未开放   | `release.scope` 实际只有 `default` 一条指针         | 支持多 scope（品牌/租户）管理、发布与数据面绑定策略                       | L   | 不同 scope 可独立发布/回滚，互不影响                 |
| PM-8 | P2  | 使用侧缺少 SDK 与静态检查 | 上游手写 `$i18n{namespace.module.name}` 字符串     | 提供轻量 key 常量生成/校验工具，可在 CI 校验 key 存在、占位符签名一致          | M   | CI 可拦截不存在的 key 与签名不一致                  |

---

## 4. 架构师视角

| 编号   | 优先级 | 问题/机会             | 现状依据                                                                                                                                            | 建议方案                                                                                                         | 工作量 | 验收标准                                         |
| ---- | --- | ----------------- | ----------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------ | --- | -------------------------------------------- |
| AR-1 | P0  | 同版本号不同内容不触发重载     | `SnapshotManageServiceImpl.refresh()` 仅比较 `current.getVersion() == version` 即提前返回，但会把新指针的 `manifestChecksum` 写入状态，导致“状态新、内容旧”                   | 同时比较 `manifestChecksum`（与已加载 manifest 校验和对比），不一致时强制重载并校验分片；补充单元测试                                            | S   | 重建/恢复后同版本重新发布，数据面在轮询周期内加载新内容；状态与实际一致         |
| AR-2 | P0  | 管理接口权限与审计不完整      | 核心库 `trigger/http/admin/*` 无 `@PreAuthorize`，控制台任意登录用户可改配置/发布/开应急；审计仅覆盖发布/回滚/应急，词条、规则、映射、语言变更与登录无审计；默认 `admin/admin123`、默认 `TOKEN_SECRET` 未强制修改 | 为管理接口补权限注解/权限串并接入控制台角色；配置变更全量写审计；首次登录强制改密；生产启动校验弱口令/默认密钥；远程内部接口补 token/mTLS                                  | M   | 无权限账号调用返回 403；所有写操作可在审计页查询；弱口令无法启动生产 profile |
| AR-3 | P0  | 可观测性不足            | 无 Actuator/Micrometer/Prometheus，仅 `/inner/v1/status` 与日志；缺命中率、跳过/降级率、P99、缺失词条、刷新失败、熔断指标                                                        | 引入 Spring Boot Actuator + Micrometer；暴露转换、快照、钩子/代理指标；提供 Grafana 看板与告警规则                                      | M   | `/actuator/health` 可用；核心指标可采集；多实例版本收敛可观测     |
| AR-4 | P1  | 运行时与控制面模块未拆库      | `sidecar-app` 依赖全部 6 个核心库，包含 `trigger.http.admin`、MyBatis DAO、MySQL/MinIO 驱动，仅靠包扫描隔离；产物约 46MB                                                   | 拆分为 `wrench-i18n-runtime`（数据面+领域运行时）与 `wrench-i18n-control`（管理 API/DAO/发布）；控制台依赖 control，sidecar 只依赖 runtime | L   | sidecar 依赖树不含管理端/MySQL/MinIO；镜像体积与启动扫描范围收敛   |
| AR-5 | P1  | `local` 分发存储多实例风险 | `distribution.type=local` 产物写在控制台本机目录；控制台多实例且目录不共享时，数据面可能请求到没有 blob 的节点返回 404                                                                   | 多实例强制 S3/MinIO 或共享卷；启动时校验并告警；文档补充部署约束                                                                        | S   | 多实例控制台 + S3 分发通过；local 模式启动打印单实例警告           |
| AR-6 | P1  | 数据库脚本无迁移机制且双份维护   | 组件 `docs/sql/schema.sql` 与控制台 `sql/wrench_i18n_tables.sql` 手工同步                                                                                 | 以控制台为唯一维护源，引入 Flyway/Liquibase 版本化迁移；组件文档改为引用                                                                | M   | 空库一键迁移；升级路径可重复执行；两份表结构不再手工同步                 |
| AR-7 | P1  | 测试与交付流水线缺口        | 65 个单测集中在领域层；缺 Controller/集成/契约测试；无 CI、镜像发布、SBOM                                                                                                | 补 Testcontainers E2E（管理 API 鉴权、发布→分发→同步→回滚/应急、钩子超时熔断）；接入 CI、私服依赖发布、镜像构建与扫描；增加加载压测（侧车 CPU、钩子 P99）             | L   | 主链路 E2E 自动跑通；发布包与镜像可由流水线产出                   |
| AR-8 | P2  | 预热与无快照兜底          | `index.preload-namespaces/preload-locales` 配置未使用；无快照 `degraded` 时仍透传原文                                                                          | 实现启动预热；评估无词典时对 `$i18n{}` 标记清洗兜底（降级为可读 key）                                                                   | M   | 启动后首批请求无冷编译抖动；无快照时不出现原始标记                    |
| AR-9 | P2  | 运行时性能边界           | 仅处理未压缩 JSON/text；每请求同步解析改写；压缩响应、SSE、大响应直接透传                                                                                                     | 明确网关压缩过滤器顺序约束；评估压缩响应处理、轻量 JSON 重写、本地 SDK 模式；补齐压测基线                                                           | M   | 给出单实例吞吐/P99 基线；压缩响应的接入指引可执行                  |

> 已核对说明：`index.preload-*` 目前只有配置字段、无使用代码；审计调用集中在 `ReleaseCaseImpl`；控制台系统模块已有 `@PreAuthorize`，国际化管理接口在核心库中未加权限校验。

---

## 5. 实施路线图

| 阶段       | 目标     | 内容                                                                                       | 预计投入      |
| -------- | ------ | ---------------------------------------------------------------------------------------- | --------- |
| 第一阶段（P0） | 可安全试点  | AR-1 同版本重载修复；AR-2 权限+全量审计+弱口令检查；AR-3 基础可观测；PM-1 导入导出/批量；PM-2 版本 Diff 与发布确认；PM-3 缺失词条反馈看板 | 约 6–8 人周  |
| 第二阶段（P1） | 提效与可维护 | PM-4 转换模拟器；PM-5 应急产品化；AR-4 runtime/control 拆库；AR-5 多实例分发约束；AR-6 数据库迁移；AR-7 E2E 与 CI/压测   | 约 8–10 人周 |
| 第三阶段（P2） | 规模化能力  | PM-6 翻译协作；PM-7 多 scope；PM-8 使用侧 SDK/CI 校验；AR-8 预热与兜底；AR-9 性能增强                           | 按业务节奏拆迭代  |

建议立即启动的三件事：**AR-1（正确性）、AR-2（安全审计）、PM-1 + PM-3（运营闭环）**，投入产出最高。

---

## 6. 待评审确认项

1. 权限模型：国际化管理是按角色分权（管理员/译员/只读），还是沿用当前“登录即可操作”过渡？
2. 应急总闸：`emergency-locale` 是否按环境固定为 en-US，是否需要“到期自动恢复”与开启原因必填？
3. 缺失词条上报：数据面统计采用内存聚合 + 定时上报，还是每次响应附带轻量计数？上报频率与保留周期？
4. 多实例部署形态：控制台是否多副本？若多副本，分发存储直接切 S3/MinIO 还是先用共享卷？
5. 组件拆分时机：是否在试点前拆 `runtime/control`，还是试点后按版本升级窗口安排？
6. 审批与发布：是否强制「翻译审校 → 发布审批 → 发布」三级流程，还是保留单人直接发布开关？

---

## 8. 第一阶段实施进度（2026-12-24）

| 编号   | 状态     | 落地内容                                                                                                           |
| ---- | ------ | -------------------------------------------------------------------------------------------------------------- |
| AR-1 | ✅ 已完成  | `SnapshotManageServiceImpl` 同版本比对 `manifestChecksum`，不一致强制重载；补充 4 个单测                                          |
| AR-2 | ✅ 已完成 | 管理接口 `@PreAuthorize('i18n:*')`；预置国际化管理员/编辑/译员角色与按钮菜单；全部配置写操作与导入导出写审计；应急开启原因必填；生产 profile 启动校验弱密钥/空内部令牌/默认管理员密码；**首次登录强制改密**（`forceChangePwd` + `PasswordChangeRequiredFilter` 403 拦截 + 前端强制跳转个人中心改密 + 管理员重置密码也强制下次改密，V4 迁移清空默认密码种子）；**内部接口令牌**（数据面 `/inner/v1/{transform,simulate,locale/resolve,status}` 校验 `X-Internal-Token`，网关钩子/控制台模拟器/脚本均透传，未配置时生产 profile 拒绝启动）；TLS/mTLS 由部署层网关/Service Mesh 终止 |
| AR-3 | ✅ 基本完成 | 控制台与数据面接入 Actuator + Micrometer Prometheus，暴露健康检查与转换/快照/缺词指标。**剩余**：Grafana 看板模板与告警规则文件 |
| PM-1 | ✅ 已完成  | 词条 CSV/JSON 导出与导入（覆盖开关）、批量审校、批量废弃、按语言复制译文；前端选择列与操作按钮。未做 1000 条导入耗时基准测试 |
| PM-2 | ✅ 已完成 | 发布默认开启 `require-reviewed`；新增草稿 vs 生效版本差异接口 `GET /releases/draft-diff` 与控制台「草稿对比」；发布审批开关 `wrench.i18n.control.release.require-approval`（控制台环境变量 `I18N_REQUIRE_APPROVAL`，默认 false）；审批单提交/通过/驳回/取消（`i18n:release:approve` 仅管理员，审批人不能与申请人相同，草稿指纹防审批后变更）；定时发布（审批时填 `publishAt`，控制台维护任务扫描执行并记录成功/失败）；回滚必填原因并写入审计 |
| PM-3 | ✅ 已完成 | 数据面缺词内存聚合 + 15s 定时上报；`i18n_missing_key_stat` 表；控制台「缺失词条」看板；新增「补录词条」一键跳转词条页并预填命名空间/模块/词条名 |
| PM-4 | ✅ 已完成 | 数据面 `/inner/v1/simulate` 复用转换管线并返回规则/词条/映射/格式化诊断；控制台「转换模拟器」页面及调试样例持久化；模拟调用带超时、重试与退避 |
| PM-5 | ✅ 已完成 | 应急总闸开启原因必填并写入审计；`i18n_active_pointer` 增加 `emergency_reason` / `emergency_until`；开启时可选到期时间，控制台维护任务到期自动关闭并写 `EMERGENCY_AUTO_ENABLE` 审计；控制台全局顶部应急横幅（原因、到期时间、剩余倒计时，30s 轮询）；任意登录用户可通过 `/pointer/status` 读取应急状态 |
| PM-6 | ✅ 已完成 | 术语库 CRUD（`i18n_glossary`，发布门禁 `GlossaryConsistencyGateFilter` 强制优选术语落入目标译文）；翻译记忆 `GET /collab/memory` 从现有译文匹配原文+译文；机翻端口 `IMachineTranslationPort` + HTTP 适配（`wrench.i18n.control.collab.mt.endpoint`，未配置明确报错，结果标记需人工审校且不自动落库）；审校任务分配/完成/取消与统计（`i18n_review_task` + `/collab/review-tasks*`）；控制台「翻译协作」页面四标签 |
| PM-7 | ✅ 已完成 | `i18n_scope` 作用域管理（`/scopes` CRUD，default 不可停用/删除，新建自动初始化指针）；`i18n_release` 增加 `scope`；发布/校验/回滚/差异/审批/应急全部按 scope 隔离（发布/审批校验 scope 一致、跨 scope 版本拒绝）；控制台发布页作用域选择 + 「发布作用域」管理页；数据面 `wrench.i18n.sidecar.release-scope` / `I18N_RELEASE_SCOPE` 绑定作用域并校验指针 scope（缓存不串用）；维护任务定时发布与应急自动恢复遍历全部 scope |
| PM-8 | ✅ 已完成 | 使用侧轻量 SDK 工具 `I18nMarker`（`$i18n{key; args}` 构造与转义，单测覆盖）；`GET /api/v1/admin/keys/constants?format=ts\|java\|json` 生成 key 常量，控制台词条页「导出常量」；CI 静态校验脚本 `scripts/key-check.mjs`（扫描源码标记校验 key 存在/状态/占位符签名，单测 + 组件 CI 执行，用法见 README/design §25） |
| AR-4 | ✅ 已完成 | 新增 `wrench-i18n-runtime`（domain.runtime/shared + 运行时模型 + cases.runtime + 运行时适配/接口/任务/配置），控制面四库（domain/case/infrastructure/trigger）依赖 runtime 并由控制台装配；sidecar 仅依赖 runtime，fat jar 46MB→约 27MB，`BOOT-INF/lib` 无 MyBatis/MySQL/MinIO 与控制面类；控制台 E2E 与独立数据面启动验证通过（见 design §23） |
| AR-5 | ✅ 已完成 | 控制台启动检查 `distribution.type`：local 模式打印单实例/共享目录警示，`I18N_DISTRIBUTION_STRICT=true` 时拒绝启动；runbook/README 补充多实例约束 |
| AR-6 | ✅ 已完成 | 控制台接入 Flyway（`V1__baseline.sql` + `V2__phase1_improvements.sql`，`baseline-on-migrate` 兼容已有库）；空库 V1→V2 实测通过，已有库自动 baseline→V2 实测通过；删除控制台 `sql/` 与组件重复表结构，仅保留来源指引；compose 与文档同步 |
| AR-7 | ✅ 已完成 | 组件 76 个单测；控制台 Testcontainers 集成 E2E（`ConsoleSidecarE2ETest`，MySQL+Redis+进程内数据面，覆盖权限/发布/分发/同步/转换/热更新/回滚/应急/审计，实测通过）；两端 CI（测试/打包/镜像/SBOM）与发布流水线（`v*` tag 发布组件到私服、推送数据面/控制台镜像到 GHCR）；`scripts/e2e-smoke.sh`、`scripts/load-test.mjs` 与 `docs/load-baseline.md`；私服发布与消费文档 `docs/private-maven-repo.md`。生产规格独立压测机基线归入 AR-9 |
| AR-8 | ✅ 已完成 | `index.preload-namespaces/preload-locales` 启动/刷新预热分片（`SnapshotSyncOptionsVO` → `CompiledSnapshotAggregate.preload`，支持按命名空间、语言或交集；E2E 断言预热分片数；新增 `wrench_i18n_snapshot_loaded_shards` 指标）；无快照 `degraded` 时由 `DegradedFallbackFilter` 将有效 `$i18n{key}` 清洗为可读 key，`X-I18n-Status: degraded`，opt-out/已翻/压缩/超限/非文本保持原样 |
| AR-9 | ✅ 已完成（目标环境实测待执行） | 代理与 SCG 钩子支持 `gzip`/`x-gzip`/`deflate` 有界解压转换并失败回退原样透传（公共工具 `HttpCompressionSupport` 单测覆盖）；压缩顺序指引、轻量 JSON 重写/本地 SDK 评估见 `docs/performance-evaluation.md`；开发机基线见 `docs/load-baseline.md`，生产规格压测流程已文档化，目标环境实测数据需在独立压测机执行后填入记录 |

> 说明：PM-2、PM-5、AR-2、AR-3 的主体已落地，表中已单列剩余子项；清单以本节为准。

---

## 9. 证据索引

- 快照刷新逻辑：`wrench-i18n-runtime/src/main/java/vip/changpeng/myi18n/domain/runtime/service/snapshot/SnapshotManageServiceImpl.java`
- 应急策略与准入/渲染：`wrench-i18n-runtime/.../domain/runtime/service/emergency/EmergencyFallbackPolicy.java`、`.../filter/AdmissionFilter.java`、`.../filter/RenderFilter.java`
- 管理接口：`wrench-i18n-trigger/src/main/java/vip/changpeng/myi18n/trigger/http/admin/*`
- 强制改密与内部令牌：`wrench-i18n-console-framework/.../security/filter/PasswordChangeRequiredFilter.java`、`wrench-i18n-console-admin/.../db/migration/V4__force_password_change.sql`、`wrench-i18n-runtime/.../trigger/http/common/InternalTokenFilter.java`、`InternalTokenVerifier.java`
- 审计范围：`wrench-i18n-case/src/main/java/vip/changpeng/myi18n/cases/release/impl/ReleaseCaseImpl.java`
- 控制台安全与菜单：`wrench-i18n-console-framework/.../SecurityConfig.java`、`wrench-i18n-console-admin/src/main/resources/db/migration/V1__baseline.sql`
- 表结构唯一维护源：`wrench-i18n-console/wrench-i18n-console-admin/src/main/resources/db/migration`（组件 `docs/sql/schema.sql` 仅为来源指引）
- 集成测试与私服：`wrench-i18n-console/.../e2e/ConsoleSidecarE2ETest.java`、`wrench-i18n/docs/private-maven-repo.md`、`.github/workflows/release.yml`
- 预热与降级兜底：`CompiledSnapshotAggregate.preload`、`SnapshotManageServiceImpl`、`DegradedFallbackFilter`、`RewriteFilter`
- 压缩与性能评估：`HttpCompressionSupport`、`ProxyController`、`I18nGatewayHookFilter`、`docs/performance-evaluation.md`、`docs/load-baseline.md`

