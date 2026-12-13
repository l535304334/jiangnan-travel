// 江南出行全量测试编排器
// 用法：node test-suite.mjs [--readiness | --no-payment] [--skip-security]

import { spawn } from 'node:child_process'
import { writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

const __filename = fileURLToPath(import.meta.url)
const __dirname = dirname(__filename)

const args = process.argv.slice(2)
const noPayment = args.includes('--no-payment')
const skipSecurity = args.includes('--skip-security')
const readiness = args.includes('--readiness')
if (readiness) {
  if (noPayment || skipSecurity) throw new Error('隔离验收不接受缩减范围的参数')
  if (!/^http:\/\/127\.0\.0\.1:\d+\/?$/.test(process.env.JIANGNAN_API_BASE || '')) {
    throw new Error('请指定隔离后端 JIANGNAN_API_BASE，使用 http://127.0.0.1 和独立端口')
  }
  for (const key of ['ORDER_PASSENGER', 'CANCEL_FLOW', 'CANCEL_PASSENGER', 'RISK_R1', 'RISK_R2', 'RISK_R3',
    'LIMITED_COUPON', 'EXPIRED_COUPON', 'BUS_LINE', 'BUS_SCHEDULE', 'COUPON_CAMPAIGN', 'CAMPAIGN_COUPON']) {
    if (!process.env['JIANGNAN_TEST_' + key]) throw new Error('缺少隔离验收数据 JIANGNAN_TEST_' + key)
  }
}

// 测试脚本分组（按依赖顺序执行）
const groups = [
  {
    name: '核心链路回归',
    scripts: [
      'auth_boundary_test.mjs',
      'order_flow_test.mjs',
      'driver_flow_test.mjs',
      'payment_review_test.mjs',
      'payment_security_test.mjs',
      'dispatch_order_lifecycle_test.mjs',
      'comprehensive_api_test.mjs'
    ]
  },
  {
    name: '业务模块专项',
    scripts: [
      'cancel_refund_test.mjs',
      'notification_test.mjs',
      'address_test.mjs',
      'coupon_lifecycle_test.mjs',
      'vip_test.mjs',
      ...(process.env.JIANGNAN_TEST_BUS_LINE && process.env.JIANGNAN_TEST_BUS_SCHEDULE ? ['bus_line_test.mjs'] : [])
    ]
  },
  {
    name: '安全与边界',
    scripts: [
      'idor_security_test.mjs',
      'jwt_security_test.mjs',
      'input_security_test.mjs'
    ]
  },
  {
    name: '风控与实时消息',
    scripts: [
      'risk_rules_test.mjs'
    ]
  }
]

const noPaymentScripts = new Set([
  'payment_review_test.mjs',
  'payment_security_test.mjs',
  'dispatch_order_lifecycle_test.mjs',
  'vip_test.mjs',
  'idor_security_test.mjs'
])
// 先消耗专项库存，再运行常规领券流程，避免两组用例争用同一张券。
const activeGroups = readiness ? [
  { name: '免支付与权限', scripts: [...noPaymentScripts] },
  { name: '并发与库存', scripts: ['order_consistency_test.mjs', 'bus_line_test.mjs'] },
  { name: '三端业务', scripts: [
    'auth_boundary_test.mjs', 'order_flow_test.mjs', 'driver_flow_test.mjs',
    'comprehensive_api_test.mjs', 'cancel_refund_test.mjs', 'notification_test.mjs',
    'address_test.mjs', 'coupon_lifecycle_test.mjs', 'risk_rules_test.mjs'
  ] }
] : groups
  .filter(group => !skipSecurity || group.name !== '安全与边界')
  .map(group => ({
    ...group,
    scripts: noPayment ? group.scripts.filter(script => noPaymentScripts.has(script)) : group.scripts
  }))
  .filter(group => group.scripts.length > 0)

const results = []

function runScript(script) {
  return new Promise((resolve) => {
    const start = Date.now()
    const child = spawn(process.execPath, [join(__dirname, script)], {
      cwd: join(__dirname, '..'),
      env: { ...process.env, JIANGNAN_TEST_REQUEST_INTERVAL_MS: process.env.JIANGNAN_TEST_REQUEST_INTERVAL_MS || '1100' },
      stdio: ['ignore', 'pipe', 'pipe']
    })
    let stdout = ''
    let stderr = ''
    child.stdout.setEncoding('utf8').on('data', (data) => { stdout += data })
    child.stderr.setEncoding('utf8').on('data', (data) => { stderr += data })
    child.on('error', (error) => { stderr += error.message })
    child.on('close', (code) => {
      const duration = Date.now() - start
      const summaryMatch = stdout.match(/总计:\s*(\d+)\s*\|\s*通过:\s*(\d+)\s*\|\s*失败:\s*(\d+)/)
      const total = summaryMatch ? parseInt(summaryMatch[1], 10) : 0
      const passed = summaryMatch ? parseInt(summaryMatch[2], 10) : 0
      const failed = summaryMatch ? parseInt(summaryMatch[3], 10) : 0
      const crashed = code !== 0 || !summaryMatch || total === 0 || total !== passed + failed
      const missingFailure = crashed && failed === 0 ? 1 : 0
      resolve({
        script,
        code,
        duration,
        total: passed + failed + missingFailure,
        passed,
        failed: failed + missingFailure,
        skipped: stdout.split('\n').filter(line => line.includes('跳过')).length,
        crashed,
        stdout,
        stderr
      })
    })
  })
}

async function main() {
  const scope = readiness ? '隔离验收' : noPayment ? '免支付回归' : '全量回归'
  console.log(`\n=== 江南出行${scope} ===`)
  if (!readiness) console.log(`模式：${skipSecurity ? '跳过独立安全分组' : '包含独立安全分组'}`)
  console.log(`开始时间：${new Date().toLocaleString()}\n`)

  for (const group of activeGroups) {
    console.log(`\n## ${group.name}`)
    for (const script of group.scripts) {
      const res = await runScript(script)
      results.push({ group: group.name, ...res })
      const icon = res.failed === 0 ? '✅' : '❌'
      console.log(`${icon} ${script} | ${res.passed}/${res.total} 通过 | ${res.failed} 失败 | ${res.duration}ms`)
      res.stdout.split('\n').filter(line => line.includes('跳过')).forEach(line => console.log(`  ${line}`))
      if (!readiness) await new Promise(r => setTimeout(r, 2000))
    }
  }

  const totalTests = results.reduce((s, r) => s + r.total, 0)
  const totalPassed = results.reduce((s, r) => s + r.passed, 0)
  const totalFailed = results.reduce((s, r) => s + r.failed, 0)
  const skipped = results.reduce((s, r) => s + r.skipped, 0)
  const totalDuration = results.reduce((s, r) => s + r.duration, 0)
  const failedScripts = results.filter(r => r.failed > 0 || r.crashed)

  console.log(`\n=== ${scope}汇总 ===`)
  console.log(`总用例：${totalTests}`)
  console.log(`通过：${totalPassed}`)
  console.log(`失败：${totalFailed}`)
  console.log(`跳过提示：${skipped}`)
  console.log(`耗时：${totalDuration}ms`)
  console.log(`通过率：${totalTests > 0 ? (totalPassed / totalTests * 100).toFixed(1) : 0}%`)

  if (failedScripts.length > 0) {
    console.log(`\n失败脚本详情：`)
    for (const r of failedScripts) {
      console.log(`\n--- ${r.script} ---`)
      const lines = r.stdout.split('\n').filter(l => l.includes('❌'))
      lines.forEach(l => console.log(l))
      if (r.stderr) console.log('请单独运行该脚本检查失败原因')
    }
  }

  const reportPath = join(process.env.JIANGNAN_TEST_REPORT_DIR || __dirname, `test-report-${Date.now()}.json`)
  writeFileSync(reportPath, JSON.stringify({
    time: new Date().toISOString(),
    readiness, noPayment,
    skipSecurity,
    summary: { total: totalTests, passed: totalPassed, failed: totalFailed, skipped, duration: totalDuration },
    results: results.map(r => ({
      script: r.script, group: r.group, total: r.total, passed: r.passed, failed: r.failed, duration: r.duration, crashed: r.crashed, skipped: r.skipped
    }))
  }, null, 2))
  console.log(`\n测试报告已保存：${reportPath}`)

  process.exitCode = totalFailed > 0 || (readiness && skipped > 0) ? 1 : 0
}

main()
