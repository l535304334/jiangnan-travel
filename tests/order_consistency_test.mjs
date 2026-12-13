import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { expectSuccess, getToken, request, TEST_OTHER_PASSENGER, TEST_DRIVER, TEST_DRIVER_PASSWORD, TEST_TRIP } from './test-helper.mjs'

const passenger = await getToken()
const other = await getToken(TEST_OTHER_PASSENGER)
const key = randomUUID()
const driver = expectSuccess(await request('POST', '/api/driver/login',
  { phone: TEST_DRIVER, password: TEST_DRIVER_PASSWORD }), '司机登录').token
const couponTemplateId = Number(process.env.JIANGNAN_TEST_LIMITED_COUPON)
const expiredCouponId = Number(process.env.JIANGNAN_TEST_EXPIRED_COUPON)
assert.ok(couponTemplateId > 0 && expiredCouponId > 0, '需提供本次测试的限量券和过期用户券')
const create = (body, token) => request('POST', '/api/order/create', { ...TEST_TRIP, ...body }, token)

const runs = [
  ['同乘客的并发重试只创建一单，另一乘客的同一键独立', async () => {
    const responses = await Promise.all([
      create({ idempotentKey: key }, passenger),
      create({ idempotentKey: key }, passenger),
      create({ idempotentKey: key }, other)
    ])
    const [first, again, separate] = responses.map(response => expectSuccess(response, '下单'))
    assert.equal(first.id, again.id)
    assert.notEqual(first.id, separate.id)
    assert.notEqual(first.userId, separate.userId)
  }],
  ['失败的幂等请求可修正并重试，已有会员的预估与下单金额一致', async () => {
    const retry = randomUUID()
    const rejected = await create({ idempotentKey: retry, carTypeId: 0 }, passenger)
    assert.equal(rejected.body?.code, 2005)
    const estimate = expectSuccess(await request('POST', '/api/order/estimate', TEST_TRIP, passenger), '会员预估')
    assert.ok(estimate.priceDetail.vipDiscount < 1, '验收乘客需有有效会员等级')
    const created = expectSuccess(await create({ idempotentKey: retry }, passenger), '修正请求')
    assert.equal(Number(created.finalPrice), Number(estimate.estimateTotal))
  }],
  ['限量券只发一张，多次领取和跨账号使用被拒绝，完单账单沿用下单金额', async () => {
    const claims = await Promise.all([passenger, passenger, other].map(token =>
      request('POST', '/api/coupon/claim', { couponId: couponTemplateId }, token)))
    assert.equal(claims.filter(response => response.body?.code === 200).length, 1)
    assert.ok(claims.filter(response => response.body?.code !== 200)
      .every(response => [5101, 5102].includes(response.body?.code)))
    const winner = claims[2].body.code === 200 ? other : passenger
    const nonOwner = winner === passenger ? other : passenger
    const coupons = expectSuccess(await request('GET', '/api/coupon/my', null, winner), '读取已领券')
    const issued = coupons.filter(item => item.couponId === couponTemplateId)
    assert.equal(issued.length, 1)
    const couponId = issued[0].id
    const foreign = await create({ couponId, idempotentKey: randomUUID() }, nonOwner)
    assert.equal(foreign.status, 400)
    assert.equal((await create({ couponId: expiredCouponId, idempotentKey: randomUUID() }, passenger)).status, 400)
    const quote = expectSuccess(await request('POST', '/api/order/estimate', { ...TEST_TRIP, couponId }, winner), '优惠报价')
    assert.ok(quote.couponDiscount > 0)
    const orders = await Promise.all([create({ couponId, idempotentKey: randomUUID() }, winner),
      create({ couponId, idempotentKey: randomUUID() }, winner)])
    assert.deepEqual(orders.map(response => response.status).sort(), [200, 400])
    const order = orders.find(response => response.status === 200).body.data
    assert.equal(order.finalPrice, quote.estimateTotal)
    expectSuccess(await request('PUT', '/api/driver/status', { status: 1 }, driver), '司机上线')
    const path = '/api/driver/order/' + order.id
    expectSuccess(await request('POST', path + '/accept', null, driver), '接单')
    expectSuccess(await request('PUT', path + '/arrive', null, driver), '到达')
    expectSuccess(await request('PUT', path + '/start', null, driver), '开始')
    const completed = await Promise.all([request('PUT', path + '/complete', null, driver),
      request('PUT', path + '/complete', null, driver)])
    assert.deepEqual(completed.map(response => response.status).sort(), [200, 400])
    const bill = expectSuccess(await request('GET', '/api/order/' + order.id + '/bill', null, winner), '参考账单')
    assert.equal(bill.totalAmount, order.finalPrice)
    assert.equal(bill.couponDiscount, quote.couponDiscount)
    assert.equal(bill.vipDiscount, quote.priceDetail.vipDiscountAmount)
  }],
  ['同一司机并发接两笔订单只有一笔成功', async () => {
    const [a, b] = await Promise.all([create({ idempotentKey: randomUUID() }, passenger),
      create({ idempotentKey: randomUUID() }, other)])
    const orders = [expectSuccess(a, '下单一'), expectSuccess(b, '下单二')]
    expectSuccess(await request('PUT', '/api/driver/status', { status: 1 }, driver), '司机上线')
    const results = await Promise.all(orders.map(order => request('POST',
      '/api/driver/order/' + order.id + '/accept', null, driver)))
    assert.deepEqual(results.map(response => response.status).sort(), [200, 400])
    const winner = results.findIndex(response => response.status === 200)
    const token = winner === 0 ? passenger : other
    expectSuccess(await request('PUT', '/api/order/' + orders[winner].id + '/cancel',
      { reason: '完成并发接单验收' }, token), '取消验收订单')
  }],
  ['活动和直接领券并发仍只发一张', async () => {
    const campaignId = Number(process.env.JIANGNAN_TEST_COUPON_CAMPAIGN)
    const couponId = Number(process.env.JIANGNAN_TEST_CAMPAIGN_COUPON)
    assert.ok(campaignId > 0 && couponId > 0, '需提供本次活动领券夹具')
    await Promise.all([
      request('POST', '/api/campaign/' + campaignId + '/claim', null, passenger),
      request('POST', '/api/campaign/' + campaignId + '/claim', null, passenger),
      request('POST', '/api/coupon/claim', { couponId }, passenger)
    ])
    const coupons = expectSuccess(await request('GET', '/api/coupon/my', null, passenger), '查询活动券')
    assert.equal(coupons.filter(coupon => coupon.couponId === couponId).length, 1)
    const listing = expectSuccess(await request('GET', '/api/coupon/list'), '查询券库存')
    assert.equal(listing.find(coupon => coupon.id === couponId).remainingStock, 3)
  }]
]

let passed = 0
for (const [name, run] of runs) {
  try {
    await run()
    passed++
    console.log('✅ ' + name)
  } catch (error) {
    console.log('❌ ' + name + ' ' + error.message)
  }
}
const failed = runs.length - passed
console.log('总计: ' + runs.length + ' | 通过: ' + passed + ' | 失败: ' + failed)
process.exitCode = failed ? 1 : 0
