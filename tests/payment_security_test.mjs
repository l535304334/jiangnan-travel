import { randomUUID } from 'node:crypto'
import { expectSuccess, getToken, request, test, TEST_TRIP } from './test-helper.mjs'

console.log('=== 旧支付、会员购买与新发票申请接口退役 ===')

const userToken = await getToken()
const order = expectSuccess(await request('POST', '/api/order/create', {
  ...TEST_TRIP, idempotentKey: `retirement-${randomUUID()}`
}, userToken), '创建退役检查订单')
const level = expectSuccess(await request('GET', '/api/vip/levels'), '读取会员等级')?.[0]
if (!order?.id || !level?.id) throw new Error('退役检查需要测试订单和会员等级')

const orderPath = `/api/order/${order.id}`
const payment = { orderId: order.id, payMethod: 'balance' }
const routes = [
  ['创建支付', 'POST', '/api/payment/create', payment],
  ['历史脚本的支付入口', 'POST', '/api/payment/pay', payment],
  ['模拟支付回调', 'POST', '/api/payment/callback', { payNo: `test-${randomUUID()}` }],
  ['支付详情', 'GET', `/api/payment/${order.id}`, null],
  ['历史脚本的支付查询入口', 'GET', `/api/payment/order/${order.id}`, null],
  ['支付列表', 'GET', '/api/payment/list', null],
  ['订单支付', 'PUT', `${orderPath}/pay`, null],
  ['购买月度会员', 'POST', '/api/vip/purchase', { levelId: level.id, feeType: 0 }],
  ['购买或续费年度会员', 'POST', '/api/vip/purchase', { levelId: level.id, feeType: 1 }],
  ['申请新发票', 'POST', '/api/invoice/apply', { orderId: order.id, title: '回归测试' }]
]

const results = []
for (const [name, method, path, data] of routes) {
  results.push(await test(name, method, path, data, userToken, 404, 404))
}
const orderAfter = expectSuccess(await request('GET', orderPath, null, userToken), '查询退役检查订单')
results.push({ name: '检查旧入口后订单仍待接单', ok: orderAfter.status === 0 })

for (const result of results) {
  const status = result.status === undefined ? '' : ` → HTTP ${result.status}, code ${result.code ?? '-'}`
  console.log(`${result.ok ? '✅' : '❌'} ${result.name}${status}`)
}
const failures = results.filter(result => !result.ok).length
console.log(`\n总计: ${results.length} | 通过: ${results.length - failures} | 失败: ${failures}`)
process.exitCode = failures > 0 ? 1 : 0
