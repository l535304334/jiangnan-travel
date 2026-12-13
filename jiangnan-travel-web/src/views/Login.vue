<template>
  <div class="login-page">
    <div class="card login-card">
      <div class="login-header">
        <h2>江南出行</h2>
        <p>智慧服务平台</p>
      </div>

      <div class="login-tabs">
        <span :class="{ active: role === 'user' }" @click="switchRole('user')">🧑 乘客登录</span>
        <span :class="{ active: role === 'driver' }" @click="switchRole('driver')">🚗 司机登录</span>
        <span :class="{ active: role === 'admin' }" @click="switchRole('admin')">🛡 管理员</span>
      </div>

      <!-- 乘客 -->
      <template v-if="role === 'user'">
        <div class="login-mode">
          <span :class="{ active: mode === 'password' }" @click="mode = 'password'">密码</span>
          <span v-if="smsAvailable" :class="{ active: mode === 'sms' }" @click="mode = 'sms'">验证码</span>
        </div>
        <p v-if="!smsAvailable" class="login-hint">验证码暂不可用，请使用密码登录。</p>
        <el-form ref="userFormRef" :model="form" :rules="userRules" @submit.prevent="handleLogin">
          <el-form-item prop="phone">
            <el-input v-model="form.phone" placeholder="手机号" :prefix-icon="Phone" maxlength="11" />
          </el-form-item>
          <el-form-item v-if="mode === 'sms'" prop="code">
            <el-input v-model="form.code" placeholder="验证码" :prefix-icon="Lock" maxlength="6">
              <template #append>
                <el-button :disabled="countdown > 0 || sending" @click="sendCode" class="code-btn btn-text" size="small">
                  {{ countdown > 0 ? `${countdown}s` : sending ? '...' : '获取' }}
                </el-button>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item v-if="mode === 'password'" prop="password">
            <el-input v-model="form.password" placeholder="密码" :prefix-icon="Lock" type="password" show-password />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" native-type="submit" class="login-btn" :loading="loading">登录</el-button>
          </el-form-item>
        </el-form>
      </template>

      <!-- 司机 -->
      <template v-if="role === 'driver'">
        <el-form ref="driverFormRef" :model="driverForm" :rules="driverRules" @submit.prevent="handleDriverLogin">
          <el-form-item prop="phone">
            <el-input v-model="driverForm.phone" placeholder="司机手机号" :prefix-icon="Phone" maxlength="11" />
          </el-form-item>
          <el-form-item prop="password">
            <el-input v-model="driverForm.password" placeholder="司机密码" :prefix-icon="Lock" type="password" autocomplete="current-password" show-password />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" native-type="submit" class="login-btn" :loading="loading">司机登录</el-button>
          </el-form-item>
        </el-form>
      </template>

      <!-- 管理员 -->
      <template v-if="role === 'admin'">
        <el-form ref="adminFormRef" :model="adminForm" :rules="adminRules" @submit.prevent="handleAdminLogin">
          <el-form-item prop="username">
            <el-input v-model="adminForm.username" placeholder="用户名" :prefix-icon="UserFilled" />
          </el-form-item>
          <el-form-item prop="password">
            <el-input v-model="adminForm.password" placeholder="密码" :prefix-icon="Lock" type="password" show-password />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" native-type="submit" class="login-btn" :loading="loading">管理员登录</el-button>
          </el-form-item>
        </el-form>
      </template>
    </div>

  </div>
</template>

<script setup>
import { ref, reactive, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Phone, Lock, UserFilled } from '@element-plus/icons-vue'
import { userApi } from '@/api/user'
import { driverApi } from '@/api/driver'
import { adminApi } from '@/api/admin'
import { saveSession } from '@/stores/session'
import { useUserStore } from '@/stores/user'
import { useSmsCode } from '@/composables/useSmsCode'
import { ElButton, ElForm, ElFormItem, ElInput, ElMessage } from 'element-plus'

const router = useRouter()
const userStore = useUserStore()

const loading = ref(false)
const withLoading = async (fn) => {
  if (loading.value) return
  loading.value = true
  try { return await fn() } finally { loading.value = false }
}
const route = useRoute()
const roleFromQuery = value => ['driver', 'admin'].includes(value) ? value : 'user'
const role = ref(roleFromQuery(route.query.role))
watch(() => route.query.role, value => { role.value = roleFromQuery(value) })
const mode = ref('password')

const form = reactive({ phone: '', code: '', password: '' })
const driverForm = reactive({ phone: '', password: '' })
const adminForm = reactive({ username: '', password: '' })

const userFormRef = ref(null)
const driverFormRef = ref(null)
const adminFormRef = ref(null)

// 统一短信验证码 composable（乘客模式）
const { sendCode, countdown, sending, available: smsAvailable } = useSmsCode(
  () => form.phone,
  { formRef: userFormRef }
)

// 表单验证规则
const phoneRule = { pattern: /^1[3-9]\d{9}$/, message: '请输入正确的手机号', trigger: 'blur' }
const userRules = {
  phone: [{ required: true, message: '请输入手机号', trigger: 'blur' }, phoneRule],
  code: [{ required: true, message: '请输入验证码', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}
const driverRules = {
  phone: [{ required: true, message: '请输入司机手机号', trigger: 'blur' }, phoneRule],
  password: userRules.password
}
const adminRules = {
  username: [{ required: true, message: '请输入管理员账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const switchRole = (r) => { role.value = r; loading.value = false }

const handleLogin = async () => {
  const valid = await userFormRef.value?.validate().catch(() => false)
  if (!valid) return
  await withLoading(async () => {
    try {
      const res = mode.value === 'password'
        ? await userApi.passwordLogin({ phone: form.phone, password: form.password })
        : await userApi.login({ phone: form.phone, code: form.code })
      userStore.setSession(res.data)
      ElMessage.success(`欢迎, ${res.data.nickname || '用户'}`)
      router.push('/home')
    } catch {
      ElMessage.error('登录失败')
    }
  })
}

const handleDriverLogin = async () => {
  const valid = await driverFormRef.value?.validate().catch(() => false)
  if (!valid) return
  await withLoading(async () => {
    try {
      const res = await driverApi.login(driverForm.phone, driverForm.password)
      saveSession('driver', res.data)
      ElMessage.success(`司机 ${res.data.nickname} 登录成功`)
      router.push('/driver/home')
    } catch {
      ElMessage.error('司机登录失败')
    }
  })
}

const handleAdminLogin = async () => {
  const valid = await adminFormRef.value?.validate().catch(() => false)
  if (!valid) return
  await withLoading(async () => {
    try {
      const res = await adminApi.login(adminForm.username, adminForm.password)
      saveSession('admin', {
        ...res.data,
        name: res.data.nickname || adminForm.username
      })
      ElMessage.success('管理员登录成功')
      router.push('/admin/dashboard')
    } catch {
      ElMessage.error('管理员登录失败')
    }
  })
}

</script>

<style scoped>
.login-page {
  min-height: 100vh; display: flex; flex-direction: column;
  align-items: center; justify-content: center;
  background: linear-gradient(135deg, var(--color-primary-bg) 0%, var(--color-bg) 50%, var(--color-accent-light) 100%);
  padding: 20px; gap: 20px;
}
.login-card { width: 100%; max-width: 400px; }
.login-header { text-align: center; margin-bottom: 20px; }
.login-header h2 { font-size: 1.5rem; color: var(--color-primary-dark); font-weight: 700; letter-spacing: 4px; }
.login-header p { color: var(--color-text-muted); margin-top: 4px; font-size: 0.85rem; }

.login-tabs { display: flex; margin-bottom: 16px; border-radius: 8px; overflow: hidden; border: 1px solid var(--color-primary); }
.login-tabs span {
  flex: 1; text-align: center; padding: 10px 4px; cursor: pointer; font-size: 0.82rem;
  color: var(--color-primary); transition: 0.2s; background: #fff;
}
.login-tabs span.active { background: var(--color-primary); color: #fff; }

.login-mode { display: flex; justify-content: center; gap: 20px; margin-bottom: 16px; }
.login-mode span { cursor: pointer; font-size: 0.85rem; color: var(--color-text-muted); padding-bottom: 4px; }
.login-mode span.active { color: var(--color-primary); border-bottom: 2px solid var(--color-primary); }

.login-hint { margin: 0 0 12px; color: var(--color-text-secondary); font-size: 0.85rem; }
.login-btn { width: 100%; }

@media (max-width: 360px) { .login-card { padding: 24px 16px; } }
</style>
