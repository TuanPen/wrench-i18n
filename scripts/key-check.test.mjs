import test from 'node:test'
import assert from 'node:assert/strict'
import { extractMarkers, validateMarkers, normalizeKeys, extractPlaceholders } from './key-check.mjs'

const keys = normalizeKeys([
  { namespace: 'order', module: 'items', name: 'summary', translations: [
    { locale: 'zh-CN', value: '共 {n, plural, other {# 件商品}}' },
    { locale: 'en-US', value: '{n, plural, one {# item} other {# items}}' }] },
  { namespace: 'order', module: 'action', name: 'cancel', translations: [
    { locale: 'zh-CN', value: '取消订单' }, { locale: 'en-US', value: 'Cancel order' }] },
  { namespace: 'order', module: 'legacy', name: 'old', lifecycle: 'DEPRECATED', translations: [] }
])

test('extracts markers and ignores escaped $$i18n', () => {
  const markers = extractMarkers('a $i18n{order.action.cancel} $$i18n{order.action.cancel} "x $i18n{order.items.summary; n=3}"')
  assert.equal(markers.length, 2)
  assert.equal(markers[0].key, 'order.action.cancel')
  assert.deepEqual([...markers[1].args], ['n'])
})

test('accepts valid keys and placeholder args', () => {
  const markers = extractMarkers('$i18n{order.items.summary; n=2} $i18n{order.action.cancel}')
  assert.deepEqual(validateMarkers(markers, keys), [])
})

test('rejects missing key, deprecated key and placeholder mismatch', () => {
  const markers = extractMarkers([
    '$i18n{order.action.missing}',
    '$i18n{order.legacy.old}',
    '$i18n{order.items.summary}',
    '$i18n{order.items.summary; n=2, extra=1}',
    '$i18n{order.action.cancel; n=1}'
  ].join('\n'))
  const errors = validateMarkers(markers, keys)
  assert.equal(errors.length, 5)
  assert.match(errors[0].message, /词条不存在/)
  assert.match(errors[1].message, /DEPRECATED/)
  assert.match(errors[2].message, /缺少参数: n/)
  assert.match(errors[3].message, /多余参数: extra/)
  assert.match(errors[4].message, /多余参数: n/)
})

test('placeholder extraction ignores escaped braces and handles ICU kinds', () => {
  assert.deepEqual([...extractPlaceholders('\\{escaped\\} {count, number} {name}')].sort(), ['count', 'name'])
})
