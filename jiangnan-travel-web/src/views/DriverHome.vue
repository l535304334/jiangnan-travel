<template>
  <div class="driver-home app-page">
    <el-row :gutter="12">
      <el-col :span="8" v-for="s in stats" :key="s.label">
        <div class="card-stat">
          <div class="card-stat-value">{{ s.value }}</div>
          <div class="card-stat-label">{{ s.label }}</div>
        </div>
      </el-col>
    </el-row>

    <div class="app-section">
      <h4 class="app-section-title">我的进行中订单</h4>
      <TransitionGroup name="list-fade" tag="div" v-if="pendingOrders.length" class="order-list">
        <router-link v-for="o in pendingOrders" :key="o.id" class="app-list-item" :to="`/driver/order/${o.id}`">
          <div class="order-route">{{ o.startAddress }} → {{ o.endAddress }}</div>
          <div class="order-info">¥{{ o.finalPrice ?? '0' }} · {{ o.distance ? (o.distance/1000).toFixed(1) + ' km' : '---' }}</div>
        </router-link>
      </TransitionGroup>
      <el-empty v-else description="暂无进行中订单" />
    </div>

    <div class="app-section">
      <h4 class="app-section-title">附近待接订单</h4>
      <div v-for="order in nearbyOrders" :key="order.id" class="app-list-item nearby-order">
        <div>
          <div class="order-route">{{ order.startAddress }} → {{ order.endAddress }}</div>
          <div class="order-info">参考费用 ¥{{ order.finalPrice ?? '0' }}</div>
        </div>
        <el-button size="small" type="primary" :loading="acceptingId === order.id"
          :disabled="acceptingId !== null" @click="acceptNearby(order.id)">接单</el-button>
      </div>
      <el-empty v-if="!nearbyOrders.length" description="暂无附近待接订单" />
    </div>

    <div class="action-area">
      <el-button type="primary" size="large" class="start-btn" @click="startWork">
        开始接单
      </el-button>
      <el-button :loading="refreshing" @click="refreshOrders">刷新订单</el-button>
      <p class="location-note">
        <el-icon><Warning /></el-icon>
        接单期间将获取您的位置信息，请保持定位开启
      </p>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { driverApi } from '@/api/driver'
import { Warning } from '@element-plus/icons-vue'
import { ElButton, ElCol, ElEmpty, ElIcon, ElMessage, ElRow } from 'element-plus'

const stats = ref([
  { label: '在线时长', value: '0h' },
  { label: '完成订单', value: '0' },
  { label: '今日行程参考费用', value: '¥0' }
])

const router = useRouter()
const pendingOrders = ref([])
const nearbyOrders = ref([])
const acceptingId = ref(null)
const refreshing = ref(false)

const refreshOrders = async () => {
  if (refreshing.value) return
  refreshing.value = true
  try {
    const [profile, active] = await Promise.all([driverApi.getProfile(), driverApi.pendingOrders()])
    pendingOrders.value = active.data
    const { lat, lng, status } = profile.data
    nearbyOrders.value = status === 1 && Number.isFinite(lat) && Number.isFinite(lng)
      ? (await driverApi.nearbyOrders(lat, lng)).data
      : []
  } catch {
    nearbyOrders.value = []
  } finally {
    refreshing.value = false
  }
}

const loadHomeData = async () => {
  void refreshOrders()
  try {
    const { data } = await driverApi.earning()
    const mins = data.onlineMinutes || 0
    stats.value[0].value = mins >= 60 ? Math.floor(mins / 60) + 'h' + (mins % 60) + 'm' : mins + 'm'
    stats.value[1].value = (data.totalOrders || '0').toString()
    stats.value[2].value = '¥' + (data.todayEarnings || '0')
  } catch {}
}

const startWork = async () => {
  try {
    await driverApi.updateStatus(1)
    ElMessage.success('已开始接单')
    await refreshOrders()
    navigator.geolocation?.getCurrentPosition(async ({ coords }) => {
      try {
        await driverApi.updateLocation(coords.latitude, coords.longitude)
        await refreshOrders()
      } catch {}
    }, () => ElMessage.info('定位不可用，将尝试使用最近的已知位置'))
  } catch {}
}

const acceptNearby = async (id) => {
  if (acceptingId.value !== null) return
  acceptingId.value = id
  try {
    await driverApi.acceptOrder(id)
    await router.push('/driver/order/' + id)
  } catch {
    await refreshOrders()
  } finally {
    acceptingId.value = null
  }
}

onMounted(loadHomeData)
</script>

<style scoped>
.nearby-order { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
.order-route { font-weight: 600; margin-bottom: 4px; }
.order-info { color: var(--color-text-secondary); font-size: 0.85rem; }
.action-area { margin-top: 24px; text-align: center; }
.start-btn { width: 100%; }
.location-note {
  margin-top: 12px; font-size: 0.8rem; color: var(--color-text-muted);
  display: flex; align-items: center; justify-content: center; gap: 4px;
}
</style>
