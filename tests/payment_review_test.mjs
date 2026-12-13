import assert from 'node:assert/strict'
import { TEST_DRIVER_PASSWORD } from './test-helper.mjs'
import { randomUUID } from 'node:crypto'
import { expectSuccess, getToken, request, TEST_TRIP, TEST_DRIVER } from './test-helper.mjs'

console.log('=== 免支付行程完成与评价 ===')

const userToken = await getToken()
const driverLogin = await request('POST', '/api/driver/login', { phone: TEST_DRIVER, password: TEST_DRIVER_PASSWORD })
const driverToken = expectSuccess(driverLogin, '测试司机登录')?.token
assert.ok(driverToken, '测试司机登录应返回令牌')
expectSuccess(await request('PUT', '/api/driver/status', { status: 1 }, driverToken), '司机上线')

const order = expectSuccess(await request('POST', '/api/order/create', {
  ...TEST_TRIP, idempotentKey: `review-${randomUUID()}`
}, userToken), '创建订单')
assert.ok(order?.id, '创建订单应返回 ID')
assert.equal(order.status, 0)
assert.equal(order.statusText, '待接单')
assert.ok(order.finalPrice > 0, '待接单时已完成计价')
console.log('✅ 下单后立即待接单，返回参考费用')

const orderPath = `/api/order/${order.id}`
const review = { rating: 5, tags: '准时,服务好', content: '测试行程评价' }
const earlyReview = await request('POST', `${orderPath}/review`, review, userToken)
assert.equal(earlyReview.status, 400)
assert.equal(earlyReview.body?.code, 2002)
console.log('✅ 行程完成前不能评价')

const driverPath = `/api/driver/order/${order.id}`
const transitions = [
  ['POST', 'accept', 1],
  ['PUT', 'arrive', 2],
  ['PUT', 'start', 3],
  ['PUT', 'complete', 4]
]
for (const [method, action, status] of transitions) {
  const data = expectSuccess(await request(method, `${driverPath}/${action}`, null, driverToken), action)
  assert.equal(data?.id, order.id)
  assert.equal(data.status, status)
}
const completed = expectSuccess(await request('GET', orderPath, null, userToken), '乘客查询完成订单')
assert.equal(completed.status, 4)
assert.ok(completed.endTime, '完成态应保存行程结束时间')
console.log('✅ 司机接单、到达、开始、完成，乘客可读取完成态')

const bill = expectSuccess(await request('GET', `${orderPath}/bill`, null, userToken), '读取行程账单')
assert.equal(bill?.orderId, order.id)
assert.ok(bill.totalAmount > 0, '账单应保留计费金额')
console.log('✅ 已完成订单保留账单')

expectSuccess(await request('POST', `${orderPath}/review`, review, userToken), '乘客评价已完成订单')
console.log('✅ 乘客直接评价已完成订单')

const profile = expectSuccess(await request('GET', '/api/driver/profile', null, driverToken), '读取司机评分')
assert.ok(profile?.avgRating > 0 && profile.avgRating <= 5, '评价后司机评分应在有效范围内')
console.log('✅ 评价后可读取司机评分')

console.log('\n总计: 6 | 通过: 6 | 失败: 0')
