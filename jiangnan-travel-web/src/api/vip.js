import request from './request'

export const vipApi = {
  levels() {
    return request.get('/vip/levels')
  },
  myVip() {
    return request.get('/vip/my')
  }
}
