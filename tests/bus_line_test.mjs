import assert from 'node:assert/strict'
import { expectSuccess, getToken, request, TEST_ADMIN, TEST_ADMIN_PASSWORD, TEST_OTHER_PASSENGER } from './test-helper.mjs'

const lineId = Number(process.env.JIANGNAN_TEST_BUS_LINE)
const scheduleId = Number(process.env.JIANGNAN_TEST_BUS_SCHEDULE)
assert.ok(lineId > 0 && scheduleId > 0, '需要专用的一座班次')
const first = await getToken()
const second = await getToken(TEST_OTHER_PASSENGER)
const path = '/api/bus-line/' + lineId
const reserve = token => request('POST', '/api/bus-line/reserve', { scheduleId }, token)
const before = expectSuccess(await request('GET', path), '班线详情')
assert.equal(before.schedules.find(schedule => schedule.id === scheduleId).remaining, 1)

const attempts = await Promise.all([reserve(first), reserve(first), reserve(second)])
const winner = attempts[2].status === 200 ? second : first
const loser = winner === first ? second : first
assert.equal(attempts.filter(a => a.status === 200).length, winner === first ? 2 : 1)
assert.ok(attempts.filter(a => a.status !== 200).every(a => a.status === 400))
const original = attempts.find(a => a.status === 200).body.data
assert.ok(original.reservationId)
assert.equal(original.remaining, 0)
console.log('✅ 并发预订只有一名乘客占用最后一个座位')

const replay = expectSuccess(await reserve(winner), '重试预订')
assert.equal(replay.reservationId, original.reservationId)
assert.equal(replay.remaining, 0)
assert.equal((await reserve(loser)).status, 400)
console.log('✅ 重试返回原预订，库存为零时其他乘客无法预订')

const mine = expectSuccess(await request('GET', path, null, winner), '读取自己的预订')
const foreign = expectSuccess(await request('GET', path, null, loser), '读取班次余位')
assert.equal(mine.schedules.find(schedule => schedule.id === scheduleId).reservationId, original.reservationId)
assert.equal(foreign.schedules.find(schedule => schedule.id === scheduleId).reservationId ?? null, null)
assert.equal((await reserve(null)).status, 401)
console.log('✅ 重载可读自己的预订，其他乘客不读取预订标识')
const admin = expectSuccess(await request('POST', '/api/admin/login',
  { username: TEST_ADMIN, password: TEST_ADMIN_PASSWORD }), '管理端登录').token
const change = await request('PUT', '/api/admin/bus/schedules/' + scheduleId,
  { lineId, departTime: '12:00:00', arriveTime: '13:00:00', ticketCount: 1, status: 1 }, admin)
assert.equal(change.status, 400)
const changeLine = await request('PUT', path.replace('/api/bus-line/', '/api/admin/bus-lines/'),
  { lineName: '调整后的测试班线', startCity: '赣州', endCity: '九江', price: 23, duration: 60 }, admin)
assert.equal(changeLine.status, 400)
expectSuccess(await request('DELETE', '/api/admin/bus/schedules/' + scheduleId, null, admin), '停运班次')
const historical = expectSuccess(await request('GET', '/api/bus-line/reservations', null, winner), '查历史预订')
const seen = historical.find(item => item.reservationId === original.reservationId)
assert.equal(seen?.status, 0)
assert.match(seen?.departTime, /^08:00/)
const otherHistory = expectSuccess(await request('GET', '/api/bus-line/reservations', null, loser), '查他人会话的预订')
assert.ok(!otherHistory.some(item => item.reservationId === original.reservationId))
console.log('✅ 已有预订时不可改班次时间，停运后乘客本人仍可查询历史')
console.log('总计: 4 | 通过: 4 | 失败: 0')
