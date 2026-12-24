# AR-9 性能与压缩响应评估

> 对应评审项 AR-9：压缩响应处理、网关压缩顺序指引、轻量 JSON 重写/本地 SDK 评估、吞吐与 P99 基线。

## 1. 压缩响应处理（已完成）

### 1.1 支持范围

| 位置 | 行为 |
|---|---|
| 代理 `ProxyController` | 转发上游时剔除 `Accept-Encoding`，优先拿到未压缩响应；若上游仍返回 `gzip`/`x-gzip`/`deflate`，在 `max-response-bytes` 上限内解压后进入转换管线，转换成功返回 identity 字节并移除 `Content-Encoding`/`Content-Length` 旧值，重算 `Content-Length` |
| SCG 薄钩子 `I18nGatewayHookFilter` | 响应为 `gzip`/`x-gzip`/`deflate` 时在 `max-body-bytes` 上限内有界解压后调用 `/inner/v1/transform`；成功改写后移除 `Content-Encoding` 并重算长度；失败/超限/解压异常回退为原始压缩字节与原始响应头 |
| 公共工具 | `wrench-i18n-api` 的 `HttpCompressionSupport`：编码分类、gzip/deflate（含裸 deflate 回退）有界解压；解压后字节超过上限返回 `null`，调用方原样透传 |
| 不支持 | `br`、`zstd`、多编码组合（`gzip, br`）等直接透传，不尝试转换；`/inner/v1/transform` 核心协议仍只接受 identity 请求体，解压属于接入侧职责 |

安全边界：解压上限复用 `body.max-bytes` / `proxy.max-response-bytes`，防止压缩炸弹放大；解压失败或超限不会返回错误响应，始终回退上游原始响应。

### 1.2 网关压缩顺序指引

1. **推荐**：让 Spring Boot 的响应压缩保持在 WebFilter/服务器层（`server.compression.enabled=true`），SCG 薄钩子 `I18nGatewayHookFilter` 的 order 为 `-100`，早于 `NettyWriteResponseFilter(-1)`，会在压缩之前拿到未压缩响应并改写；改写后的 body 由外层压缩按客户端 `Accept-Encoding` 重新压缩，不会二次压缩上游内容。
2. **不要**在钩子之前（order 大于 `-100` 的 gateway filter，或上游链路）先把响应压缩再交给钩子；若必须保留上游压缩，钩子已支持 gzip/deflate 解压，但会比 identity 多一次解压开销，且不支持 `br`/`zstd`。
3. 可在路由上去掉上游压缩请求头，减少一次解压：
   ```yaml
   spring:
     cloud:
       gateway:
         routes:
           - id: order-upstream
             uri: http://order-service:8080
             predicates:
               - Path=/api/order/**
             filters:
               - RemoveRequestHeader=Accept-Encoding
   ```
4. 代理模式：代理已默认剔除 `Accept-Encoding`；如上游仍强制压缩，支持 gzip/deflate 兜底。

## 2. 轻量 JSON 重写 / 本地 SDK 评估

### 2.1 现状

- `BodyCodecPort` 已是 **Jackson 流式 token 级改写**（`JsonParser` + `JsonGenerator`），不是树模型解析：只替换命中的字符串值，数字字面量、`null`、字段顺序原样保留，内存分配与 payload 大小线性相关。
- 快速路径：准入先检查类型/大小/编码/规则；`MarkerScanFilter` 在无 `$i18n{` 且规则无字段级映射/格式化时直接 `MISS`，不进入 JSON 解析。
- 开发机相对基线（16 并发、约 220B 响应、3 标记 + 1 映射 + 1 日期格式化，压测客户端与服务端共享 CPU）：约 328 req/s，P50 33ms，P95 152ms，P99 269ms（见 `docs/load-baseline.md`）。

### 2.2 候选方案对比

| 方案 | 思路 | 收益 | 成本/风险 | 结论 |
|---|---|---|---|---|
| 保持 Jackson token 级重写 | 现有实现 | 足够支撑试点；保真度好 | 需做完整 JSON 序列化再输出 | **当前采用** |
| 标记专用字节级原位替换 | 仅处理 marker-only 的字符串字段，直接在原始字节上替换并重算长度 | 可省一次 Jackson 写出；小包场景预计降低部分 CPU | 需处理转义、UTF-8 长度变化、嵌套路径、映射/格式化分支；容易出正确性问题 | 暂不实现；仅当生产压测证明 JSON 序列化为瓶颈时再评估原型 |
| 本地 SDK / 进程内嵌 | 业务应用或网关内嵌 JRE 版转换库，免去 HTTP 调用 | 去掉一次本机/内网 HTTP 往返，预计微秒级节省 | 只适合 Java；多语言业务需多套 SDK；快照同步、缓存、指标、应急逻辑要复制；与“无语言绑定”目标冲突 | 不采用；网关闭环 HTTP 常为 1–5ms，远小于 30–50ms 预算时无必要 |
| 其它语言轻量 SDK | 仅实现协议客户端（`/inner/v1/transform`） | 接入方便，不改变架构 | 非性能方案 | 归入 PM-8 后续 |

### 2.3 建议

- 现阶段保留 sidecar + Jackson 流式改写；
- 以生产压测结果作为是否做字节级重写的触发条件：单实例 CPU 持续 > 60% 或转换 P99 超过接入预算（钩子 30–50ms）时，再针对 marker-only 小包做原型与基准对比；
- 优先调优顺序：并发/线程配置、JVM 堆与 GC、网关超时预算、减少大响应误入转换（`body.max-bytes`），最后才考虑替换 JSON 处理实现。

## 3. 生产规格压测流程

本地开发机基线仅用于回归对比，**不代表生产容量**。上线前在目标环境执行：

1. 压测机与被压服务分离（独立主机/容器，避免共享 CPU），使用 k6 或 JMeter；固定数据目录与快照版本，关闭无关日志 debug。
2. 至少覆盖三条链路与两种编码：
   - `POST /inner/v1/transform` 直连数据面（identity 与 gzip 请求均测，gzip 在压测端解码）；
   - 代理模式：压测机 → 数据面代理 → 演示/测试上游；
   - SCG 钩子模式：压测机 → 网关（含钩子）→ 上游；分别测上游 identity 与 gzip 响应。
3. 阶梯并发：10 / 50 / 100 / 200 并发，每档 2–5 分钟，预热 30 秒；记录吞吐、P50/P95/P99/Max、错误率、转换命中率、CPU、内存、GC 停顿、`/actuator/prometheus` 中 `wrench_i18n_transform_*` 与 `wrench_i18n_snapshot_*`。
4. 验收参考：0 业务错误；钩子链路 P99 在网关超时预算内；数据面 CPU 与 GC 稳定；发布/回滚/应急开启后版本收敛 ≤ 轮询周期。
5. 结果按 `docs/load-baseline.md` 的 JSON 结构存档到团队压测记录，作为容量规划与扩容依据。

> 说明：当前仓库已完成本地基线、压测脚本与流程；生产/目标规格环境的实测数据需在对应环境执行后填入团队压测记录。
