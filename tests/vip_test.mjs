import assert from 'node:assert/strict'
import { expectSuccess, getToken, request, TEST_TRIP } from './test-helper.mjs'

console.log('=== 会员等级、权益与参考费用 ===')

const token = await getToken()
const levels = expectSuccess(await request('GET', '/api/vip/levels'), '会员等级列表')
assert.ok(Array.isArray(levels) && levels.length > 0, '应有可浏览的会员等级')
assert.ok(levels.every(level => level.id && Number(level.discount) > 0 && Number(level.discount) <= 1))
console.log('✅ 会员等级仍可浏览')

const benefits = expectSuccess(await request('GET', '/api/vip/benefits'), '会员权益列表')
assert.deepEqual(benefits.map(level => level.id), levels.map(level => level.id))
console.log('✅ 会员权益仍可浏览')

const membership = expectSuccess(await request('GET', '/api/vip/my', null, token), '我的会员')
assert.ok([0, 1].includes(membership?.status), '应返回未开通或已有会员状态')
if (membership.status === 1) {
  assert.ok(membership.vipLevel?.id && membership.remainingDays >= 0, '已有会员应保留等级与有效期')
} else {
  assert.equal(membership.remainingDays, 0)
  console.log('跳过已有会员权益检查，当前测试账号没有有效会员记录')
}
console.log('✅ 当前会员状态可查')

const estimate = expectSuccess(await request('POST', '/api/order/estimate', TEST_TRIP, token), '计算参考费用')
const expectedDiscount = membership.status === 1 ? Number(membership.vipLevel.discount) : 1
assert.equal(estimate?.priceDetail?.vipDiscount, expectedDiscount)
console.log('✅ 参考费用采用当前会员折扣')

const anonymous = await request('GET', '/api/vip/my')
assert.equal(anonymous.status, 401)
assert.equal(anonymous.body?.code, 401)
console.log('✅ 我的会员信息需要登录')

console.log('\n总计: 5 | 通过: 5 | 失败: 0')
