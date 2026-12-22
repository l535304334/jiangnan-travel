# 江南出行智慧服务平台

江南出行是我在软件工程专业毕业实习期间开发的网约车项目。四周实习里，我写的第一个接口是城市地标查询。之后，我主要做订单计价和派单，用 Vue 开发了乘客下单页和司机接单大厅，并完成了从下单到行程评价的前后端联调。

项目分为乘客端、司机端和管理后台。乘客选好起终点和车型后，可以先看预估费用，再提交订单。司机在接单大厅接单，或确认系统派来的订单。司机到达上车点、开始行程和结束行程时，乘客端会同步更新。管理员可以在后台审核司机、跟踪订单状态。

## 从下单到完单

下面是一次本地联调的截图。乘客从八一广场前往南昌西站，选择快车后，页面显示预计行程 7 公里、参考费用 17.37 元。司机接单并完成行程后，乘客和管理员都能查到这笔订单。

<table>
  <tr>
    <th width="50%">乘客选车，查看费用明细</th>
    <th width="50%">司机接单，乘客查看完单结果</th>
  </tr>
  <tr>
    <td valign="top"><img src="docs/images/passenger-fare.png" alt="乘客下单页，列出起步价、里程费、时长费和会员优惠"></td>
    <td valign="top">
      <img src="docs/images/driver-pickup.png" alt="司机接单大厅，显示八一广场到南昌西站的待接订单">
      <br><br>
      <img src="docs/images/trip-completed.png" alt="乘客订单详情，行程已完成，参考费用 17.37 元">
    </td>
  </tr>
</table>

**管理后台 · 订单监控**

![后台订单列表中，同一笔订单的路线、费用和完成状态](docs/images/admin-order.png)

## 实习中做的两项工作

### 订单计价

下单页会列出起步价、里程费和时长费。其中，里程费要分段计算。后端按车型取出各段费率，分别计算每段的金额，前端再把它们合并成一行里程费。

以 60 公里的行程为例，起步价包含前 3 公里。接下来的 47 公里按中程单价计算，最后 10 公里按远程单价计算。时长费按分钟另计。金额计算使用 Java 的 `BigDecimal`。

[计价逻辑](jiangnan-travel/src/main/java/com/jiangnan/travel/service/impl/PricingServiceImpl.java) · [费用明细](jiangnan-travel/src/main/java/com/jiangnan/travel/vo/PriceDetailVO.java) · [乘客下单页](jiangnan-travel-web/src/views/OrderCreate.vue)

### 两名司机同时接单

联调时，我遇到过同一笔订单被重复接单的问题。两个司机的页面上都显示“待接单”，其中一人点了接单，另一个人可能还没收到状态更新。

当前版本把接单操作放在一个数据库事务里。后端先锁定订单，检查它是否仍在等待接单，再锁定司机记录，确认司机处于空闲状态。接单成功后，后端同时更新订单和司机状态，等事务提交后再通过 WebSocket 通知乘客。

回归测试用两个司机账号同时请求接单，检查只有一个请求成功。随后，测试以乘客身份查询订单，核对订单里的司机 ID 与接单成功的司机 ID 是否一致。

[接单逻辑](jiangnan-travel/src/main/java/com/jiangnan/travel/service/impl/OrderServiceImpl.java) · [行程消息推送](jiangnan-travel/src/main/java/com/jiangnan/travel/websocket/OrderTrackingServer.java) · [并发接单测试](e2e/tests/core-flow.spec.js)

## 实习后的改动

整理公开版本时，我移除了支付流程，保留了费用预估、行程账单和评价。现在可以用乘客和司机两个账号，从下单一直演示到行程结束。

我还给城际班线页面加了一个班次推荐助手。乘客可以按票价、行程耗时或发车时间筛选直达班次。配置 DeepSeek 后，Agent 会根据已查到的余票决定下一步查哪条线路。后端负责比较班次，乘客在时刻表里确认预订。

<details>
<summary>查看班次推荐示例</summary>

下图是本地测试数据。南昌到九江的三条线路中，25 元的班次已售罄，另外两条线路的票价分别为 40 元和 35 元。选择“票价最低”后，页面推荐了 35 元的班次。截图使用本地规则模式。

<img src="docs/images/bus-plan.png" width="398" alt="南昌到九江的班次推荐和三条线路的余票明细">

[班线 Agent](jiangnan-travel/src/main/java/com/jiangnan/travel/service/BusAgent.java) · [模型调用](jiangnan-travel/src/main/java/com/jiangnan/travel/service/RoutePlanner.java) · [测试用例](jiangnan-travel/src/test/java/com/jiangnan/travel/BusAgentTest.java)

</details>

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
