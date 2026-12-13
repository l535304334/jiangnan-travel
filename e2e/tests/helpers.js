const API_BASE = process.env.JIANGNAN_API_BASE || 'http://localhost:8080'

export async function apiRequest(method, path, body = null, token = null) {
  const headers = { 'Content-Type': 'application/json' }
  if (token) headers['Authorization'] = `Bearer ${token}`
  const res = await fetch(`${API_BASE}${path}`, {
    method,
    headers,
    body: body ? JSON.stringify(body) : null,
  })
  const text = await res.text()
  const bodyIsJson = res.headers.get('content-type')?.includes('application/json')
  return { status: res.status, body: text && bodyIsJson ? JSON.parse(text) : null }
}

export async function userLogin(phone = process.env.JIANGNAN_E2E_USER_PHONE, password = process.env.JIANGNAN_E2E_USER_PASSWORD) {
  const res = await apiRequest('POST', '/api/user/login-password', { phone, password })
  return res.body?.data
}

export async function driverLogin(phone = process.env.JIANGNAN_E2E_DRIVER_PHONE, password = process.env.JIANGNAN_E2E_DRIVER_PASSWORD) {
  const res = await apiRequest('POST', '/api/driver/login', { phone, password })
  return res.body?.data
}

export async function createOrder(userToken, overrides = {}) {
  const payload = {
    startAddress: '南昌八一广场',
    startLat: 28.6820,
    startLng: 115.8580,
    endAddress: '南昌西站',
    endLat: 28.6500,
    endLng: 115.9200,
    distance: 12000,
    duration: 1800,
    carTypeId: 1,
    idempotentKey: `e2e-${Date.now()}-${Math.random()}`,
    ...overrides,
  }
  const res = await apiRequest('POST', '/api/order/create', payload, userToken)
  return res.body?.data
}
