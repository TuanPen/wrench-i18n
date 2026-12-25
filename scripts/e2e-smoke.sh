#!/usr/bin/env bash
# 主链路冒烟前提：控制台(8080/DB/Redis)、数据面(18080, proxy.enabled=false)、演示网关(18082)、演示上游(19090) 已启动，
# 且已配置 demo 的 order 命名空间数据并发布（见 wrench-i18n-scg-demo/README.md）。
# 可选环境变量：CONSOLE_URL、SIDECAR_URL、GATEWAY_URL、WEB_URL、ADMIN_USER、ADMIN_PASS、ADMIN_TOKEN
set -euo pipefail

CONSOLE_URL="${CONSOLE_URL:-http://127.0.0.1:8080}"
SIDECAR_URL="${SIDECAR_URL:-http://127.0.0.1:18080}"
GATEWAY_URL="${GATEWAY_URL:-http://127.0.0.1:18082}"
WEB_URL="${WEB_URL:-http://127.0.0.1:5173}"
ADMIN_USER="${ADMIN_USER:-admin}"
ADMIN_PASS="${ADMIN_PASS:-admin123}"
PASS=0
FAIL=0

check() {
  local name="$1"; shift
  if "$@" >/dev/null 2>&1; then
    echo "PASS  $name"
    PASS=$((PASS + 1))
  else
    echo "FAIL  $name"
    FAIL=$((FAIL + 1))
  fi
}

contains() {
  local text="$1" needle="$2"
  [[ "$text" == *"$needle"* ]]
}

echo "== 1. 健康检查 =="
check "控制台 /actuator/health" bash -c "curl -fsS -m 3 '$CONSOLE_URL/actuator/health' | grep -q '\"status\":\"UP\"'"
check "数据面 /actuator/health" bash -c "curl -fsS -m 3 '$SIDECAR_URL/actuator/health' | grep -q '\"status\":\"UP\"'"
check "数据面 /inner/v1/status ready" bash -c "curl -fsS -m 3 -H 'X-Internal-Token: ${I18N_INTERNAL_TOKEN:-}' '$SIDECAR_URL/inner/v1/status' | grep -q '\"ready\":true'"
if curl -fsS -m 3 "$WEB_URL" >/dev/null 2>&1; then
  echo "PASS  前端页面可访问 ($WEB_URL)"
  PASS=$((PASS + 1))
fi

echo "== 2. 登录与模拟器 =="
if [[ -z "${ADMIN_TOKEN:-}" ]]; then
  LOGIN=$(curl -fsS -m 5 -X POST "$CONSOLE_URL/login" -H "Content-Type: application/json" \
    -d "{\"username\":\"$ADMIN_USER\",\"password\":\"$ADMIN_PASS\"}")
  ADMIN_TOKEN=$(echo "$LOGIN" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
fi
if [[ -n "${ADMIN_TOKEN:-}" ]]; then
  echo "PASS  管理员登录"
  PASS=$((PASS + 1))
else
  echo "FAIL  管理员登录"
  FAIL=$((FAIL + 1))
fi

SIM=$(curl -fsS -m 15 -X POST "$CONSOLE_URL/api/v1/admin/simulate" \
  -H "Authorization: Bearer $ADMIN_TOKEN" -H "Content-Type: application/json" \
  -d '{"route":"/api/order/detail","contentType":"application/json","acceptLanguage":"en-US","body":"{\"data\":{\"status\":\"PAID\",\"summary\":\"$i18n{order.items.summary; n=3}\",\"createdAt\":\"2026-12-22T09:30:00+08:00\"}}"}' || true)
check "模拟器返回 hit" bash -c "grep -q '\"verdict\":\"hit\"' <<< '$SIM'"
check "模拟器命中映射与格式化" bash -c "grep -q '\"mappingHits\":1' <<< '$SIM' && grep -q '\"formatHits\":1' <<< '$SIM'"
check "模拟器返回英文结果" bash -c "grep -q '3 items' <<< '$SIM' && grep -q 'Dec 22, 2026' <<< '$SIM'"

echo "== 3. 网关 -> 上游 -> 数据面转换 =="
EN=$(curl -fsS -m 5 "$GATEWAY_URL/api/order/detail" -H "Accept-Language: en-US" || true)
ZH=$(curl -fsS -m 5 "$GATEWAY_URL/api/order/detail" -H "Accept-Language: zh-CN" || true)
PLAIN=$(curl -fsS -m 5 "$GATEWAY_URL/api/order/plain" -H "Accept-Language: en-US" || true)
check "英文响应翻译" bash -c "grep -q '\"status\":\"Paid\"' <<< '$EN' && grep -q '\"summary\":\"3 items\"' <<< '$EN'"
check "英文响应无原始标记" bash -c "! grep -q '\\\$i18n{' <<< '$EN'"
check "中文响应翻译" bash -c "grep -q '已支付' <<< '$ZH' && grep -q '共 3 件商品' <<< '$ZH'"
check "无标记响应原样透传" bash -c "grep -q '\"count\":12' <<< '$PLAIN'"
GZIP_BODY=$(curl -fsS -m 5 "$GATEWAY_URL/api/order/gzip" -H "Accept-Language: en-US" || true)
GZIP_HEAD=$(curl -sS -m 5 -D - -o /dev/null "$GATEWAY_URL/api/order/gzip" -H "Accept-Language: en-US" || true)
check "gzip 响应翻译且输出未压缩" bash -c "grep -q '\"summary\":\"3 items\"' <<< '$GZIP_BODY' && ! grep -qi 'Content-Encoding: gzip' <<< '$GZIP_HEAD'"

echo "== 4. 管理接口越权保护 =="
NO_AUTH_CODE=$(curl -sS -m 5 "$CONSOLE_URL/api/v1/admin/pointer" || true)
check "未登录访问管理接口被拒绝" bash -c "grep -q '\"code\":401' <<< '$NO_AUTH_CODE'"

echo
echo "结果：PASS=$PASS FAIL=$FAIL"
if [[ "$FAIL" -gt 0 ]]; then
  exit 1
fi
