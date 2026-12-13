import { request, TEST_PASSENGER, TEST_OTHER_PASSENGER, TEST_PASSWORD } from './test-helper.mjs'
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
  results.push({ name, status, expected: expectStatus, code: body?.code, ok, data: body?.data })
  ok ? pass++ : fail++
}

console.log('=== 通知消息模块测试 ===')

// 1. 登录两个用户
const userA = await request('POST', '/api/user/login-password', { phone: TEST_PASSENGER, password: TEST_PASSWORD })
const tokenA = userA.body?.data?.token
const userIdA = userA.body?.data?.userId

const userB = await request('POST', '/api/user/login-password', { phone: TEST_OTHER_PASSENGER, password: TEST_PASSWORD })
const tokenB = userB.body?.data?.token
const userIdB = userB.body?.data?.userId

if (!tokenA || !tokenB) {
  console.log('❌ 用户登录失败，无法继续测试')
  process.exit(1)
}

// 2. 给用户A创建订单以触发通知
const orderRes = await request('POST', '/api/order/create', {
  startAddress: '江南大学东门',
  startLat: 31.2304,
  startLng: 121.4737,
  endAddress: '无锡火车站',
  endLat: 31.2504,
  endLng: 121.4937,
  distance: 5000,
  duration: 600,
  carTypeId: 1,
  idempotentKey: `notify-${Date.now()}`
}, tokenA)
const orderId = orderRes.body?.data?.id

// 3. 查询通知列表
let firstNotificationId = null
await test('通知列表-用户A', 'GET', '/api/notification/list?pageNum=1&pageSize=10', null, tokenA, 200, 200, b => {
  const records = b.data?.records || []
  const created = records.find(n => n.relatedId === orderId && n.type === 'ORDER_CREATED')
  if (orderId && created?.isRead === 0) {
    firstNotificationId = created.id
    return records.every(n => n.userId === userIdA)
  }
  return false
})

// 4. 未读计数
let unreadBefore = 0
await test('未读计数-用户A', 'GET', '/api/notification/unread-count', null, tokenA, 200, 200, b => {
  unreadBefore = b.data
  return typeof b.data === 'number' && b.data >= 0
})

// 5. 无Token访问通知接口返回401
await test('无Token访问通知列表', 'GET', '/api/notification/list', null, null, 401)
await test('无Token访问未读计数', 'GET', '/api/notification/unread-count', null, null, 401)
await test('无Token标记已读', 'PUT', `/api/notification/${firstNotificationId}/read`, null, null, 401)

// 先验证其他账号操作不会将这条新通知变为已读。
await test('跨用户标记已读-用户B访问用户A', 'PUT', `/api/notification/${firstNotificationId}/read`, null, tokenB, 200, 200)
await test('跨用户标记后仍未读', 'GET', '/api/notification/list?pageNum=1&pageSize=10', null, tokenA, 200, 200, b =>
  b.data?.records?.find(x => x.id === firstNotificationId)?.isRead === 0)

// 6. 标记单条已读
await test('标记单条已读-用户A', 'PUT', `/api/notification/${firstNotificationId}/read`, null, tokenA, 200, 200)

// 7. 验证未读计数减少
await test('未读计数减少', 'GET', '/api/notification/unread-count', null, tokenA, 200, 200, b => {
  return b.data === Math.max(0, unreadBefore - 1)
})

// 10. 标记全部已读
await test('标记全部已读-用户A', 'PUT', '/api/notification/read-all', null, tokenA, 200, 200)
await test('全部已读后计数为0', 'GET', '/api/notification/unread-count', null, tokenA, 200, 200, b => b.data === 0)

// 11. 用户B通知列表隔离
await test('通知列表-用户B隔离', 'GET', '/api/notification/list?pageNum=1&pageSize=10', null, tokenB, 200, 200, b => {
  const records = b.data?.records || []
  return records.every(n => n.userId === userIdB)
})

results.forEach(r => {
  const icon = r.ok ? '✅' : '❌'
  console.log(`${icon} ${r.name} -> HTTP:${r.status} (expected:${r.expected}) code:${r.code ?? '-'}`)
})

console.log(`\n总计: ${pass + fail} | 通过: ${pass} | 失败: ${fail}`)
process.exit(fail > 0 ? 1 : 0)
