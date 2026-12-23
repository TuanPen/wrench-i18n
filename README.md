# wrench-i18n

扳手项目（Wrench）可复用的多语言组件：**控制面在线热配置 + 数据面运行时转换（代理接入或标准 transform 接口）**，DDD 六边形架构。

- 包名：`vip.changpeng.myi18n`
- JDK 17 · Spring Boot 3.2.12 · Maven 多模块
- 当前进度：**M0 骨架与契约完成**（`mvn test` 通过）；M1 控制面 / M2 数据面 / M3 代理接入进行中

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
# 1) 编译并运行单测（当前 25 个用例：LocaleTagVO 5 个 + MessageTemplateVO 20 个）
mvn test

# 2) 打包两个启动壳
mvn -DskipTests package

# 3) 本地依赖（MySQL 8；MinIO 仅 distribution.type=s3 时需要）
cd docs/dev-ops && docker compose up -d mysql

# 4) 启动控制面（M1 起需要数据源，当前仅骨架）
java -jar wrench-i18n-control-app/target/wrench-i18n-control-app-1.0.0-SNAPSHOT.jar

# 5) 启动数据面（默认 127.0.0.1:18080，远程模式改 server.address=0.0.0.0）
java -jar wrench-i18n-sidecar-app/target/wrench-i18n-sidecar-app-1.0.0-SNAPSHOT.jar
```

## 数据面端口与路径

| 路径 | 用途 |
|---|---|
| `/inner/v1/transform` | 标准转换接口（原始 body + `X-I18n-*` 元数据头；响应 `X-I18n-Changed/Verdict/Version/Delta`） |
| `/inner/v1/locale/resolve` | 语言协商（可选，入口提前判定） |
| `/inner/v1/status` | 版本、应急标志、缓存状态 |
| `/api/**`（按 `proxy.routes` 配置） | 代理入口：转发上游 → 回程转换 → 返回 |

## 文档

- [设计说明（B 方案 · DDD）](docs/design.md)
- [数据库表结构](docs/sql/schema.sql)
- [本地依赖 compose（MySQL + MinIO）](docs/dev-ops/docker-compose.yml)
