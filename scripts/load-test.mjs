#!/usr/bin/env node
// 数据面转换吞吐/P99 压测脚本（无第三方依赖，Node 18+ 使用内置 fetch）
// 用法：node load-test.mjs [url] [concurrency] [durationSec]
// 默认：http://127.0.0.1:18080/inner/v1/transform 16 并发 5 秒

const url = process.argv[2] || 'http://127.0.0.1:18080/inner/v1/transform'
const internalToken = process.env.I18N_INTERNAL_TOKEN || process.env.INTERNAL_TOKEN || ''
const concurrency = Number(process.argv[3] || 16)
const durationSec = Number(process.argv[4] || 5)
const body = JSON.stringify({
  data: {
    status: 'PAID',
    summary: '$i18n{order.items.summary; n=3}',
    createdAt: '2026-12-22T09:30:00+08:00',
    buttons: ['$i18n{order.action.cancel}', '$i18n{order.action.detail}']
  }
})

const latencies = []
let changed = 0
let errors = 0
let stopAt = 0

async function worker() {
  while (Date.now() < stopAt) {
    const start = performance.now()
    try {
      const res = await fetch(url, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'X-I18n-Route': '/api/order/detail',
          'X-I18n-Resp-Content-Type': 'application/json',
          'Accept-Language': 'en-US',
          ...(internalToken ? { 'X-Internal-Token': internalToken } : {})
        },
        body
      })
      await res.arrayBuffer()
      latencies.push(performance.now() - start)
      if (res.headers.get('X-I18n-Changed') === 'true') changed++
      if (!res.ok) errors++
    } catch (e) {
      errors++
      latencies.push(performance.now() - start)
    }
  }
}

function percentile(sorted, p) {
  if (!sorted.length) return 0
  const idx = Math.min(sorted.length - 1, Math.floor(sorted.length * p))
  return Number(sorted[idx].toFixed(2))
}

const startAll = Date.now()
stopAt = startAll + durationSec * 1000
await Promise.all(Array.from({ length: concurrency }, () => worker()))
const elapsed = (Date.now() - startAll) / 1000
const sorted = latencies.slice().sort((a, b) => a - b)
const result = {
  url,
  concurrency,
  durationSec: elapsed.toFixed(2),
  totalRequests: latencies.length,
  rps: Number((latencies.length / elapsed).toFixed(1)),
  changedRate: latencies.length ? Number((changed / latencies.length).toFixed(4)) : 0,
  errors,
  p50Ms: percentile(sorted, 0.5),
  p95Ms: percentile(sorted, 0.95),
  p99Ms: percentile(sorted, 0.99),
  maxMs: Number((sorted[sorted.length - 1] || 0).toFixed(2))
}
console.log(JSON.stringify(result, null, 2))
