# 江南出行智慧服务平台

江南出行是一个面向江西省内出行场景的网约车与城际班线系统，源于软件工程专业毕业实习。乘客可以按起终点叫车，也可以按城市查询直达班次、预订座位。司机通过接单大厅承接行程，管理员在后台审核司机、跟踪订单并维护班次。

[网约车](#网约车) · [城际班线](#城际班线) · [管理后台](#管理后台) · [技术实现](#技术实现) · [本地运行](#本地运行)

## 网约车

### 选择路线和车型

乘客在首页选择市内或城际出行，填入上车点和目的地，再选择车型。下单页列出起步价、里程费、时长费和可用优惠。

以下截图来自本地运行的系统，使用测试账号和示例数据。从八一广场到南昌西站这笔订单采用直线估算，页面显示约 7 公里、14 分钟。选择快车后，会员优惠抵扣 2.37 元，参考费用为 17.37 元。

| 乘客首页 | 起终点与路线估算 | 车型与费用明细 |
| --- | --- | --- |
| ![乘客首页的叫车入口和订单记录](docs/images/passenger-home.png) | ![八一广场到南昌西站的起终点与直线估算](docs/images/route-estimate.png) | ![快车、专车、商务七座及快车费用明细](docs/images/passenger-fare.png) |

### 司机接单与行程跟踪

司机上线后，可以在接单大厅查看附近订单的路线和参考费用，也可以确认系统派来的订单。接单后，司机依次确认到达上车点、开始行程和完成行程。乘客可以在订单详情中查看进度。

<table>
  <tr><th width="34%">司机接单大厅</th><th width="33%">乘客收到接单通知后</th><th width="33%">乘客的订单列表</th></tr>
  <tr>
    <td valign="top">
      <img src="docs/images/driver-pickup.png" alt="司机端显示八一广场到南昌西站的待接订单">
      <br><br>
      <img src="docs/images/driver-nearby.png" alt="附近有多笔待接订单时的列表">
    </td>
    <td valign="top"><img src="docs/images/order-accepted.png" alt="订单状态更新为司机已接单"></td>
    <td valign="top"><img src="docs/images/passenger-orders.png" alt="全部订单中同时显示行程中和已完成的订单"></td>
  </tr>
</table>

### 完单与评价

行程结束后，乘客可以查看账单，给司机评分、选择评价标签，也可以沿用原来的路线再叫一辆车。司机端按日和周汇总订单。当前版本只记录参考费用，不涉及实际收款。

| 行程详情 | 乘客评价 | 司机订单汇总 |
| --- | --- | --- |
| ![完单后的路线、参考费用和再次下单入口](docs/images/trip-completed.png) | ![乘客给出星级并选择准时到达标签](docs/images/trip-review.png) | ![司机当日和本周的订单数与费用合计](docs/images/driver-summary.png) |

## 城际班线

乘客选定出发和到达城市后，可以按票价最低、耗时最短或最早发车查找有余票的班次。展开“查看查询依据”，可以看到各条线路的票价、耗时和余票。

左图中，南昌到九江的 25 元班次已售罄，系统从剩余两条线路中选出 35 元的班次。右图是南昌至景德镇快线的时刻表，乘客可以直接选择发车时间。

| 南昌 → 九江 · 比较线路 | 南昌 → 景德镇 · 选择班次 |
| --- | --- |
| ![按票价推荐仍有余票的直达班次](docs/images/bus-plan.png) | ![南昌至景德镇快线的三个发车时间](docs/images/bus-timetable.png) |

### 预订如何影响余票

查看推荐时不会占座。乘客确认预订南昌至景德镇的 07:30 班次后，“我的班次预订”中会出现预订号。后台该班次的余票从 36 张减至 35 张，另外两班仍各有 36 张。

<table>
  <tr><th width="38%">乘客的预订记录</th><th width="62%">管理员查看各班次余票</th></tr>
  <tr>
    <td><img src="docs/images/bus-booking.png" alt="乘客已预订早上七点半的班次"></td>
    <td><img src="docs/images/admin-schedules.png" alt="后台显示首班车剩余35个座位，另两班仍有36个座位"></td>
  </tr>
</table>

## 管理后台

管理首页汇总用户数、当日订单、在线司机和风控告警，图表展示近七天的订单量和已完成订单的参考费用。

![管理首页的统计卡片、订单趋势和费用图表](docs/images/admin-dashboard.png)

在订单监控页，管理员可以按状态筛选订单，核对司机、路线、金额和时间。下图是前面从八一广场到南昌西站的已完成订单。

![后台订单监控页显示南昌西站行程已完成，参考费用17.37元](docs/images/admin-order.png)

## 技术实现

| 模块 | 实现方式 |
| --- | --- |
| [前端](jiangnan-travel-web/src) | Vue 3、Pinia、Element Plus 和 Vite。乘客、司机和管理员共用一个前端项目，按角色划分页面和登录会话。 |
| [后端](jiangnan-travel/src/main) | Java 17、Spring Boot、Spring Security 和 MyBatis-Plus。MySQL 保存业务数据，Redis 用于验证码、限流和会话撤销。 |
| [计价](jiangnan-travel/src/main/java/com/jiangnan/travel/service/impl/PricingServiceImpl.java) | 按车型分段计算里程费。以 60 公里为例，前 3 公里包含在起步价内，接下来的 47 公里用中程单价，最后 10 公里用远程单价。 |
| [接单与派单](jiangnan-travel/src/main/java/com/jiangnan/travel/service/impl/OrderServiceImpl.java) | 两名司机同时接一笔订单时，后端在事务内先锁订单再锁司机，校验双方状态后更新记录。事务提交后通过 WebSocket 推送接单消息。 |
| [班线推荐 Agent](jiangnan-travel/src/main/java/com/jiangnan/travel/service/BusAgent.java) | 配置 DeepSeek 后，模型根据已查到的余票选择下一步查询，最多三轮。服务端校验候选线路并排序。未配置密钥或模型调用失败时，系统在本地完成比较。 |
| [座位预订](jiangnan-travel/src/main/java/com/jiangnan/travel/service/impl/BusLineServiceImpl.java) | 预订时锁定班次并核对库存。同一乘客重复预订同一班次，返回原预订记录。 |

## 本地运行

后端使用 Java 17、Spring Boot、MyBatis-Plus、MySQL 8 和 Redis。前端使用 Vue 3、Pinia、Element Plus 和 Vite。构建需要 Maven 和 Node.js 22。

1. 准备空的 MySQL 实例和 Redis，按[配置说明](docs/configuration.md)依次执行初始化脚本，设置数据库连接参数和 `JWT_SECRET`。
2. 按[测试数据准备步骤](tests/README.md#隔离验收)生成乘客、司机和管理员账号。下面的启动命令使用同一个测试库，后端端口为 18088。
3. 在项目根目录打开两个 PowerShell 终端，分别启动后端和前端。

**后端**

```powershell
mvn -f jiangnan-travel/pom.xml spring-boot:run "-Dspring-boot.run.arguments=--server.address=127.0.0.1 --server.port=18088"
```

**前端**

```powershell
npm --prefix jiangnan-travel-web ci
$env:JIANGNAN_API_BASE = 'http://127.0.0.1:18088'
npm --prefix jiangnan-travel-web run dev -- --host 127.0.0.1
```

打开[乘客端](http://127.0.0.1:5173/login)和[司机端](http://127.0.0.1:5173/driver/login)，将司机设为在线，再用乘客账号下单。可以在[管理后台](http://127.0.0.1:5173/admin/login)查看订单状态。

[系统设计](ARCHITECTURE.md) · [构建与测试](CONTRIBUTING.md) · [Docker 部署](deploy/README.md) · [MIT 许可证](LICENSE)
