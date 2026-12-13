import { afterEach, describe, expect, it } from 'vitest'
import { clearLegacyCredentials, clearSession, saveSession, validSession } from './session'

const newSession = { sessionId: 'fixture', expiresAt: Date.now() + 60_000 }

afterEach(() => localStorage.clear())

describe('三端会话', () => {
  it('角色退出互不影响，浏览器存储只有非凭据的会话标识和资料', () => {
    saveSession('user', { ...newSession, nickname: '乘客' })
    saveSession('driver', { ...newSession, nickname: '司机' })
    saveSession('admin', { ...newSession, name: '管理员' })
    expect(JSON.parse(localStorage.getItem('driverInfo'))).toEqual({ nickname: '司机' })
    clearSession('driver')
    expect(validSession('driver')).toBe(false)
    expect(validSession('user')).toBe(true)
    expect(validSession('admin')).toBe(true)
    clearSession('admin')
    expect(validSession('admin')).toBe(false)
    expect(validSession('user')).toBe(true)
  })

  it('清理旧版存储的会话凭据', () => {
    localStorage.setItem('token', 'legacy')
    localStorage.setItem('driverInfo', JSON.stringify({ token: 'legacy', nickname: '司机' }))
    clearLegacyCredentials()
    expect(localStorage.getItem('token')).toBeNull()
    expect(JSON.parse(localStorage.getItem('driverInfo'))).toEqual({ nickname: '司机' })
  })
})
