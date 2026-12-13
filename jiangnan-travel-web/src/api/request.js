import axios from 'axios'
import { ElMessage } from 'element-plus'
import { clearSession, sessions } from '@/stores/session'

function requestRole(config) {
  return Object.keys(sessions).find(role => config?.authTokenKey === sessions[role].tokenKey)
    || (config?.url?.startsWith('/admin/') ? 'admin' : 'user')
}

const publicAuthPaths = new Set(['/user/login', '/user/login-password', '/user/send-code',
  '/user/register', '/driver/login', '/admin/login', '/user/sms-status'])


const request = axios.create({
  baseURL: '/api',
  timeout: 15000
})

// 由角色头选择浏览器会话，记下发起请求时的会话标识。
request.interceptors.request.use(
  config => {
    const role = requestRole(config)
    config.headers['X-Jiangnan-Role'] = role
    config.sentSession = publicAuthPaths.has(config.url) ? null : localStorage.getItem(sessions[role].tokenKey)
    return config
  },
  error => Promise.reject(error)
)

// 响应拦截器：统一错误处理
request.interceptors.response.use(
  response => {
    const body = response.data
    // 业务错误统一 reject，让调用方 catch 处理
    if (body.code !== 200) {
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(body)
    }
    return body
  },
  error => {
    // 超时处理
    if (error.code === 'ECONNABORTED') {
      ElMessage.error('请求超时，请检查网络')
      return Promise.reject(error)
    }
    const status = error.response?.status
    if (status === 401) {
      const role = requestRole(error.config)
      if (error.config?.sentSession && error.config.sentSession === localStorage.getItem(sessions[role].tokenKey)) {
        clearSession(role)
        const path = window.location.pathname
        const currentRole = path.startsWith('/admin/') ? 'admin' : path.startsWith('/driver/') ? 'driver' : 'user'
        if (role === currentRole && path !== '/login') window.location.assign(sessions[role].loginPath)
        ElMessage.error('登录已过期，请重新登录')
      } else {
        ElMessage.error(error.response?.data?.message || '未登录或登录凭据无效')
      }
    } else if (status === 403) {
      ElMessage.error(error.response?.data?.message || '权限不足')
    } else if (status === 400) {
      ElMessage.error(error.response?.data?.message || '请求参数错误')
    } else if (status >= 500) {
      ElMessage.error('服务器繁忙，请稍后重试')
    } else {
      ElMessage.error(error.response?.data?.message || '网络请求失败')
    }
    return Promise.reject(error)
  }
)

export async function logoutSession(role) {
  const { tokenKey } = sessions[role]
  const token = localStorage.getItem(tokenKey)
  if (!token) {
    clearSession(role)
    return true
  }
  try {
    await request.post('/session/logout', null, { authTokenKey: tokenKey })
  } catch (error) {
    if (error.response?.status !== 401) throw error
  }
  const current = localStorage.getItem(tokenKey)
  if (current && token !== current) return false
  clearSession(role)
  return true
}

export default request
