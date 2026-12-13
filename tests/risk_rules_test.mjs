import { expectSuccess, getToken, request, TEST_ADMIN, TEST_ADMIN_PASSWORD } from './test-helper.mjs'
let pass = 0, fail = 0
const results = []

async function test(name, method, path, data, token, expectStatus, expectCode, checkFn) {
  const { status, body } = await request(method, path, data, token)
  let ok = status === expectStatus
  if (expectCode !== undefined && body) {
    ok = ok && body.code === expectCode
  }
  if (checkFn && body) {
    ok = ok && checkFn(body)
  }
  results.push({ name, status, expected: expectStatus, code: body?.code, ok })
  ok ? pass++ : fail++
  const icon = ok ? '✅' : '❌'
  console.log(`${icon} ${name} -> HTTP:${status} code:${body?.code ?? '-'}`)
}

function createOrderData(idempotentKey) {
  return {
    startAddress: '南昌八一广场',
    startLat: 28.6820,
    startLng: 115.8580,
    endAddress: '南昌西站',
    endLat: 28.6500,
    endLng: 115.9200,
    distance: 12000,
    duration: 1800,
    carTypeId: 1,
    idempotentKey
  }
}

console.log('=== 风控规则测试 ===')

// 管理员登录
const adminLogin = await request('POST', '/api/admin/login', { username: TEST_ADMIN, password: TEST_ADMIN_PASSWORD })
const adminToken = adminLogin.body?.data?.token
if (!adminToken) {
  console.log('❌ 管理员登录失败')
  process.exit(1)
}

// R1: 短时高频下单（10分钟内≥3次）触发预警
const phones = ['R1', 'R2', 'R3'].map(rule => process.env['JIANGNAN_TEST_RISK_' + rule])
if (phones.some(phone => !phone) || new Set(phones).size !== 3) throw new Error('风控验收需要三名独立测试乘客')
const r1User = await getToken(phones[0])
let r1Id
for (let i = 0; i < 3; i++) {
  r1Id = expectSuccess(await request('POST', '/api/order/create', createOrderData(`risk-r1-${Date.now()}-${i}`), r1User), 'R1 下单').userId
}
await test('R1-高频下单触发预警', 'GET', '/api/admin/alerts', null, adminToken, 200, 200, b => {
  const list = b.data?.records || []
  return list.some(a => a.ruleCode === 'R1' && a.userId === r1Id)
})

// R2: 最近一小时取消五次后限制新下单
const r2User = await getToken(phones[1])
for (let i = 0; i < 5; i++) {
  const res = await request('POST', '/api/order/create', createOrderData(`risk-r2-${Date.now()}-${i}`), r2User)
  const orderId = expectSuccess(res, 'R2 下单').id
  expectSuccess(await request('PUT', `/api/order/${orderId}/cancel`, { reason: '风控测试取消' }, r2User), 'R2 取消')
}
await test('R2-高频取消后第6次下单被拦截', 'POST', '/api/order/create', createOrderData(`risk-r2-block-${Date.now()}`), r2User, 403, 4001)

// R3: 起终点距离<100米 -> 疑似刷单
const r3User = await getToken(phones[2])
const r3Order = expectSuccess(await request('POST', '/api/order/create', {
  startAddress: '南昌八一广场',
  startLat: 28.6820,
  startLng: 115.8580,
  endAddress: '南昌八一广场北侧',
  endLat: 28.6821,
  endLng: 115.8581,
  distance: 50,
  duration: 60,
  carTypeId: 1,
  idempotentKey: `risk-r3-${Date.now()}`
}, r3User), 'R3 下单')
await test('R3-超短距离下单触发预警', 'GET', '/api/admin/alerts', null, adminToken, 200, 200, b => {
  const list = b.data?.records || []
  return list.some(a => a.ruleCode === 'R3' && a.userId === r3Order.userId)
})

results.forEach(r => {
  const icon = r.ok ? '✅' : '❌'
  console.log(`${icon} ${r.name} -> HTTP:${r.status} (expected:${r.expected}) code:${r.code ?? '-'}`)
})

console.log(`\n总计: ${pass + fail} | 通过: ${pass} | 失败: ${fail}`)
process.exit(fail > 0 ? 1 : 0)
