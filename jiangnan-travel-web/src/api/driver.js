import request from './request'

const driverAuth = { authTokenKey: 'driverSession' }

export const driverApi = {
  login(phone, password) {
    return request.post('/driver/login', { phone, password }, driverAuth)
  },
  register(data) {
    return request.post('/driver/register', data)
  },
  updateStatus(status) {
    return request.put('/driver/status', { status }, driverAuth)
  },
  updateLocation(lat, lng) {
    return request.put('/driver/location', { lat, lng }, driverAuth)
  },
  getProfile() {
    return request.get('/driver/profile', driverAuth)
  },
  // 收入
  earning() {
    return request.get('/driver/earning', driverAuth)
  },
  weeklyEarning() {
    return request.get('/driver/earning/weekly', driverAuth)
  },
  // 订单
  nearbyOrders(lat, lng, limit = 20) {
    return request.get('/driver/order/nearby', { ...driverAuth, params: { lat, lng, limit } })
  },
  pendingOrders() {
    return request.get('/driver/order/pending', driverAuth)
  },
  orderHistory(status = 4, page = 1, pageSize = 20) {
    return request.get('/driver/order/history', { ...driverAuth, params: { status, page, pageSize } })
  },
  orderDetail(id) {
    return request.get(`/driver/order/${id}`, driverAuth)
  },
  acceptAssignment(id) {
    return request.post(`/order/${id}/accept-assignment`, null, driverAuth)
  },
  rejectAssignment(id) {
    return request.post(`/order/${id}/reject-assignment`, null, driverAuth)
  },
  acceptOrder(id) {
    return request.post(`/driver/order/${id}/accept`, null, driverAuth)
  },
  arriveOrder(id) {
    return request.put(`/driver/order/${id}/arrive`, null, driverAuth)
  },
  startTrip(id) {
    return request.put(`/driver/order/${id}/start`, null, driverAuth)
  },
  completeTrip(id) {
    return request.put(`/driver/order/${id}/complete`, null, driverAuth)
  }
}
