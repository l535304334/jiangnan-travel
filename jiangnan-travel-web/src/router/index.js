import { createRouter, createWebHistory, START_LOCATION } from 'vue-router'
import { ElMessage } from 'element-plus'

import { clearLegacyCredentials, clearSession, sessions, validSession } from '@/stores/session'

function clearLegacyPaymentPasswords() {
  try {
    const storage = window.localStorage
    for (let index = storage.length - 1; index >= 0; index--) {
      const key = storage.key(index)
      if (key && /^payment_pwd_[0-9]+$/.test(key)) {
        storage.removeItem(key)
      }
    }
  } catch {
    console.warn('无法清理旧版支付密码')
  }
}

const routes = [
  {
    path: '/',
    component: () => import('@/views/Layout.vue'),
    redirect: '/home',
    meta: { requiresAuth: 'user' },
    children: [
      { path: 'home', name: 'Home', component: () => import('@/views/Home.vue'), meta: { title: '首页' } },
      { path: 'order-create', name: 'OrderCreate', component: () => import('@/views/OrderCreate.vue'), meta: { title: '下单' } },
      { path: 'order-list', name: 'OrderList', component: () => import('@/views/OrderList.vue'), meta: { title: '订单' } },
      { path: 'order/:id', name: 'OrderDetail', component: () => import('@/views/OrderDetail.vue'), meta: { title: '订单详情' } },
      { path: 'order/:id/review', name: 'OrderReview', component: () => import('@/views/ReviewOrder.vue'), meta: { title: '评价订单' } },
      { path: 'invoice-center', name: 'InvoiceCenter', component: () => import('@/views/InvoiceCenter.vue'), meta: { title: '发票中心' } },
      { path: 'bus-line', name: 'BusLine', component: () => import('@/views/BusLine.vue'), meta: { title: '城际班线' } },
      { path: 'trip/:id', name: 'TripTracking', component: () => import('@/views/TripTracking.vue'), meta: { title: '行程追踪' } },
      { path: 'address', name: 'AddressManage', component: () => import('@/views/AddressManage.vue'), meta: { title: '收藏地址' } },
      { path: 'coupon', name: 'CouponCenter', component: () => import('@/views/CouponCenter.vue'), meta: { title: '优惠券' } },
      { path: 'profile', name: 'Profile', component: () => import('@/views/Profile.vue'), meta: { title: '我的' } },
      { path: 'security-settings', name: 'SecuritySettings', component: () => import('@/views/SecuritySettings.vue'), meta: { title: '安全设置' } },
      { path: 'about-company', name: 'AboutCompany', component: () => import('@/views/AboutCompany.vue'), meta: { title: '关于江南出行' } },
      { path: 'message-center', name: 'MessageCenter', component: () => import('@/views/MessageCenter.vue'), meta: { title: '消息中心' } },
      { path: 'campaign-list', name: 'CampaignList', component: () => import('@/views/CampaignList.vue'), meta: { title: '活动中心' } },
      { path: 'campaign/:id', name: 'CampaignDetail', component: () => import('@/views/CampaignDetail.vue'), meta: { title: '活动详情' } },
      { path: 'vip-center', name: 'VipCenter', component: () => import('@/views/VipCenter.vue'), meta: { title: '会员中心' } },
      { path: 'landmark-explore', name: 'LandmarkExplore', component: () => import('@/views/LandmarkExplore.vue'), meta: { title: '发现' } },
      { path: 'ai-assistant', name: 'AiAssistant', component: () => import('@/views/AiAssistant.vue'), meta: { title: 'AI助手' } }
    ]
  },
  { path: '/login', name: 'Login', component: () => import('@/views/Login.vue'), meta: { title: '登录' } },
  { path: '/register', name: 'Register', component: () => import('@/views/Register.vue'), meta: { title: '注册' } },
  {
    path: '/driver',
    component: () => import('@/views/DriverLayout.vue'),
    redirect: '/driver/home',
    meta: { requiresAuth: 'driver' },
    children: [
      { path: 'home', name: 'DriverHome', component: () => import('@/views/DriverHome.vue'), meta: { title: '司机端' } },
      { path: 'order/:id', name: 'DriverOrder', component: () => import('@/views/DriverOrder.vue'), meta: { title: '订单详情' } },
      { path: 'earnings', name: 'DriverEarnings', component: () => import('@/views/DriverEarnings.vue'), meta: { title: '订单参考费用' } },
      { path: 'profile', name: 'DriverProfile', component: () => import('@/views/DriverProfile.vue'), meta: { title: '个人' } }
    ]
  },
  { path: '/driver/login', redirect: { name: 'Login', query: { role: 'driver' } } },
  {
    path: '/admin',
    component: () => import('@/views/AdminLayout.vue'),
    redirect: '/admin/dashboard',
    meta: { requiresAuth: 'admin' },
    children: [
      { path: 'dashboard', name: 'AdminDashboard', component: () => import('@/views/AdminDashboard.vue'), meta: { title: '管理后台' } },
      { path: 'users', name: 'AdminUsers', component: () => import('@/views/AdminUsers.vue'), meta: { title: '用户管理' } },
      { path: 'drivers', name: 'AdminDrivers', component: () => import('@/views/AdminDrivers.vue'), meta: { title: '司机审核' } },
      { path: 'orders', name: 'AdminOrders', component: () => import('@/views/AdminOrders.vue'), meta: { title: '订单监控' } },
      { path: 'alerts', name: 'AdminAlerts', component: () => import('@/views/AdminAlerts.vue'), meta: { title: '风控告警' } },
      { path: 'car-types', name: 'AdminCarTypes', component: () => import('@/views/AdminCarTypes.vue'), meta: { title: '定价管理' } },
      { path: 'campaigns', name: 'AdminCampaigns', component: () => import('@/views/AdminCampaigns.vue'), meta: { title: '活动管理' } },
      { path: 'vip-levels', name: 'AdminVipLevels', component: () => import('@/views/AdminVipLevels.vue'), meta: { title: 'VIP等级' } },
      { path: 'bus-lines', name: 'AdminBusLines', component: () => import('@/views/AdminBusLines.vue'), meta: { title: '班线管理' } },
      { path: 'profile', name: 'AdminProfile', component: () => import('@/views/AdminProfile.vue'), meta: { title: '个人资料' } }
    ]
  },
  { path: '/admin/login', redirect: { name: 'Login', query: { role: 'admin' } } },
  { path: '/orders', redirect: '/order-list' }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior() {
    return { top: 0 }
  }
})

router.beforeEach((to, from, next) => {
  if (from === START_LOCATION) {
    clearLegacyPaymentPasswords()
    clearLegacyCredentials()
  }

  // 设置页面标题
  if (to.meta.title) {
    document.title = `${to.meta.title} - 江南出行`
  }

  // 从匹配链上取鉴权要求（父路由声明，子路由自动继承）
  const required = to.matched.find(r => r.meta.requiresAuth)?.meta.requiresAuth
  if (!required) return next()

  if (!validSession(required)) {
    clearSession(required)
    ElMessage.warning('请登录对应账号')
    return next(sessions[required].loginPath)
  }
  next()
})

export default router
