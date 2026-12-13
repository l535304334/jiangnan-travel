import { orderApi } from '@/api/order'
import { afterEach, describe, expect, it, vi } from 'vitest'
import router from './index'

afterEach(() => {
  vi.restoreAllMocks()
  localStorage.clear()
})

describe('支付功能下线', () => {
  it('移除支付和开票申请路由，保留历史发票中心', () => {
    expect(orderApi).not.toHaveProperty('pay')
    const paths = router.getRoutes().map(route => route.path)

    expect(paths).not.toContain('/payment/:id')
    expect(paths).not.toContain('/invoice-apply')
    expect(router.resolve('/invoice-center').name).toBe('InvoiceCenter')
  })

  it('首次导航时只清除旧版支付密码', async () => {
    vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
    localStorage.setItem('payment_pwd_12', '123456')
    localStorage.setItem('payment_pwd_34', '654321')
    localStorage.setItem('payment_pwd_preferences', 'kept')
    localStorage.setItem('payment_pwd_34_suffix', 'kept')
    localStorage.setItem('share_enabled', 'true')

    await router.push('/login')

    expect(localStorage.getItem('payment_pwd_12')).toBeNull()
    expect(localStorage.getItem('payment_pwd_34')).toBeNull()
    expect(localStorage.getItem('payment_pwd_preferences')).toBe('kept')
    expect(localStorage.getItem('payment_pwd_34_suffix')).toBe('kept')
    expect(localStorage.getItem('share_enabled')).toBe('true')
  })
})
