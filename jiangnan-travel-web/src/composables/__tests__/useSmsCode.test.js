import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { createApp, ref } from 'vue'
import { useSmsCode } from '../useSmsCode.js'

const testPhone = '13' + '0'.repeat(9)
vi.mock('element-plus', () => ({
  ElMessage: {
    success: vi.fn(),
    error: vi.fn(),
    warning: vi.fn()
  }
}))

// Mock user API
vi.mock('@/api/user', () => ({
  userApi: {
    smsStatus: vi.fn(),
    sendCode: vi.fn()
  }
}))

import { ElMessage } from 'element-plus'
import { userApi } from '@/api/user'

let app
async function mountSmsCode(phone) {
  let context
  app = createApp({ setup: () => {
    context = useSmsCode(phone)
    return () => null
  } })
  app.mount(document.createElement('div'))
  await Promise.resolve()
  return context
}

describe('useSmsCode', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.resetAllMocks()
    userApi.smsStatus.mockResolvedValue({ data: { available: true } })
  })

  afterEach(() => {
    app?.unmount()
    vi.useRealTimers()
  })

  it('短信未配置时不可发送', async () => {
    userApi.smsStatus.mockResolvedValue({ data: { available: false } })
    const { sendCode, available } = await mountSmsCode(ref(testPhone))
    await sendCode()
    expect(available.value).toBe(false)
    expect(userApi.sendCode).not.toHaveBeenCalled()
  })

  it('手机号格式正确时调用 API 发送验证码', async () => {
    const phoneRef = ref(testPhone)
    const { sendCode, sending } = await mountSmsCode(phoneRef)

    userApi.sendCode.mockResolvedValue({ code: 200 })
    await sendCode()

    expect(userApi.sendCode).toHaveBeenCalledWith(testPhone)
    expect(ElMessage.success).toHaveBeenCalledWith('验证码已发送')
    expect(sending.value).toBe(false)
  })

  it('手机号格式错误时提示且不调用 API', async () => {
    const phoneRef = ref('12345')
    const { sendCode } = await mountSmsCode(phoneRef)

    await sendCode()

    expect(ElMessage.warning).toHaveBeenCalledWith('手机号不正确')
    expect(userApi.sendCode).not.toHaveBeenCalled()
  })

  it('发送成功后启动 60 秒倒计时', async () => {
    const phoneRef = ref(testPhone)
    const { sendCode, countdown } = await mountSmsCode(phoneRef)

    userApi.sendCode.mockResolvedValue({ code: 200 })
    await sendCode()

    expect(countdown.value).toBe(60)

    vi.advanceTimersByTime(1000)
    expect(countdown.value).toBe(59)

    vi.advanceTimersByTime(59000)
    expect(countdown.value).toBe(0) // 倒计时结束
  })

  it('函数式 phoneRef 也能正确获取手机号', async () => {
    const phone = testPhone
    const phoneFn = () => phone
    const { sendCode } = await mountSmsCode(phoneFn)

    userApi.sendCode.mockResolvedValue({ code: 200 })
    await sendCode()

    expect(userApi.sendCode).toHaveBeenCalledWith(testPhone)
  })

  it('发送失败时提示错误且不启动倒计时', async () => {
    const phoneRef = ref(testPhone)
    const { sendCode, countdown } = await mountSmsCode(phoneRef)

    userApi.sendCode.mockRejectedValue(new Error('网络错误'))
    await sendCode()

    expect(ElMessage.error).toHaveBeenCalledWith('验证码发送失败，请稍后重试')
    expect(countdown.value).toBe(0)
  })

  it('sending 状态在调用期间为 true', async () => {
    const phoneRef = ref(testPhone)
    const { sendCode, sending } = await mountSmsCode(phoneRef)

    let resolvePromise
    userApi.sendCode.mockImplementation(() => new Promise(resolve => { resolvePromise = resolve }))

    const promise = sendCode()
    expect(sending.value).toBe(true) // 调用期间 sending 为 true

    resolvePromise({ code: 200 })
    await promise

    expect(sending.value).toBe(false) // 完成后 sending 恢复 false
  })
})
