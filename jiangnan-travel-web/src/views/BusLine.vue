<template>
  <div class="bus-page app-page" v-loading="loading">
    <!-- 城市筛选 -->
    <div class="city-filter app-card">
      <div class="city-swap">
        <el-select v-model="startCity" placeholder="出发城市" size="small" clearable @change="loadLines">
          <el-option v-for="c in cities" :key="c" :label="c" :value="c" />
        </el-select>
        <el-button :icon="Refresh" aria-label="交换城市" circle size="small" @click="swapCities" />
        <el-select v-model="endCity" placeholder="到达城市" size="small" clearable @change="loadLines">
          <el-option v-for="c in cities" :key="c" :label="c" :value="c" />
        </el-select>
      </div>
      <div class="plan-controls">
        <el-select v-model="preference" aria-label="班次偏好">
          <el-option label="票价最低" value="PRICE" />
          <el-option label="耗时最短" value="FAST" />
          <el-option label="最早发车" value="EARLY" />
        </el-select>
        <el-button type="primary" :loading="planning" :disabled="!startCity || !endCity || startCity === endCity"
                   @click="recommend">推荐班次</el-button>
      </div>
      <small v-if="!startCity || !endCity || startCity === endCity">选择两个不同的城市，即可比较有余票的直达班次。</small>
      <section v-if="plan" aria-label="班次建议" aria-live="polite" class="plan-result">
        <small>{{ sourceLabels[plan.mode] }} · {{ startCity }} → {{ endCity }}</small>
        <template v-if="plan.trip">
          <strong>{{ plan.trip.departTime }} → {{ plan.trip.arriveTime }}</strong>
          <div>{{ plan.trip.duration }} 分钟 · ¥{{ plan.trip.price }} · 余 {{ plan.trip.remaining }} 张</div>
          <small>按常规时刻表比较，余票以预订时为准。</small>
          <el-button plain @click="showDetail({ id: plan.trip.lineId })">查看时刻表</el-button>
        </template>
        <strong v-else>{{ plan.status === 'NO_ROUTE' ? '暂无直达线路' : '暂无可订班次' }}</strong>
        <details>
          <summary>查看查询依据</summary>
          <p v-for="step in plan.steps" :key="step">{{ step }}</p>
        </details>
      </section>
    </div>

    <el-button class="reservation-button" @click="showReservations">我的班次预订</el-button>

    <el-dialog v-model="reservationsVisible" title="我的班次预订" width="min(480px, 94vw)">
      <el-empty v-if="!recentReservations.length" description="暂无班次预订" />
      <ul v-else class="reservation-list">
        <li v-for="item in recentReservations" :key="item.reservationId">
          <strong>{{ item.lineName }}</strong>
          <div>{{ item.departTime }} → {{ item.arriveTime }}</div>
          <span>预订号 {{ item.reservationId }} · {{ item.status === 1 ? '已预订' : '班次已停运' }}</span>
        </li>
      </ul>
    </el-dialog>

    <!-- 班线列表 -->
    <TransitionGroup name="list-fade" tag="div" class="line-list" v-if="lines.length > 0">
      <div class="card-list-item" v-for="line in lines" :key="line.id" @click="showDetail(line)">
        <div class="line-cities">
          <span class="city-name">{{ line.startCity }}</span>
          <span class="arrow">→</span>
          <span class="city-name">{{ line.endCity }}</span>
          <el-tag size="small" class="type-tag">{{ line.busTypeName }}</el-tag>
        </div>
        <div class="line-meta">
          <span class="line-name">{{ line.lineName }}</span>
          <span class="duration">{{ Math.floor(line.duration / 60) }}h{{ line.duration % 60 > 0 ? (line.duration % 60) + 'min' : '' }}</span>
        </div>
        <div class="line-footer">
          <span class="price">¥{{ line.price }}</span>
          <span class="distance">{{ line.distance }}km</span>
        </div>
      </div>
    </TransitionGroup>
    <el-empty v-else description="暂无班线" :image-size="60" />

    <!-- 班线详情弹窗（含时刻表） -->
    <el-dialog v-model="detailVisible" :title="currentLine?.lineName" width="92%" :close-on-click-modal="false">
      <div v-if="currentLine">
        <div class="detail-info">
          <div class="detail-row"><span>车型</span><span>{{ currentLine.busTypeName }}</span></div>
          <div class="detail-row"><span>时长</span><span>{{ Math.floor(currentLine.duration / 60) }}h{{ currentLine.duration % 60 }}min</span></div>
          <div class="detail-row"><span>里程</span><span>{{ currentLine.distance }}km</span></div>
          <div class="detail-row"><span>参考票价</span><span class="price">¥{{ currentLine.price }}</span></div>
        </div>
        <p class="schedule-title">时刻表</p>
        <div class="schedule-list" v-if="currentLine.schedules?.length">
          <div class="schedule-item" v-for="s in currentLine.schedules" :key="s.id">
            <div class="schedule-time">
              <span class="depart">{{ s.departTime }}</span>
              <span class="arrow">→</span>
              <span class="arrive">{{ s.arriveTime }}</span>
            </div>
            <div class="schedule-ticket">
              <span :class="{ 'low-ticket': s.remaining <= 5 }">{{ s.remaining }}张</span>
            </div>
            <el-button size="small" type="primary"
                       :disabled="s.remaining <= 0 || Boolean(s.reservationId)"
                       :loading="reservingId === s.id"
                       @click.stop="handleReserve(s)">
              {{ s.reservationId ? '已预订' : s.remaining <= 0 ? '无余位' : '免支付预订' }}
            </el-button>
          </div>
        </div>
        <div v-else class="empty-state"><el-empty description="暂无时刻表" /></div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted, watch } from 'vue'
import { ElButton, ElDialog, ElEmpty, ElMessage, ElOption, ElSelect, ElTag } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { busApi } from '@/api/bus'

const cities = ['南昌', '九江', '赣州', '景德镇', '吉安', '上饶', '抚州', '宜春', '鹰潭', '萍乡', '新余']
const startCity = ref('')
const endCity = ref('')
const loading = ref(true)
const lines = ref([])
const preference = ref('PRICE')
const planning = ref(false)
const plan = ref(null)
const sourceLabels = { LOCAL: '本地规则', MODEL: '模型规划', FALLBACK: '模型未完成，已改用本地规则' }
let planVersion = 0
let listVersion = 0

function clearPlan() {
  planVersion++
  plan.value = null
  planning.value = false
}

watch([startCity, endCity, preference], clearPlan)

async function recommend() {
  clearPlan()
  const version = planVersion
  planning.value = true
  try {
    const res = await busApi.plan({ startCity: startCity.value, endCity: endCity.value, preference: preference.value })
    if (version === planVersion) plan.value = res.data
  } catch {
    // 请求拦截器显示失败原因。
  } finally {
    if (version === planVersion) planning.value = false
  }
}

const detailVisible = ref(false)
const currentLine = ref(null)
const reservationsVisible = ref(false)
const recentReservations = ref([])
const reservingId = ref(0)
let detailRequest = 0
const successfulReservations = new Map()

onMounted(() => loadLines())

async function loadLines() {
  const version = ++listVersion
  loading.value = true
  try {
    const res = await busApi.listLines(startCity.value, endCity.value)
    if (version === listVersion) lines.value = res.data || []
  } catch (e) {
    if (version === listVersion) lines.value = []
  } finally {
    if (version === listVersion) loading.value = false
  }
}

function swapCities() {
  const tmp = startCity.value
  startCity.value = endCity.value
  endCity.value = tmp
  loadLines()
}

async function showDetail(line) {
  const requestId = ++detailRequest
  try {
    const res = await busApi.lineDetail(line.id)
    if (requestId !== detailRequest) return
    for (const schedule of res.data.schedules || []) {
      applyReservation(schedule, successfulReservations.get(schedule.id))
    }
    currentLine.value = res.data
    detailVisible.value = true
  } catch (e) {
    ElMessage.error('加载详情失败')
  }
}

async function showReservations() {
  try {
    recentReservations.value = (await busApi.reservations()).data || []
    reservationsVisible.value = true
  } catch {
    // 请求拦截器显示失败原因。
  }
}

async function handleReserve(schedule) {
  if (reservingId.value) return
  reservingId.value = schedule.id
  try {
    const res = await busApi.reserve(schedule.id)
    clearPlan()
    successfulReservations.set(schedule.id, res.data)
    const visible = currentLine.value?.schedules?.find(item => item.id === schedule.id)
    applyReservation(visible, res.data)
    ElMessage.success('预订成功，预订号 ' + res.data.reservationId)
  } catch (e) {
    // 错误已由响应拦截器处理
  } finally {
    reservingId.value = 0
  }
}
function applyReservation(schedule, reservation) {
  if (!schedule || !reservation) return
  schedule.remaining = Math.min(schedule.remaining, reservation.remaining)
  schedule.reservationId = reservation.reservationId
}
</script>

<style scoped>
.bus-page { min-height: calc(100vh - 120px); }

.reservation-button { margin-bottom: 12px; }
.reservation-list { padding-left: 20px; }
.reservation-list li { margin-bottom: 12px; }

.city-filter { margin-bottom: 12px; }
.city-swap { display: flex; align-items: center; gap: 8px; }
.city-swap :deep(.el-select) { flex: 1; }
.plan-controls { display: flex; gap: 12px; margin: 14px 0 6px; }
.plan-controls :deep(.el-select) { flex: 1; }
.city-filter small { color: var(--color-text-muted); }
.plan-result { display: grid; gap: 8px; padding-top: 14px; }
.plan-result strong { font-size: 1.2rem; font-variant-numeric: tabular-nums; }
.plan-result details { font-size: .85rem; line-height: 1.6; }
.plan-result summary { cursor: pointer; color: var(--color-primary); }

.line-list { display: flex; flex-direction: column; gap: 10px; }
.line-cities { display: flex; align-items: center; gap: 8px; margin-bottom: 6px; }
.city-name { font-size: 1rem; font-weight: 600; }
.arrow { color: var(--color-text-muted); font-size: 0.9rem; }
.type-tag { margin-left: auto; }
.line-meta { display: flex; justify-content: space-between; font-size: 0.82rem; color: var(--color-text-muted); }
.line-footer { display: flex; justify-content: space-between; align-items: center; margin-top: 8px; }
.price { font-size: 1.15rem; font-weight: 700; color: var(--color-primary); }
.distance { font-size: 0.78rem; color: var(--color-text-muted); }

.detail-info { background: #f9f9f9; border-radius: 10px; padding: 12px; margin-bottom: 12px; }
.detail-row { display: flex; justify-content: space-between; padding: 4px 0; font-size: 0.85rem; }
.schedule-title { font-size: 0.9rem; font-weight: 600; margin: 0 0 8px; }
.schedule-list { display: flex; flex-direction: column; gap: 8px; }
.schedule-item {
  display: flex; align-items: center; justify-content: space-between;
  padding: 10px 12px; background: #f9f9f9; border-radius: 8px;
}
.schedule-time { display: flex; align-items: center; gap: 6px; }
.depart, .arrive { font-weight: 600; font-size: 0.9rem; }
.schedule-time .arrow { font-size: 0.75rem; }
.schedule-ticket { font-size: 0.82rem; }
.low-ticket { color: #f44336; font-weight: 600; }
</style>
