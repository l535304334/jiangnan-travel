<template>
  <div class="coupon-center app-page">
    <div class="tabs app-card">
      <span
        v-for="tab in tabs"
        :key="tab.key"
        class="tab-item"
        :class="{ active: activeTab === tab.key }"
        @click="activeTab = tab.key"
      >{{ tab.label }}</span>
    </div>

    <div class="section app-section" v-if="activeTab === 'available'">
      <h4 class="app-section-title">可领取优惠券</h4>
      <div class="coupon-card app-card" v-for="item in availableCoupons" :key="item.id">
        <div class="coupon-left">
          <div class="coupon-amount">¥{{ item.discount }}</div>
          <div class="coupon-condition">满{{ item.threshold }}可用</div>
        </div>
        <div class="coupon-right">
          <div class="coupon-name">{{ item.name }}</div>
          <div class="coupon-expire">{{ item.validDays ? `有效期${item.validDays}天` : '不限有效期' }}</div>
          <el-button v-if="claimedCouponIds.has(item.id)" size="small" disabled>已领取</el-button>
          <el-button v-else size="small" type="primary" @click="handleClaim(item.id)">立即领取</el-button>
        </div>
      </div>
    </div>

    <div class="section app-section" v-if="activeTab === 'used' || activeTab === 'expired'">
      <div class="my-coupon app-card" v-for="item in filteredMyCoupons" :key="item.id">
        <span class="my-coupon-name">{{ item.name }}</span>
        <span class="my-coupon-amount">¥{{ item.amount }}</span>
      </div>
      <el-empty v-if="!filteredMyCoupons.length" description="暂无数据" />
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { couponApi } from '@/api/coupon'
import { ElButton, ElEmpty, ElMessage } from 'element-plus'

const activeTab = ref('available')
const availableCoupons = ref([])
const myCoupons = ref([])

const tabs = [
  { key: 'available', label: '可用' },
  { key: 'used', label: '已使用' },
  { key: 'expired', label: '已过期' }
]

const claimedCouponIds = computed(() => {
  const ids = new Set()
  myCoupons.value.forEach(c => {
    if (c.couponId) ids.add(c.couponId)
    if (c.id) ids.add(c.id)
  })
  return ids
})

const filteredMyCoupons = computed(() => {
  return myCoupons.value.filter(c => c.status === activeTab.value)
})

onMounted(async () => {
  try {
    const [listRes, myRes] = await Promise.all([couponApi.list(), couponApi.myCoupons()])
    availableCoupons.value = listRes.data || []
    myCoupons.value = myRes.data || []
  } catch (e) {
    if (e?.message) ElMessage.error(e.message)
  }
})

const handleClaim = async (couponId) => {
  try {
    await couponApi.claim(couponId)
    ElMessage.success('领取成功')
    availableCoupons.value = availableCoupons.value.filter(c => c.id !== couponId)
  } catch (e) {
    if (e?.message) ElMessage.error(e.message)
  }
}
</script>

<style scoped>
.tabs {
  display: flex;
  margin-bottom: 16px;
  padding: 4px;
}
.tab-item {
  flex: 1;
  text-align: center;
  padding: 10px 0;
  font-size: 0.85rem;
  color: var(--color-text-secondary);
  cursor: pointer;
  border-bottom: 2px solid transparent;
  transition: all 0.2s;
}
.tab-item.active {
  color: var(--color-primary);
  border-bottom-color: var(--color-primary);
  font-weight: 600;
}
.coupon-card {
  margin-bottom: 10px;
  display: flex;
  overflow: hidden;
}
.coupon-left {
  width: 90px;
  background: var(--color-accent);
  color: #fff;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 12px 8px;
}
.coupon-amount {
  font-size: 1.4rem;
  font-weight: 700;
}
.coupon-condition {
  font-size: 0.7rem;
  opacity: 0.9;
}
.coupon-right {
  flex: 1;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.coupon-name {
  font-weight: 600;
  font-size: 0.9rem;
}
.coupon-expire {
  font-size: 0.75rem;
  color: var(--color-text-muted);
}
.my-coupon {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.my-coupon-name {
  font-size: 0.9rem;
}
.my-coupon-amount {
  font-weight: 600;
  color: var(--color-accent-dark);
}
</style>
