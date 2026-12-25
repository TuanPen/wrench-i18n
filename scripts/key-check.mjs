#!/usr/bin/env node
// 使用侧 key 静态校验：扫描源码中的 $i18n{key; args} 标记，对照导出的词条 JSON 检查 key 是否存在、占位符参数是否一致。
// 用法：node scripts/key-check.mjs --src ./src,./web/src --keys i18n-keys.json [--locales zh-CN,en-US] [--ext .java,.ts,.vue]
// 导出词条：GET /api/v1/admin/keys/export?format=json（带登录令牌）保存为 JSON 文件。
import fs from 'node:fs'
import path from 'node:path'
import { pathToFileURL } from 'node:url'

const DEFAULT_EXT = ['.java', '.kt', '.kts', '.ts', '.tsx', '.js', '.jsx', '.vue', '.json', '.xml', '.properties', '.yml', '.yaml']
const SKIP_DIRS = new Set(['node_modules', 'target', 'dist', 'build', '.git', '.idea', 'out'])

export function parseArgs(argv) {
  const args = {}
  for (let i = 0; i < argv.length; i++) {
    const item = argv[i]
    if (item === '--help' || item === '-h') { args.help = true; continue }
    if (!item.startsWith('--')) continue
    const key = item.slice(2)
    const value = argv[i + 1] && !argv[i + 1].startsWith('--') ? argv[++i] : 'true'
    args[key] = value
  }
  return args
}

export function normalizeKeys(raw) {
  const list = Array.isArray(raw) ? raw : (raw && Array.isArray(raw.keys) ? raw.keys : [])
  const map = new Map()
  for (const item of list) {
    if (!item || typeof item !== 'object') continue
    const fullKey = item.fullKey || [item.namespace, item.module, item.name].filter(Boolean).join('.')
    if (!fullKey) continue
    const translations = Array.isArray(item.translations) ? item.translations : []
    const placeholders = new Set()
    for (const t of translations) {
      if (!t || typeof t.value !== 'string') continue
      for (const name of extractPlaceholders(t.value)) placeholders.add(name)
    }
    map.set(fullKey, { fullKey, lifecycle: item.lifecycle || 'ACTIVE', translations, placeholders })
  }
  return map
}

export function extractPlaceholders(template) {
  const names = new Set()
  if (typeof template !== 'string') return names
  const regex = /(?<!\\)\{\s*([A-Za-z_][A-Za-z0-9_]*)\s*(?:[,}])/g
  let m
  while ((m = regex.exec(template)) !== null) names.add(m[1])
  return names
}

function splitArgs(text) {
  const items = []
  let current = ''
  let inQuote = false
  let escape = false
  for (const ch of text) {
    if (escape) { current += ch; escape = false; continue }
    if (inQuote && ch === '\\') { escape = true; continue }
    if (ch === '"') { inQuote = !inQuote; current += ch; continue }
    if (ch === ',' && !inQuote) { items.push(current); current = ''; continue }
    current += ch
  }
  items.push(current)
  return items
}

export function parseMarkerContent(content) {
  const semi = content.indexOf(';')
  const keyPart = (semi >= 0 ? content.slice(0, semi) : content).trim()
  const args = new Set()
  if (semi >= 0) {
    const argText = content.slice(semi + 1).trim()
    if (argText) {
      for (const raw of splitArgs(argText)) {
        const part = raw.trim()
        if (!part) continue
        const eq = part.indexOf('=')
        if (eq <= 0) return { error: '参数缺少 name=value' }
        args.add(part.slice(0, eq).trim())
      }
    }
  }
  return { key: keyPart, args }
}

export function extractMarkers(source) {
  const markers = []
  const regex = /\$i18n\{([^{}\n]{1,512})\}/g
  let m
  while ((m = regex.exec(source)) !== null) {
    if (m.index > 0 && source[m.index - 1] === '$') continue
    const line = source.slice(0, m.index).split('\n').length
    const parsed = parseMarkerContent(m[1])
    markers.push({ raw: m[0], line, ...parsed })
  }
  return markers
}

export function validateMarkers(markers, keysByKey) {
  const errors = []
  const keyPattern = /^[a-z][a-z0-9_]{0,47}(\.[a-z][a-z0-9_]{0,47}){2}$/
  for (const marker of markers) {
    if (marker.error) {
      errors.push({ line: marker.line, key: marker.key || marker.raw, message: marker.error })
      continue
    }
    if (!keyPattern.test(marker.key)) {
      errors.push({ line: marker.line, key: marker.key, message: 'key 格式应为 namespace.module.name（小写字母开头）' })
      continue
    }
    const entry = keysByKey.get(marker.key)
    if (!entry) {
      errors.push({ line: marker.line, key: marker.key, message: '词条不存在（未在导出 JSON 中）' })
      continue
    }
    if (entry.lifecycle && entry.lifecycle !== 'ACTIVE') {
      errors.push({ line: marker.line, key: marker.key, message: `词条状态为 ${entry.lifecycle}，不可再使用` })
      continue
    }
    const expected = entry.placeholders
    const actual = marker.args || new Set()
    const missing = [...expected].filter(name => !actual.has(name))
    const extra = [...actual].filter(name => !expected.has(name))
    if (missing.length || extra.length) {
      const parts = []
      if (missing.length) parts.push('缺少参数: ' + missing.join(','))
      if (extra.length) parts.push('多余参数: ' + extra.join(','))
      errors.push({ line: marker.line, key: marker.key, message: '占位符签名不一致（' + parts.join('；')
        + '，模板参数: ' + ([...expected].join(',') || '无') + '）' })
    }
  }
  return errors
}

function collectFiles(dirs, exts) {
  const files = []
  const walk = dir => {
    if (!fs.existsSync(dir)) return
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      if (entry.name.startsWith('.') && entry.name !== '.github') continue
      const full = path.join(dir, entry.name)
      if (entry.isDirectory()) {
        if (!SKIP_DIRS.has(entry.name)) walk(full)
      } else if (exts.includes(path.extname(entry.name).toLowerCase())) {
        files.push(full)
      }
    }
  }
  for (const dir of dirs) walk(dir)
  return files
}

export function checkProject({ dirs, keysFile, exts, locales }) {
  const keysByKey = normalizeKeys(JSON.parse(fs.readFileSync(keysFile, 'utf8')))
  if (Array.isArray(locales) && locales.length) {
    for (const entry of keysByKey.values()) {
      const placeholders = new Set()
      for (const t of entry.translations) {
        if (locales.includes(t.locale)) for (const n of extractPlaceholders(t.value)) placeholders.add(n)
      }
      entry.placeholders = placeholders
    }
  }
  const files = collectFiles(dirs, exts)
  const issues = []
  let markerCount = 0
  for (const file of files) {
    let source
    try { source = fs.readFileSync(file, 'utf8') } catch { continue }
    if (!source.includes('$i18n{')) continue
    const markers = extractMarkers(source)
    if (!markers.length) continue
    markerCount += markers.length
    for (const issue of validateMarkers(markers, keysByKey)) {
      issues.push({ file, ...issue })
    }
  }
  return { files: files.length, markers: markerCount, issues }
}

function main() {
  const args = parseArgs(process.argv.slice(2))
  if (args.help || !args.src || !args.keys) {
    console.error('用法: node scripts/key-check.mjs --src <dir1,dir2> --keys <i18n-keys.json> [--locales zh-CN,en-US] [--ext .java,.ts,.vue]')
    process.exit(args.help ? 0 : 2)
  }
  const dirs = args.src.split(',').map(s => s.trim()).filter(Boolean)
  const exts = args.ext ? args.ext.split(',').map(s => s.trim().toLowerCase()).filter(Boolean) : DEFAULT_EXT
  const locales = args.locales ? args.locales.split(',').map(s => s.trim()).filter(Boolean) : []
  const result = checkProject({ dirs, keysFile: args.keys, exts, locales })
  if (result.issues.length) {
    for (const issue of result.issues) {
      console.error(`ERROR ${issue.file}:${issue.line} [${issue.key}] ${issue.message}`)
    }
    console.error(`\n失败：扫描 ${result.files} 个文件、${result.markers} 个标记，发现 ${result.issues.length} 个问题`)
    process.exit(1)
  }
  console.log(`通过：扫描 ${result.files} 个文件、${result.markers} 个 $i18n 标记，全部存在且占位符签名一致`)
}

if (process.argv[1] && import.meta.url === pathToFileURL(path.resolve(process.argv[1])).href) {
  main()
}
