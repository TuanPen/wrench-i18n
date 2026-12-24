# 数据面转换压测基线（本地开发机）

> 日期：2026-12-24　环境：Windows 11 开发机（JDK 17，单实例 sidecar，本地回环）
> 场景：`POST /inner/v1/transform`，路由 `/api/order/detail`，响应体约 220B，含 3 个 `$i18n{}` 标记 + 1 个映射 + 1 个日期格式化；`Accept-Language: en-US`
> 命令：`node scripts/load-test.mjs http://127.0.0.1:18080/inner/v1/transform 16 5`

## 结果

| 指标 | 数值 |
|---|---|
| 并发 | 16 |
| 时长 | 5.07s |
| 总请求数 | 1662 |
| 吞吐 | **328 req/s** |
| 错误数 | 0 |
| 命中率（X-I18n-Changed=true） | 100% |
| P50 | 33.4 ms |
| P95 | 152.2 ms |
| P99 | 269.0 ms |
| Max | 339.1 ms |

原始输出：

```json
{
  "url": "http://127.0.0.1:18080/inner/v1/transform",
  "concurrency": 16,
  "durationSec": "5.07",
  "totalRequests": 1662,
  "rps": 328,
  "changedRate": 1,
  "errors": 0,
  "p50Ms": 33.36,
  "p95Ms": 152.22,
  "p99Ms": 269.03,
  "maxMs": 339.09
}
```

## 说明

- 该数据仅作为**开发机相对基线**，用于回归对比（改动转换管线后重跑，抖动超过 20% 需排查）；不代表生产容量，生产上线前应在目标规格容器中复测。
- 当前压测为单机同进程 JDK HttpClient（fetch）压回环，压测客户端与服务端共享 CPU，P99 偏高属预期；生产建议使用独立压测机（k6/JMeter）并区分网关代理与 SCG 钩子两种接入串联开销。
- 回归命令：启动控制台/数据面/演示网关与上游并发布演示数据后执行：
  - 冒烟：`bash scripts/e2e-smoke.sh`（13 项检查）
  - 压测：`node scripts/load-test.mjs`
