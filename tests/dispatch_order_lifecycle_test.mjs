import assert from 'node:assert/strict'
import { TEST_DRIVER_PASSWORD } from './test-helper.mjs'
import { randomUUID } from 'node:crypto'
import { expectSuccess, getToken, request, TEST_ADMIN, TEST_ADMIN_PASSWORD, TEST_DRIVER, TEST_TRIP } from './test-helper.mjs'

console.log('=== 免支付系统派单与拒单重派 ===')

const userToken = await getToken()
const adminLogin = await request('POST', '/api/admin/login', { username: TEST_ADMIN, password: TEST_ADMIN_PASSWORD })
const adminToken = expectSuccess(adminLogin, '测试管理员登录')?.token
assert.ok(adminToken, '管理员登录应返回令牌')

const driverPhones = (process.env.JIANGNAN_TEST_DISPATCH_DRIVERS || TEST_DRIVER)
  .split(',').map(phone => phone.trim()).filter(Boolean)
const drivers = new Map()
for (const phone of driverPhones) {
  const login = await request('POST', '/api/driver/login', { phone, password: TEST_DRIVER_PASSWORD })
  const token = expectSuccess(login, '测试司机登录')?.token
  assert.ok(token, '司机登录应返回令牌')
  const profile = expectSuccess(await request('GET', '/api/driver/profile', null, token), '读取测试司机')
  expectSuccess(await request('PUT', '/api/driver/status', { status: 1 }, token), '上线测试司机')
  expectSuccess(await request('PUT', '/api/driver/location', { lat: TEST_TRIP.startLat, lng: TEST_TRIP.startLng }, token), '更新位置')
  drivers.set(profile.id, token)
}
assert.equal(drivers.size, driverPhones.length)
assert.ok(drivers.size > 0, '需要至少一名已上线的测试司机')

if (drivers.size > 1) {
  const [[, firstToken], [otherId]] = drivers
  const boundary = await request('POST', `/api/driver/${otherId}/heartbeat?lat=28&lng=116`, null, firstToken)
  assert.equal(boundary.status, 403)
}

async function createAndAssign(label) {
  const order = expectSuccess(await request('POST', '/api/order/create', {
    ...TEST_TRIP, idempotentKey: `dispatch-${randomUUID()}`
  }, userToken), `创建${label}订单`)
  assert.equal(order?.status, 0)
  const path = `/api/order/${order.id}`
  const assigned = expectSuccess(await request('POST', `${path}/assign`, null, adminToken), `派发${label}订单`)
  assert.equal(assigned?.id, order.id)
  assert.equal(assigned.status, 9)
  assert.ok(drivers.has(assigned.driverId), '派单应命中已知测试司机，请使用隔离测试数据')
  return { orderId: order.id, path, driverId: assigned.driverId }
}

const first = await createAndAssign('接单')
const driverToken = drivers.get(first.driverId)
const accepted = expectSuccess(await request('POST', `${first.path}/accept-assignment`, null, driverToken), '接受派单')
assert.equal(accepted?.status, 1)
const driverPath = `/api/driver/order/${first.orderId}`
for (const [action, status] of [['arrive', 2], ['start', 3], ['complete', 4]]) {
  const order = expectSuccess(await request('PUT', `${driverPath}/${action}`, null, driverToken), action)
  assert.equal(order?.status, status)
}
expectSuccess(await request('POST', `${first.path}/review`, { rating: 5 }, userToken), '评价系统派单订单')
console.log('✅ 管理员可直接派单，司机接受派单后可完成行程，乘客可评价')

const second = await createAndAssign('拒单')
const rejected = expectSuccess(await request('POST', `${second.path}/reject-assignment`, null,
  drivers.get(second.driverId)), '拒绝派单')
const persisted = expectSuccess(await request('GET', second.path, null, userToken), '复查拒单后订单状态')
assert.equal(persisted?.status, rejected?.status)
assert.equal(persisted.status, drivers.size > 1 ? 9 : 0)
for (const field of ['driverId', 'carPlate', 'driverName', 'userId']) assert.equal(rejected[field] ?? null, null)
if (persisted.status === 0) {
  assert.equal(persisted.driverId ?? null, null)
  console.log('✅ 拒单后无可用司机，订单恢复待接单')
} else {
  assert.equal(persisted.status, 9)
  assert.ok(persisted.driverId && persisted.driverId !== second.driverId)
  expectSuccess(await request('PUT', `${second.path}/cancel`, { reason: '结束测试重派单' }, userToken), '结束测试重派单')
  console.log('✅ 拒单后改派其他司机')
}

console.log('\n总计: 2 | 通过: 2 | 失败: 0')
