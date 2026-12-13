export const sessions = {
  user: { tokenKey: 'userSession', infoKey: 'userInfo', loginPath: '/login' },
  driver: { tokenKey: 'driverSession', infoKey: 'driverInfo', loginPath: '/driver/login' },
  admin: { tokenKey: 'adminSession', infoKey: 'adminInfo', loginPath: '/admin/login' }
}

export function validSession(role) {
  const value = localStorage.getItem(sessions[role].tokenKey)
  if (!value) return false
  const expires = Number(value.split(':')[1])
  return Number.isFinite(expires) && Date.now() < expires
}

export function saveSession(role, { sessionId, expiresAt, token, ...profile }) {
  const { tokenKey, infoKey } = sessions[role]
  localStorage.setItem(tokenKey, sessionId + ':' + expiresAt)
  localStorage.setItem(infoKey, JSON.stringify(profile))
  return profile
}

export function clearSession(role) {
  const { tokenKey, infoKey } = sessions[role]
  localStorage.removeItem(tokenKey)
  localStorage.removeItem(infoKey)
}

export function clearLegacyCredentials() {
  for (const key of ['token', 'driverToken', 'adminToken']) localStorage.removeItem(key)
  for (const { infoKey } of Object.values(sessions)) {
    try {
      const profile = JSON.parse(localStorage.getItem(infoKey))
      if (profile?.token) {
        delete profile.token
        localStorage.setItem(infoKey, JSON.stringify(profile))
      }
    } catch {
      localStorage.removeItem(infoKey)
    }
  }
  for (const [name, path] of [['token', '/'], ['token', '/ws'], ['driverSocketToken', '/ws/driver-location']]) {
    document.cookie = name + '=;Path=' + path + ';Max-Age=0;SameSite=Strict'
  }
}
