import { test, expect } from '@playwright/test'
import { apiRequest, userLogin, driverLogin, createOrder } from './helpers.js'

const userPhone = process.env.JIANGNAN_E2E_USER_PHONE
const userPassword = process.env.JIANGNAN_E2E_USER_PASSWORD
const driverPhone = process.env.JIANGNAN_E2E_DRIVER_PHONE
const driverPassword = process.env.JIANGNAN_E2E_DRIVER_PASSWORD
const secondDriverPhone = process.env.JIANGNAN_E2E_SECOND_DRIVER_PHONE

test.beforeAll(() => {
  expect(userPhone && userPassword && driverPhone && driverPassword && secondDriverPhone,
    '请配置隔离测试的乘客和两名司机账号').toBeTruthy()
})

async function loginPassenger(page) {
  await page.goto('/login')
  await page.getByText('密码', { exact: true }).click()
  await page.getByPlaceholder('手机号', { exact: true }).fill(userPhone)
  await page.getByPlaceholder('密码', { exact: true }).fill(userPassword)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page).toHaveURL(/\/home$/)
}

async function loginDriver(page) {
  await page.goto('/login')
  await page.getByText('司机登录', { exact: false }).first().click()
  await page.getByPlaceholder('司机手机号').fill(driverPhone)
  await page.getByPlaceholder('司机密码').fill(driverPassword)
  await page.getByRole('button', { name: '司机登录', exact: true }).click()
  await expect(page).toHaveURL(/\/driver\/home$/)
}

test('乘客及司机可进入各自首页', async ({ page, browser }) => {
  await loginPassenger(page)
  await expect(page.getByText('欢迎使用江南出行')).toBeVisible()
  const context = await browser.newContext()
  try {
    const driverPage = await context.newPage()
    await loginDriver(driverPage)
    await expect(driverPage.getByRole('heading', { name: '附近待接订单' })).toBeVisible()
  } finally {
    await context.close()
  }
})

test('司机可免支付接单并完成行程，乘客可以评价', async ({ page, browser }) => {
  test.setTimeout(60_000)
  const user = await userLogin()
  const driver = await driverLogin()
  expect(user?.token).toBeTruthy()
  expect(driver?.token).toBeTruthy()
  expect((await apiRequest('PUT', '/api/driver/status', { status: 1 }, driver.token)).body.code).toBe(200)
  expect((await apiRequest('PUT', '/api/driver/location', { lat: 28.682, lng: 115.858 }, driver.token)).body.code).toBe(200)
  const startAddress = '八一广场 测试 ' + Date.now()
  const order = await createOrder(user.token, { startAddress })
  expect(order.status).toBe(0)

  const context = await browser.newContext()
  try {
    const driverPage = await context.newPage()
    await loginDriver(driverPage)
    const nearby = driverPage.locator('.nearby-order').filter({ hasText: startAddress })
    await nearby.getByRole('button', { name: '接单' }).click()
    await expect(driverPage).toHaveURL(new RegExp('/driver/order/' + order.id + '$'))
    await driverPage.getByRole('button', { name: '到达', exact: true }).click()
    await driverPage.getByRole('button', { name: '开始行程' }).click()
    await driverPage.getByRole('button', { name: '完成行程' }).click()
    await expect(driverPage.getByText('已完成', { exact: true })).toBeVisible()
    const bill = await apiRequest('GET', '/api/order/' + order.id + '/bill', null, user.token)
    expect(bill.status).toBe(200)
    expect(bill.body.data.orderId).toBe(order.id)
    expect(bill.body.data.totalAmount).toBe(order.finalPrice)

    await loginPassenger(page)
    await page.goto('/order/' + order.id)
    await expect(page.getByText('已完成', { exact: true })).toBeVisible()
    await expect(page.getByRole('button', { name: /支付|申请发票/ })).toHaveCount(0)
    await page.getByRole('button', { name: '评价', exact: true }).click()
    await page.locator('.el-rate__item').last().click()
    await page.getByRole('button', { name: '提交评价' }).click()
    await expect(page.getByText('评价成功', { exact: true })).toBeVisible()
  } finally {
    await context.close()
  }
})

test('并发接单只分配一次，旧支付入口失效', async () => {
  const user = await userLogin()
  const drivers = await Promise.all([driverLogin(), driverLogin(secondDriverPhone, process.env.JIANGNAN_E2E_SECOND_DRIVER_PASSWORD || driverPassword)])
  const profiles = await Promise.all(drivers.map(driver => apiRequest('GET', '/api/driver/profile', null, driver.token)))
  const ids = profiles.map(response => response.body.data.id)
  expect(new Set(ids).size).toBe(2)
  for (const driver of drivers) {
    expect((await apiRequest('PUT', '/api/driver/status', { status: 1 }, driver.token)).body.code).toBe(200)
  }
  const order = await createOrder(user.token)
  const results = await Promise.all(drivers.map(driver =>
    apiRequest('POST', '/api/driver/order/' + order.id + '/accept', null, driver.token)
  ))
  expect(results.map(result => result.body.code).sort((a, b) => a - b)).toEqual([200, 2002])
  const committed = await apiRequest('GET', '/api/order/' + order.id, null, user.token)
  expect(committed.body.data.driverId).toBe(ids[results.findIndex(result => result.body.code === 200)])
  expect(committed.body.data.status).toBe(1)
  expect((await apiRequest('PUT', '/api/order/' + order.id + '/cancel', { reason: '测试清理' }, user.token)).body.code).toBe(200)

  for (const [method, path] of [
    ['POST', '/api/payment/create'],
    ['POST', '/api/payment/callback'],
    ['GET', '/api/payment/list'],
    ['GET', '/api/payment/' + order.id],
    ['PUT', '/api/order/' + order.id + '/pay'],
    ['POST', '/api/vip/purchase'],
    ['POST', '/api/invoice/apply']
  ]) {
    expect((await apiRequest(method, path, null, user.token)).status, path).toBe(404)
  }
})


test('同浏览器的乘客和司机会话独立，退出撤销当前司机令牌', async ({ page }) => {
  await loginPassenger(page)
  await loginDriver(page)
  const cookie = (await page.context().cookies()).find(entry => entry.name === 'jn_driver')
  expect(cookie?.httpOnly).toBe(true)
  expect(cookie?.sameSite).toBe('Strict')
  expect(await page.evaluate(() => localStorage.getItem('driverToken'))).toBeNull()
  const token = cookie.value
  await page.goto('/driver/profile')
  await page.getByRole('button', { name: '退出登录', exact: true }).click()
  await expect(page).toHaveURL(/\/login\?role=driver$/)
  expect((await apiRequest('GET', '/api/driver/profile', null, token)).status).toBe(401)
  await page.goto('/home')
  await expect(page.getByText('欢迎使用江南出行')).toBeVisible()
})


test('订单实时订阅仅向乘客本人公开', async ({ page }) => {
  const passenger = await userLogin()
  const own = await createOrder(passenger.token)
  const other = await userLogin(process.env.JIANGNAN_E2E_OTHER_PHONE)
  const otherOrder = await createOrder(other.token)
  await loginPassenger(page)

  let signalReady
  const subscribed = new Promise(resolve => { signalReady = resolve })
  await page.exposeFunction('orderSubscriptionReady', signalReady)

  async function waitForOrderEvent(orderId) {
    return page.evaluate(id => new Promise(resolve => {
      const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:'
      const socket = new WebSocket(protocol + '//' + location.host + '/ws/order/' + id)
      const timeout = setTimeout(() => { socket.close(); resolve({ timeout: true }) }, 5000)
      socket.onclose = event => { clearTimeout(timeout); resolve({ code: event.code }) }
      socket.onmessage = event => {
        const update = JSON.parse(event.data)
        if (update.action === 'SUBSCRIBED') {
          window.orderSubscriptionReady()
          return
        }
        clearTimeout(timeout)
        socket.close()
        resolve(update)
      }
    }), orderId)
  }

  expect(await waitForOrderEvent(otherOrder.id)).toEqual({ code: 1008 })
  const event = waitForOrderEvent(own.id)
  const ready = await Promise.race([subscribed.then(() => true), event.then(() => false)])
  expect(ready).toBe(true)
  const driver = await driverLogin()
  expect((await apiRequest('PUT', '/api/driver/status', { status: 1 }, driver.token)).body.code).toBe(200)
  expect((await apiRequest('POST', '/api/driver/order/' + own.id + '/accept', null, driver.token)).body.code).toBe(200)
  expect(await event).toMatchObject({ orderId: own.id, action: 'ORDER_ACCEPTED' })
  expect((await apiRequest('PUT', '/api/order/' + own.id + '/cancel', { reason: '联调完成' }, passenger.token)).body.code).toBe(200)
})


test('乘客在手机宽度可完成无地图密钥的坐标路线下单', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await loginPassenger(page)
  await page.goto('/order-create')
  await page.getByPlaceholder('你在哪里上车？输入地名').fill('验收起点')
  await page.getByPlaceholder('你要去哪里？输入地名').fill('验收终点')
  await expect(page.getByRole('button', { name: '立即下单' })).toBeDisabled()
  await page.route('**/api/order/estimate', route => route.fulfill({
    status: 503, json: { code: 503, message: '暂时无法报价' }
  }), { times: 1 })
  await page.getByText('手动填坐标').click()
  for (const [field, value] of [['起点纬度', '28.682'], ['起点经度', '115.858'], ['终点纬度', '28.650'], ['终点经度', '115.920']]) {
    await page.getByLabel(field).fill(value)
  }
  await expect(page.getByText('直线估算', { exact: false }).first()).toBeVisible()
  const retry = page.getByRole('button', { name: '重新报价' })
  await expect(retry).toBeVisible()
  await expect(page.getByRole('button', { name: '立即下单' })).toBeDisabled()
  const quoteResponse = page.waitForResponse(res => res.url().endsWith('/api/order/estimate'))
  await retry.click()
  const quote = (await (await quoteResponse).json()).data
  const breakdown = page.locator('.estimate-section')
  await expect(breakdown.getByText('起步价', { exact: true })).toBeVisible()
  await expect(breakdown.getByText('时长费', { exact: true })).toBeVisible()
  await expect(breakdown.locator('.est-price')).toContainText('¥' + quote.estimateTotal.toFixed(2))
  const orderResponse = page.waitForResponse(res => res.url().endsWith('/api/order/create'))
  await page.getByRole('button', { name: '立即下单' }).click()
  expect((await (await orderResponse).json()).data.finalPrice).toBe(quote.estimateTotal)
  await expect(page).toHaveURL(/\/order\/\d+$/)
  await expect(page.getByText('待接单', { exact: true })).toBeVisible()
})

test('乘客按票价查班次，规划不会锁座或代订', async ({ page }) => {
  const path = '/api/bus-line/plan'
  const query = { startCity: '南昌', endCity: '九江', preference: 'PRICE' }
  expect((await apiRequest('POST', path, query)).status).toBe(401)
  const driver = await driverLogin()
  expect(driver?.token).toBeTruthy()
  expect((await apiRequest('POST', path, query, driver.token)).status).toBe(403)
  await loginPassenger(page)
  await page.goto('/bus-line')
  const selectors = page.locator('.city-swap .el-select')
  await selectors.first().click()
  await page.getByRole('option', { name: '南昌' }).click()
  await expect(page.getByRole('option', { name: '南昌' })).toBeHidden()
  await selectors.last().click()
  await page.getByRole('option', { name: '九江' }).click()
  await page.getByRole('button', { name: '推荐班次' }).click()
  const result = page.getByRole('region', { name: '班次建议' })
  await expect(result).toContainText('本地规则')
  await expect(result).toContainText('08:00')
  await expect(result).toContainText('余 1 张')
  await result.getByRole('button', { name: '查看时刻表' }).click()
  await expect(page.getByRole('dialog').getByRole('button', { name: '免支付预订' })).toBeEnabled()
  await page.goto('/about-company')
  await expect(page.getByRole('heading', { name: '江南出行', level: 1 })).toBeVisible()
  await page.getByRole('link', { name: '查询城际班线' }).click()
  await expect(page).toHaveURL(/\/bus-line$/)
})

test('管理员能加载图表并真实新增班次', async ({ page }) => {
  const username = process.env.JIANGNAN_E2E_ADMIN_USERNAME
  const password = process.env.JIANGNAN_E2E_ADMIN_PASSWORD
  expect(Boolean(username && password), '需配置隔离管理员').toBe(true)
  const admin = await apiRequest('POST', '/api/admin/login', { username, password })
  expect(admin.body?.code).toBe(200)
  const lineName = '浏览器验收班线-' + Date.now()
  const created = await apiRequest('POST', '/api/admin/bus-lines/create', {
    lineName, startCity: '南昌', endCity: '九江', duration: 120, price: 35, status: 1
  }, admin.body.data.token)
  expect(created.body?.code).toBe(200)
  await page.goto('/admin/login')
  await page.getByPlaceholder('用户名').fill(username)
  await page.getByPlaceholder('密码', { exact: true }).fill(password)
  await page.getByRole('button', { name: '管理员登录', exact: true }).click()
  await expect(page).toHaveURL(/\/admin\/dashboard$/)
  await expect(page.locator('canvas').first()).toBeVisible()
  await page.goto('/admin/bus-lines')
  const row = page.getByRole('row').filter({ hasText: lineName })
  await row.getByRole('button', { name: /班次|时刻表/ }).click()
  await page.getByRole('button', { name: /新增班次/ }).click()
  const form = page.getByRole('dialog', { name: '新增班次' })
  await form.getByRole('button', { name: /保存|确定/ }).click()
  const response = await apiRequest('GET', '/api/admin/bus-lines?page=1&size=50', null, admin.body.data.token)
  const line = response.body.data.records.find(item => item.lineName === lineName)
  expect(line?.id).toBeTruthy()
  expect(line.duration).toBe(120)
  expect(line.price).toBe(35)
  await expect.poll(async () => {
    const schedules = await apiRequest('GET', '/api/admin/bus/schedules?lineId=' + line.id, null, admin.body.data.token)
    return schedules.body?.data?.[0]?.remaining
  }).toBe(45)
  await expect(page.getByText('08:00:00')).toBeVisible()
})
