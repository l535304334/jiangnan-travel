import { defineStore } from 'pinia'
import { ref } from 'vue'

const parseSafe = (json, fallback) => {
  try { return JSON.parse(json) } catch { return fallback }
}

import { saveSession } from './session'

export const useUserStore = defineStore('user', () => {
  const userInfo = ref(parseSafe(localStorage.getItem('userInfo'), null))

  const setSession = data => {
    userInfo.value = saveSession('user', { ...data, id: data.id ?? data.userId })
  }

  const setUserInfo = (val) => {
    const { token: _token, ...profile } = val
    const user = { ...profile, id: profile.id ?? profile.userId }
    userInfo.value = user
    localStorage.setItem('userInfo', JSON.stringify(user))
  }

  const reset = () => {
    userInfo.value = null
  }

  return { userInfo, setSession, setUserInfo, reset }
})
