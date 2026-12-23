# 旧 myi18n 下线清单（M4）

> 目标：把 `D:\IdeaProjects\myi18n` 从业务链路完整摘除，同时保留可回滚窗口。
> 新组件：`wrench-i18n-control-app`（控制面）+ `wrench-i18n-sidecar-app`（数据面/代理）。

## 0. 原则

- 旧项目代码与旧表在回滚窗口内**只冻结、不删除**；先切读、再停写、最后下线。
- 网关侧只改路由目标，不在旧服务上继续加逻辑。
- 新数据不再写 `${module.label}` 进入业务表；新文案统一 `$i18n{namespace.module.name}`。
- 每个阶段都保留可执行的回滚动作（见第 6 节）。

## 1. 迁移前盘点（T-7 天）

- [ ] 导出旧表备份：`myi18n.t_i18n_allocate`（含 `pid/type/module/label/langs/to_web`），并记录行数、语言码分布。
- [ ] 盘点消费方：
  - 谁在读旧表或 Redis key `language_java`（后端）与 `language_zone`（前端）；
  - 谁在调 `/Redis/refresh`、`getI18nBag`、`getMobelBag`、旧 `TestController` 接口；
  - 哪些业务表字段仍存 `${...}` 标记（如 `products.pname`、`category.cname`）；
  - 哪些前端/客户端仍发送旧 `language: CN/US/GB` 请求头。
- [ ] 盘点旧服务自动化：定时任务 `TimerTask`（旧仓库每 2 小时全量刷新 Redis）、启动预热、手工刷新脚本。
- [ ] 安全盘点：旧仓库 `application-dev.yml` / `application-prod.yml` 明文 DB、Redis 密码与公网 DB 地址是否仍可用；`/Redis/refresh` 是否对公网暴露。
- [ ] 确认旧服务回滚窗口（建议 ≥ 7 天）与责任人。

## 2. 新环境就绪（T-6 ~ T-4 天）

- [ ] MySQL 8 实例与库 `wrench_i18n`，执行 `docs/sql/schema.sql`。
- [ ] 启动 `wrench-i18n-control-app`（`18081`），配置 `I18N_INTERNAL_TOKEN`（随机高强度），按需配置 `distribution.type=local|s3`。
- [ ] 确认 `GET /api/v1/admin/pointer` 正常；管理接口不暴露公网（或由网关鉴权/白名单）。
- [ ] 部署 ≥2 个 `wrench-i18n-sidecar-app` 实例（`18080`，同机回环或内网多实例），挂载 `data-dir` 持久卷（可选）。
- [ ] 配置命名空间/语言/规则/映射集；需要保留旧长文本内嵌 `${...}` 行为时，确认对应命名空间 `embedded_marker_enabled=1`（旧整值标记不依赖该开关）。

## 3. 数据导入（T-3 天）

- [ ] 将旧库 `t_i18n_allocate` 恢复到同一 MySQL 实例的 `myi18n` 库（或按脚本头注释调整来源库名）。
- [ ] 执行导入脚本：

  ```bash
  mysql -uroot -p --default-character-set=utf8mb4 wrench_i18n < docs/migration/import_legacy_i18n.sql
  ```

- [ ] 检查脚本输出：
  - `keys_imported`、`translations_imported` 与源表数量匹配；
  - `issues = 0`；若存在 `UNKNOWN_LOCALE`（非 CN/US/GB）、`VALUE_TOO_LONG`（>1000 字符）、`DUPLICATE_FULL_KEY`，逐条处理后重跑脚本（脚本可重复执行）。
- [ ] 抽查映射结果：
  - `to_web=1` → `web` 命名空间；`module=exception` → `err`；其余 → `default`；
  - `label` 为 `#1111/@9999` 等规范化成 `k_1111/k_9999`，原始 `${module.label}` 保存在 `legacy_keys`；
  - 译文为 `PLAIN / IMPORT / REVIEWED`。
- [ ] 在控制台/API 检查词条、译文；`POST /api/v1/admin/releases/validate` 通过后发布 v1。
- [ ] 核对 `GET /inner/v1/distribution/manifests/1` 包含 `legacyAliases`（旧标记索引）与预期分片。

## 4. 灰度接入与并行验证（T-2 ~ T-1 天）

- [ ] 数据面 `GET /inner/v1/status`：`ready=true`、`version` 为已发布版本。
- [ ] 配置 `wrench.i18n.sidecar.proxy.routes`：路径前缀 → 原上游；先用测试/低风险路由。
- [ ] 网关只改一条低风险路由目标到数据面（例如 `/api/order/detail`），不改路径。
- [ ] 用真实请求验证：
  - 旧标记 `${products.#1111}`、`${category.@9999}`、`${exception.@1}`、`${web.hello}` 返回正确语言；
  - 普通 `${快递柜}` 类用户内容不被误替换；
  - 旧 `language: CN/US/GB` 头与 `Accept-Language` 均正确协商；
  - 命中响应带 `Content-Language`、`X-I18n-Applied`、`Vary`，`ETag` 被移除；未命中/非 JSON/大响应/压缩透传正常；
  - 新旧接口响应抽样比对（字段、类型、数字精度、`null` 保持）；差异仅允许译文文本不同。
- [ ] 观察日志：`proxy transform failed`、`snapshot refresh failed`、502/504/413/404 比例。
- [ ] 按 1 条 → 1 个服务 → 全量路由逐步放量；每次放量后观察 ≥ 30 分钟。
- [ ] 旧服务保持运行但停止新功能开发；旧 Redis 刷新任务可与新发布并行（互不影响）。

## 5. 旧服务下线步骤

### 5.1 停写与冻结

- [ ] 冻结旧表 `t_i18n_allocate` 的所有写入入口（旧后台/手工脚本/管理接口）。
- [ ] 停用旧 `/Redis/refresh`（如对公网暴露立即关闭或加内网限制）与旧 `TimerTask` 定时刷新。
- [ ] 确认业务库不再新增 `${module.label}` 标记；新需求走 `$i18n{namespace.module.name}` 或新控制台词条。

### 5.2 切读

- [ ] 网关将剩余需国际化的路由全部指向数据面。
- [ ] 观察 24–72 小时：业务无回归、无未翻译投诉、数据面无持续降级/报警。
- [ ] 确认没有调用方再访问旧 `getI18nBag`、`getMobelBag`、`/Redis/refresh`、旧 `TestController` 接口。

### 5.3 下线旧服务与旧表

- [ ] 停止旧 `myi18n` 服务实例，摘除注册中心/负载均衡/网关指向。
- [ ] 归档旧表与旧 Redis key：
  - 保留 `t_i18n_allocate` 备份（≥ 30 天，放冷备/对象存储，不放公网）；
  - 删除/归档 Redis key `language_java`、`language_zone`（先确认无其他服务引用）。
- [ ] 清理旧服务部署物：旧 jar/镜像/容器、旧配置（`application-dev.yml`/`application-prod.yml` 明文凭据）、旧日志（确认无敏感信息）。
- [ ] 移除业务代码中的旧接入点（在业务仓库执行，不在本组件仓库）：`@EnableTranslation`、`TranslationAspect` 依赖、`getI18nBag`/`getMobelBag` 调用、`/Redis/refresh` 调用、旧 `language` 头透传逻辑（如网关可继续兼容则保留）。
- [ ] 业务库中仍存 `${...}` 的历史数据：
  - 前台展示路径已由兼容方言兜底；
  - 新写入数据改存 `$i18n{...}` 或改由内容本地化方案处理；
  - 只在确实需要读旧值的历史数据上保留 `${...}`，并在后续迭代迁移。

### 5.4 安全收尾

- [ ] 轮换旧仓库出现过的全部明文凭据：MySQL 密码、Redis 密码、任何公网 DB/Redis 访问凭据。
- [ ] 检查旧仓库 Git 历史/镜像/CI 变量：确认是否公开或存在 fork；必要时清理仓库权限与历史泄露面。
- [ ] 关闭旧服务对外端口、公网数据库访问、公网 Redis。
- [ ] 检查新环境：`I18N_INTERNAL_TOKEN` 非默认值；控制面管理接口仅内网；数据面不暴露公网；`X-Operator` 审计可追溯。

## 6. 回滚点

| 阶段 | 回滚动作 | 说明 |
|---|---|---|
| 数据导入后、未切流量 | 不切网关即可，旧服务不受影响 | 新库/产物可保留或重新导入 |
| 单条路由灰度 | 网关把该路由目标改回旧服务 | 旧表/旧 Redis 仍在线；秒级回切 |
| 部分服务切读 | 网关逐条改回旧服务目标；必要时回滚新快照版本（`POST /api/v1/admin/releases/{version}/rollback`） | 新组件回滚只改指针，数据面自动跟随 |
| 全量切读后观察期内 | 网关整体切回旧服务（旧服务保持只读/可服务状态直到过观察期） | 旧表/旧 Redis 未删；配置未清理 |
| 旧服务停止后 | 重新拉起旧服务镜像 + 恢复旧表备份（保留 ≥ 30 天） | 仅在删除旧表/清理部署物前可回滚，之后风险极高 |

## 7. 验收清单

- [ ] 新组件控制面、数据面各 ≥2 实例或进程守护已部署，状态接口 `ready=true` 且版本收敛。
- [ ] 导入脚本执行无未处理 issues；新旧词条数量/语言覆盖一致（允许按策略跳过项）。
- [ ] 旧标记兼容方言在 CN/US/GB（或对应 BCP 47）下验证通过，未知 `${...}` 不误伤。
- [ ] 网关路由全部切换，观察期无 P1/P2 故障。
- [ ] 旧服务、旧表写入、旧 Redis 刷新、旧明文凭据全部处理完毕。
- [ ] 运维手册 `docs/runbook.md` 已交付值班同学；监控告警已配置并演练过一次发布、回滚、应急总闸。
