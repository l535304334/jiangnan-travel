import { expect, it, vi } from 'vitest'
import { ElMessage } from 'element-plus'
import request from './request'

vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn() } }))

it.each([
  [4001, '最近一小时内已取消五次，请稍后再下单'],
  [403, '权限不足']
])('下单失败时区分业务限制和权限错误 %i', async (code, message) => {
  const error = { response: { status: 403, data: { code, message } } }
  await expect(request.post('/order/create', {}, {
    adapter: () => Promise.reject(error)
  })).rejects.toBe(error)
  expect(ElMessage.error).toHaveBeenLastCalledWith(message)
})
