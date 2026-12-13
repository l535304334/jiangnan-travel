import { createApp, nextTick } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import ElementPlus from 'element-plus'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { orderApi } from '@/api/order'
import OrderDetail from './OrderDetail.vue'

vi.mock('@/api/order', () => ({ orderApi: { detail: vi.fn(), cancel: vi.fn() } }))
vi.mock('@/components/AmapView.vue', () => ({ default: { render: () => null } }))

const host = document.createElement('div')
let app

afterEach(() => {
  app?.unmount()
  host.remove()
})

async function showOrder(status) {
  const order = {
    id: 12, status, statusText: '订单状态示例', orderNo: 'JN00012',
    startAddress: '起点', endAddress: '终点', carTypeName: '快车',
    distance: 8000, duration: 1200, finalPrice: 20
  }
  orderApi.detail.mockResolvedValue({ data: order })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/order/:id', component: OrderDetail }]
  })
  await router.push('/order/12')
  app = createApp(OrderDetail).use(router).use(ElementPlus)
  document.body.append(host)
  app.mount(host)
  await nextTick()
  await nextTick()
  return [...host.querySelectorAll('button')].map(button => button.textContent.trim())
}

describe('订单详情的操作', () => {
  it('提交选定的取消原因', async () => {
    await showOrder(0)
    host.querySelector('button').click()
    await nextTick()
    const dialog = document.querySelector('.el-message-box')
    const option = [...dialog.querySelectorAll('label')].find(label => label.textContent.includes('误操作下单'))
    expect(option).toBeTruthy()
    option.querySelector('input').click()
    ;[...dialog.querySelectorAll('button')].find(button => button.textContent.includes('确认取消')).click()
    await vi.waitFor(() => expect(orderApi.cancel).toHaveBeenCalledWith(12, '误操作下单'))
  })

  it.each([0, 1, 2, 7, 9])('状态 %i 可取消', async status => {
    expect(await showOrder(status)).toContain('取消订单')
  })

  it.each([3, 5, 6, 8])('状态 %i 无取消操作', async status => {
    expect(await showOrder(status)).not.toContain('取消订单')
  })

  it('已完成订单保留评价和再次下单操作', async () => {
    expect(await showOrder(4)).toEqual(['评价', '再来一单'])
    expect(host.textContent).toContain('参考费用')
  })
})
