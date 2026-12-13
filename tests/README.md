# 江南出行 API 测试

## 运行环境

- 使用 Node.js 22 或更新版本。实时消息脚本使用 Node 内置的 `WebSocket`。
- 在已初始化的隔离测试环境中启动后端、MySQL 和 Redis。免支付订单流程需要车型、会员等级、测试乘客和测试司机，以及订单事件和账单迁移。
- API 默认地址为 `http://localhost:8080`。在当前 PowerShell 进程设置 `JIANGNAN_API_BASE` 可以改用隔离实例的地址，WebSocket 使用同一地址和对应协议。

| 变量 | 用途 |
|---|---|
| `JIANGNAN_TEST_PASSENGER`、`JIANGNAN_TEST_OTHER_PASSENGER`、`JIANGNAN_TEST_PASSWORD` | 两个独立的测试乘客与共用测试密码。请显式提供。 |
| `JIANGNAN_TEST_ADMIN`、`JIANGNAN_TEST_ADMIN_PASSWORD` | 管理员测试账号及口令。请显式提供。 |
| `JIANGNAN_TEST_DRIVER` | 司机流程使用的已审核测试司机，另需 JIANGNAN_TEST_DRIVER_PASSWORD。 |
| `JIANGNAN_TEST_DISPATCH_DRIVERS` | 系统派单中可用的已审核测试司机手机号，使用逗号分隔。只启用一名测试司机可覆盖拒单后无司机可派；启用其他测试司机可覆盖改派。 |
| `JIANGNAN_TEST_CANCEL_PASSENGER`、`JIANGNAN_TEST_RISK_R1`、`JIANGNAN_TEST_RISK_R2`、`JIANGNAN_TEST_RISK_R3` | 取消率与风控规则使用的独立测试乘客。运行前准备相应账号和干净的订单历史。 |


## 隔离验收

使用 [CI 工作流](../.github/workflows/ci.yml) 中的两套全新数据库和独立 Redis。先对 Java 测试库运行 `mvn -B -f jiangnan-travel/pom.xml clean verify`。再将 DB_NAME 切换到已完成八步初始化的第二个空库，专供本轮浏览器及接口验收。禁止指向业务库或复用上次的库存数据。

从仓库根目录执行。提前向当前终端注入 DB_HOST、DB_PORT、DB_NAME、DB_USER、DB_PASS、JWT_SECRET 与隔离 Redis 连接参数。DB_HOST 必须为 `127.0.0.1`，库名以 `qa_` 开头。前后端均使用回环地址。测试环境保持真实短信、地图和 AI 密钥为空。

```powershell
$env:JIANGNAN_FIXTURE_ENV_FILE = Join-Path $env:TEMP ("jiangnan-" + [guid]::NewGuid() + ".env")
mvn -B -f jiangnan-travel/pom.xml "-Dtest=ReadinessFixturesTest" test
if ($LASTEXITCODE -ne 0) { throw '测试数据准备失败' }
Get-Content -LiteralPath $env:JIANGNAN_FIXTURE_ENV_FILE | ForEach-Object {
    $key, $value = $_ -split '=', 2
    if ($key -notmatch '^JIANGNAN_(TEST|E2E)_') { throw '测试文件格式错误' }
    [Environment]::SetEnvironmentVariable($key, $value, 'Process')
}
$env:JIANGNAN_API_BASE = 'http://127.0.0.1:18088'
$env:PLAYWRIGHT_BASE_URL = 'http://127.0.0.1:15183'
```

后端终端使用第二个库和相同连接参数，启动 `java -jar jiangnan-travel/target/jiangnan-travel-1.0.0-SNAPSHOT.jar --server.address=127.0.0.1 --server.port=18088 --jiangnan-security.requests-per-minute=600 --mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl`。限流调整仅用于本地隔离进程。

前端终端设置相同的 JIANGNAN_API_BASE，执行 `npm --prefix jiangnan-travel-web ci`、`npm --prefix jiangnan-travel-web run build` 和 `npm --prefix jiangnan-travel-web run preview -- --host 127.0.0.1 --port 15183 --strictPort`。完成 E2E 依赖安装并备好 Chromium 后，在加载测试账号的终端按顺序运行。

```powershell
npm --prefix e2e test
if ($LASTEXITCODE -ne 0) { throw '浏览器检查失败' }
$env:JIANGNAN_TEST_REQUEST_INTERVAL_MS = '1'
node tests/test-suite.mjs --readiness
if ($LASTEXITCODE -ne 0) { throw '接口验收失败' }
```

`--readiness` 包含免支付与归属、并发与库存、三端业务和风控。专用的 JIANGNAN_TEST_ORDER_PASSENGER 带有效券，JIANGNAN_TEST_CANCEL_FLOW 与四个风控账号相互独立。缺少必需的专项数据、子进程异常、失败或显式跳过均会使验收失败。不要在同一轮中另跑免支付或库存脚本。临时账号文件留在本机隔离目录，禁止提交或分享。

## 运行免支付回归

在仓库根目录运行以下命令。

```powershell
$env:JIANGNAN_API_BASE = 'http://127.0.0.1:18080'
node tests/test-suite.mjs --no-payment
```

可使用 `node tests/<脚本名>` 单独执行任一用例组。

| 脚本 | 覆盖范围 |
|---|---|
| `payment_review_test.mjs` | 下单立即进入待接单，司机接单、到达、开始和完成行程，乘客查询账单并评价。 |
| `payment_security_test.mjs` | 旧支付写入、模拟回调、支付查询、月度与年度会员购买和新发票申请均返回 HTTP 404，订单仍为待接单。 |
| `dispatch_order_lifecycle_test.mjs` | 管理员直接派单，司机接受派单并完成行程。拒单后验证待接单或改派给另一名司机。 |
| `vip_test.mjs` | 保留会员等级、权益、我的会员和计价折扣。已有会员权益检查需要有效的历史会员数据。 |
| `idor_security_test.mjs` | 订单、评价、地址和历史发票的账号归属。历史发票用例需要该测试账号已有发票；缺少记录时报告跳过。 |

## 其他脚本组合

```powershell
node tests/test-suite.mjs
node tests/test-suite.mjs --skip-security
```

编排器默认将 API 请求间隔设为 1100 毫秒，以适配每分钟 60 次的服务限流。单独运行脚本时可设置 `JIANGNAN_TEST_REQUEST_INTERVAL_MS` 使用相同间隔。`--skip-security` 跳过独立的安全与边界分组，核心链路仍检查退役接口。报告默认写入 `tests/test-report-*.json`。

无参数组合还包含历史 JWT 和输入检查脚本，未纳入本次隔离验收。订单与库存并发通过 `--readiness` 运行，WebSocket 归属通过 Playwright 运行。综合脚本根据 AI 状态检查正常回复或 503 降级。

免支付验收会留下本次测试的订单、评分、账单和关联通知与事件。派单脚本会取消本次发生改派的测试订单，归属检查会删除本次创建的地址。编排器不执行 SQL、不清理 Redis、不保存登录令牌。重复运行请新建隔离库。

在隔离库中为专用测试账号准备有效会员和过期用户券，创建仅剩 1 张的有效优惠券模板、仅剩 1 个座位的班次。每次执行使用新模板和班次。分别运行以下脚本，传入当次数据 ID。

- tests/order_consistency_test.mjs 需要 JIANGNAN_TEST_LIMITED_COUPON（模板 ID）与 JIANGNAN_TEST_EXPIRED_COUPON（乘客已领的过期券 ID），以及 JIANGNAN_TEST_COUPON_CAMPAIGN、JIANGNAN_TEST_CAMPAIGN_COUPON（有效活动及关联的 4 张库存券）。
- tests/bus_line_test.mjs 需要 JIANGNAN_TEST_BUS_LINE 和 JIANGNAN_TEST_BUS_SCHEDULE。

班次预订按当前班次配置扣减 1 个座位，同一乘客重复预订返回原记录。旧购票路径作为客户端兼容别名，执行同一免支付预订事务。存量券模板库存字段为空时延续不限量规则，已用券保持原状态。
