# wrench-i18n

`wrench-i18n` 是一套面向 Spring Cloud Gateway 与传统 Servlet 应用的国际化接入组件。配置、审校、发布和快照分发由独立控制台 [`wrench-i18n-console`](https://github.com/TuanPen/wrench-i18n-console) 负责，数据面进程只拉取快照并完成运行时转换，不连接数据库、Redis 或对象存储。

## 界面预览

下图来自配套控制台与演示工程，数据对应初始化脚本中的 `order`、`order_error`、`home`、`home_error` 命名空间。

| 管理控制台 · 运行概览 | 词条与译文 |
|---|---|
| ![管理控制台 · 运行概览](docs/images/console-overview.png) | ![词条与译文](docs/images/console-keys.png) |
| **转换模拟器** | **发布与回滚** |
| ![转换模拟器](docs/images/console-simulator.png) | ![发布与回滚](docs/images/console-releases.png) |
| **转换规则** | **命名空间** |
| ![转换规则](docs/images/console-rules.png) | ![命名空间](docs/images/console-namespaces.png) |
| **语言注册** | **接口展示页 · 订单详情翻译效果** |
| ![语言注册](docs/images/console-locales.png) | ![接口展示页 · 订单详情翻译效果](docs/images/demo-api.png) |

## 模块

| 模块 | 说明 |
|---|---|
| `wrench-i18n-types` | 通用响应 `Response`、响应码 `ResponseCode` 与异常 `AppException` |
| `wrench-i18n-protocol` | 数据面协议常量、内部 DTO、标记构造器 `I18nMarker`、压缩工具 `HttpCompressionSupport` |
| `wrench-i18n-core` | 共享内核：语言标签、ICU 模板解析与渲染、占位符签名、复数和分片规则、规则与快照模型 |
| `wrench-i18n-runtime` | 数据面运行时：快照同步与缓存、转换管线、规则判定、语言协商、内部接口、代理与定时任务 |
| `wrench-i18n-sidecar-app` | 数据面可执行启动模块，默认监听 `18080` |
| `wrench-i18n-gateway-hook` | Spring Cloud Gateway 薄钩子，负责在网关响应写出前调用数据面并回写结果 |

依赖关系：`sidecar-app → runtime → core / protocol / types`；`gateway-hook → protocol`（`spring-cloud-starter-gateway` 由宿主网关提供）。控制台只依赖 `types / protocol / core`，`runtime` 仅在控制台 E2E 测试中以 test scope 引入。

## 工作方式

```text
Client ──▶ 业务网关（gateway-hook 或代理模式）
              │  转发请求并获取上游响应
              ▼
         数据面 sidecar :18080
              │  POST /inner/v1/transform
              │  按快照执行：语言协商 → 规则判定 → 准入 → 标记扫描
              │  → 译文渲染 / 字段映射 / 格式化 → 响应头改写
              ▼
         返回新 body 与 X-I18n-Delta，由接入侧回写给客户端
```

控制面把发布产物写入本地目录或 S3（MinIO）兼容存储，数据面通过控制台的 `/inner/v1/distribution/**` 接口拉取 pointer、manifest 与分片。数据面默认每 10 秒（带 0–3 秒随机抖动）轮询一次指针，发现新版本后更新本地缓存。

运行时支持：

- `$i18n{namespace.module.name}` 与带参数的 `$i18n{key; name=value}` 标记，`$$i18n{` 转义为字面量；
- `PLAIN` 纯文本与 `ICU` 模板（文本、数字、日期时间、复数、序数、枚举选择与嵌套）；
- 规则匹配后的命名空间翻译、字段映射（状态枚举等精确映射）和字段格式化；
- 语言协商：显式参数 > 用户偏好 > cookie > `Accept-Language` > 路由默认语言 > 全局默认语言；
- 无快照降级：清洗原始标记为可读 key，避免 `$i18n{...}` 暴露给前端；应急总闸开启时统一按应急语言渲染。

## 构建与测试

环境要求：JDK 17、Maven 3.9+。

```bash
mvn -B clean verify
```

打包数据面：

```bash
mvn -B -DskipTests package
java -jar wrench-i18n-sidecar-app/target/wrench-i18n-sidecar-app-1.0.0-SNAPSHOT.jar
```

构建镜像：

```bash
docker build --build-arg APP_MODULE=wrench-i18n-sidecar-app -t wrench-i18n-sidecar:1.0.0 .
```

## 快速启动

1. 启动控制台（见 [`wrench-i18n-console`](https://github.com/TuanPen/wrench-i18n-console) 的 README），初始化数据库并完成一次发布。控制台默认提供 `default` 作用域的演示数据。
2. 启动数据面，令牌需与控制台 `I18N_INTERNAL_TOKEN` 一致：

```bash
export I18N_INTERNAL_TOKEN=smoke-token
java -jar wrench-i18n-sidecar-app/target/wrench-i18n-sidecar-app-1.0.0-SNAPSHOT.jar \
  --wrench.i18n.sidecar.instance-id=local \
  --wrench.i18n.sidecar.distribution.base-url=http://127.0.0.1:8080
```

3. 查询数据面状态：

```bash
curl -s http://127.0.0.1:18080/inner/v1/status -H "X-Internal-Token: smoke-token"
```

数据面默认只监听 `127.0.0.1`。远程部署时把 `server.address` 改为 `0.0.0.0`，同时配置 `internal-token` 并限制网络访问；`prod` / `production` profile 下未配置令牌会直接拒绝启动。

## 数据面配置

配置文件位于 `wrench-i18n-sidecar-app/src/main/resources/application.yml`，前缀 `wrench.i18n.sidecar`：

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `server.port` | `18080` | 数据面端口 |
| `server.address` | `127.0.0.1` | 监听地址，远程部署改为 `0.0.0.0` |
| `instance-id` | `${HOSTNAME:local}:18080` | 实例标识 |
| `data-dir` | `./data/i18n` | 快照缓存目录 |
| `internal-token` | `${I18N_INTERNAL_TOKEN:}` | 内部接口令牌，空表示不鉴权 |
| `release-scope` | `${I18N_RELEASE_SCOPE:default}` | 绑定的发布作用域 |
| `distribution.base-url` | `http://127.0.0.1:8080` | 控制台地址 |
| `distribution.connect-timeout-ms` / `read-timeout-ms` | `200` / `3000` | 拉取快照超时 |
| `distribution.max-concurrency` | `4` | 拉取并发上限 |
| `poll.enabled` / `interval-ms` / `jitter-ms` | `true` / `10000` / `3000` | 指针轮询 |
| `body.max-bytes` | `262144` | 可转换响应体上限 |
| `body.marker-prefixes` | `["$i18n{"]` | 标记前缀 |
| `index.memory-budget-mb` | `512` | 索引内存预算 |
| `index.retention-versions` | `5` | 本地保留的版本数 |
| `transform.default-locale` | `zh-CN` | 全局默认语言 |
| `transform.emergency-locale` | `en-US` | 应急总闸语言 |
| `transform.job-timeout-ms` | `30` | 单次转换超时 |
| `transform.worker-threads` | `0` | 转换线程数，`0` 表示 CPU × 2 |
| `missing-report.enabled` / `interval-ms` | `true` / `15000` | 缺失词条批量上报 |
| `proxy.enabled` | `true` | 是否启用 `/**` 翻译代理 |
| `proxy.connect-timeout-ms` / `read-timeout-ms` | `1000` / `5000` | 代理上游超时 |
| `proxy.max-request-bytes` | `1048576` | 代理请求体上限 |
| `proxy.routes` | `[]` | 代理路由，每项包含 `id`、`match-prefix`、`upstream`、`default-locale` |

## 接口与协议

数据面（配置了 `internal-token` 时需携带 `X-Internal-Token`）：

| 路径 | 说明 |
|---|---|
| `POST /inner/v1/transform` | 原始响应字节在 body，元数据放在 `X-I18n-*` 请求头；返回改写后的 body 与 `X-I18n-Delta` |
| `POST /inner/v1/simulate` | 转换模拟，返回判定结果、命中规则、缺失词条、映射与格式化命中数等 |
| `GET/POST /inner/v1/locale/resolve` | 语言协商，支持 `locale`、`lang`、`X-I18n-Locale` 等参数 |
| `GET /inner/v1/status` | 当前快照版本、词条数、语言数等状态 |
| `/**` | 启用代理时按 `proxy.routes` 前缀转发到上游，回程走同一转换管线 |
| `/actuator/**` | `health`、`info`、`metrics`、`prometheus` |

控制台提供给数据面拉取的接口（位于控制台进程）：

| 路径 | 说明 |
|---|---|
| `GET /inner/v1/distribution/pointer` | 当前生效版本指针 |
| `GET /inner/v1/distribution/manifests/{version}` | 版本清单 |
| `GET /inner/v1/distribution/blobs/{sha256}` | 内容寻址分片 |
| `POST /inner/v1/distribution/missing-keys` | 数据面批量上报缺失词条 |

转换响应头约定：

- 命中改写时设置 `Content-Language`、`X-I18n-Applied`（生效版本）、`X-I18n-Status`（`hit` / `miss` / `skip` / `degraded`），添加 `Vary: Accept-Language, X-Locale`，并移除 `ETag`、`Content-MD5`；
- 请求头 `X-I18n: off`（或 `false`、`0`）可让接入侧跳过转换；
- 响应已带 `X-I18n-Applied` 时不会再次转换，避免代理与钩子重复处理。

## Spring Cloud Gateway 钩子

在网关工程引入：

```xml
<dependency>
    <groupId>vip.changpeng</groupId>
    <artifactId>wrench-i18n-gateway-hook</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

配置前缀 `wrench.i18n.hook`：

| 配置项 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否启用自动装配 |
| `sidecar-url` | `http://127.0.0.1:18080` | 数据面地址 |
| `internal-token` | 空 | 数据面内部接口令牌 |
| `connect-timeout-ms` | `50` | 连接超时 |
| `read-timeout-ms` | `30` | 单次调用总超时 |
| `max-body-bytes` | `262144` | 可缓冲响应体上限 |
| `route-patterns` | `[]` | 允许处理的路由 Ant 模式，空表示全部路由 |
| `marker-required` | `false` | 是否仅当响应体含 `$i18n{` 时才调用数据面 |
| `route-default-locale` | 空 | 路由默认语言，也可由请求头 `X-I18n-Route-Locale` 指定 |
| `circuit-breaker-threshold` / `open-ms` | `5` / `5000` | 连续失败熔断阈值与打开时长 |

钩子以 `order = -100` 包装响应：

- 只处理路由白名单内、`application/json` / `text/plain`、未带 `X-I18n-Applied`、长度不超过上限的响应；
- 支持 `gzip` / `deflate` 压缩响应的有界解压后转换，解压失败或超限原样透传；
- 使用有界缓冲，流式或超限响应直接透传；
- 数据面超时、失败或熔断时直接返回上游原始响应，不改变状态码。

完整示例见 [`wrench-i18n-scg-demo`](https://github.com/TuanPen/wrench-i18n-scg-demo)。

## 多实例分发

数据面不直接读写对象存储，只通过控制台拉取分发产物，因此多实例部署时只需保证控制台侧分发存储一致：

- 控制台默认使用 `s3`（MinIO / 本地 S3 兼容服务），桶不存在时会自动创建；
- 单实例或共享目录场景可在控制台设置 `I18N_DISTRIBUTION_TYPE=local`；
- 多个数据面实例绑定同一 `I18N_RELEASE_SCOPE`，各自维护本地缓存并轮询指针。

## 相关仓库

- [`wrench-i18n-console`](https://github.com/TuanPen/wrench-i18n-console)：管理控制台、国际化控制面、Flyway 迁移与分发服务
- [`wrench-i18n-scg-demo`](https://github.com/TuanPen/wrench-i18n-scg-demo)：Spring Cloud Gateway 薄钩子与两个案例页面

## 许可证

本项目采用 [MIT License](LICENSE) 开源。
