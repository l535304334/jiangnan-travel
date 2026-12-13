import assert from 'node:assert/strict'
import { TEST_DRIVER_PASSWORD } from './test-helper.mjs'
import { randomUUID } from 'node:crypto'
import { expectSuccess, getToken, request, test, TEST_OTHER_PASSENGER, TEST_TRIP, TEST_DRIVER } from './test-helper.mjs'

console.log('=== 订单、评价、地址与历史发票归属检查 ===')

const tokenA = await getToken()
const tokenB = await getToken(TEST_OTHER_PASSENGER)
const driverLogin = await request('POST', '/api/driver/login', { phone: TEST_DRIVER, password: TEST_DRIVER_PASSWORD })
const driverToken = expectSuccess(driverLogin, '测试司机登录')?.token
assert.ok(driverToken)
expectSuccess(await request('PUT', '/api/driver/status', { status: 1 }, driverToken), '司机上线')

const order = expectSuccess(await request('POST', '/api/order/create', {
  ...TEST_TRIP, idempotentKey: `ownership-${randomUUID()}`
}, tokenA), '创建归属检查订单')
assert.ok(order?.id)
const orderPath = `/api/order/${order.id}`
const results = [
  await test('另一乘客无法查看订单', 'GET', orderPath, null, tokenB, 403, 403),
  await test('另一乘客无法取消订单', 'PUT', `${orderPath}/cancel`, { reason: '归属检查' }, tokenB, 400, 2001)
]

const driverPath = `/api/driver/order/${order.id}`
expectSuccess(await request('POST', `${driverPath}/accept`, null, driverToken), '司机接单')
for (const action of ['arrive', 'start', 'complete']) {
  expectSuccess(await request('PUT', `${driverPath}/${action}`, null, driverToken), action)
}

const review = { rating: 5, content: '归属检查评价' }
results.push(await test('另一乘客无法评价已完成订单', 'POST', `${orderPath}/review`, review, tokenB, 400, 2001))
results.push(await test('订单乘客可评价已完成订单', 'POST', `${orderPath}/review`, review, tokenA, 200, 200))
results.push(await test('订单已评价后，另一乘客仍无法评价', 'POST', `${orderPath}/review`, review, tokenB, 400, 2001))

const address = expectSuccess(await request('POST', '/api/user/address', {
  tag: '测试', address: '归属检查地址', lat: TEST_TRIP.startLat, lng: TEST_TRIP.startLng
}, tokenA), '创建归属检查地址')
assert.ok(address?.id)
const addressPath = `/api/user/address/${address.id}`
const addressBoundary = await test('另一乘客无法删除地址', 'DELETE', addressPath, null, tokenB, 404, 404)
results.push(addressBoundary)
if (addressBoundary.ok) expectSuccess(await request('DELETE', addressPath, null, tokenA), '清理本次测试地址')

const invoices = expectSuccess(await request('GET', '/api/invoice/list', null, tokenA), '读取历史发票列表')
assert.ok(Array.isArray(invoices))
const invoice = invoices.find(item => item.status === 0) || invoices[0]
if (invoice) {
  const invoicePath = `/api/invoice/${invoice.id}`
  const detail = expectSuccess(await request('GET', invoicePath, null, tokenA), '发票所有者读取历史详情')
  assert.equal(detail?.id, invoice.id)
  results.push(await test('另一乘客无法查看历史发票', 'GET', invoicePath, null, tokenB, 404, 404))
  results.push(await test('另一乘客无法取消历史发票', 'PUT', `${invoicePath}/cancel`, null, tokenB, 404, 404))
} else {
  console.log('跳过历史发票详情和取消的归属检查，当前测试账号没有历史发票记录')
}

for (const result of results) {
  console.log(`${result.ok ? '✅' : '❌'} ${result.name} → HTTP ${result.status}, code ${result.code ?? '-'}`)
}
const failures = results.filter(result => !result.ok).length
console.log(`\n总计: ${results.length} | 通过: ${results.length - failures} | 失败: ${failures}`)
process.exitCode = failures > 0 ? 1 : 0
