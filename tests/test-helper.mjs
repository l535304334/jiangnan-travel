import { setTimeout as delay } from 'node:timers/promises'

export const API_BASE = (process.env.JIANGNAN_API_BASE || 'http://localhost:8080').replace(/\/+$/, '')
export const TEST_PASSENGER = process.env.JIANGNAN_TEST_PASSENGER
export const TEST_OTHER_PASSENGER = process.env.JIANGNAN_TEST_OTHER_PASSENGER
export const TEST_PASSWORD = process.env.JIANGNAN_TEST_PASSWORD
export const TEST_ADMIN = process.env.JIANGNAN_TEST_ADMIN
export const TEST_ADMIN_PASSWORD = process.env.JIANGNAN_TEST_ADMIN_PASSWORD
export const TEST_DRIVER = process.env.JIANGNAN_TEST_DRIVER
export const TEST_DRIVER_PASSWORD = process.env.JIANGNAN_TEST_DRIVER_PASSWORD

export const TEST_TRIP = {
  startAddress: '南昌八一广场',
  startLat: 28.682,
  startLng: 115.858,
  endAddress: '南昌西站',
  endLat: 28.65,
  endLng: 115.92,
  distance: 12000,
  duration: 1800,
  carTypeId: 1
}

const requestIntervalMs = Number(process.env.JIANGNAN_TEST_REQUEST_INTERVAL_MS || 0)
let nextRequestAt = 0

export async function request(method, path, data = null, token = null) {
  if (requestIntervalMs > 0) {
    const now = Date.now()
    const requestAt = Math.max(now, nextRequestAt)
    nextRequestAt = requestAt + requestIntervalMs
    if (requestAt > now) await delay(requestAt - now)
  }

  const headers = { 'Content-Type': 'application/json' }
  if (token !== null) headers.Authorization = `Bearer ${token}`
  const res = await fetch(`${API_BASE}${path}`, {
    method,
    headers,
    body: data === null ? null : JSON.stringify(data)
  })
  const text = await res.text()
  let body
  try {
    body = text ? JSON.parse(text) : null
  } catch {
    throw new Error('响应不是有效 JSON，HTTP ' + res.status)
  }
  return { status: res.status, body }
}

export function expectSuccess({ status, body }, operation) {
  if (status !== 200 || body?.code !== 200) {
    throw new Error(`${operation} → HTTP ${status}, code ${body?.code ?? '-'}`)
  }
  return body.data
}

export async function getToken(phone = TEST_PASSENGER, password = TEST_PASSWORD) {
  const login = await request('POST', '/api/user/login-password', { phone, password })
  const data = expectSuccess(login, '测试乘客登录')
  if (!data?.token) throw new Error('测试乘客登录未返回令牌')
  return data.token
}

export async function test(name, method, path, data, token, expectStatus, expectCode) {
  const { status, body } = await request(method, path, data, token)
  const ok = status === expectStatus && (expectCode === undefined || body?.code === expectCode)
  return { name, status, expected: expectStatus, code: body?.code, ok }
}
