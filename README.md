# 江南出行 · 城际班线 Agent 与网约车调度

[![CI](https://github.com/l535304334/jiangnan-travel/actions/workflows/ci.yml/badge.svg)](https://github.com/l535304334/jiangnan-travel/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)

南昌到九江有三条直达线路。25 元的车已经售罄，另外两条都有座位，分别是 40 元和 35 元。乘客选了「票价最低」，应该推荐哪一班？

<img src="docs/images/bus-plan.png" width="398" alt="班线查询结果。25 元线路无余票，推荐 8 点发车的 35 元班次。">

这是用合成数据在乘客端跑出来的结果。展开「查看查询依据」就能看到每条线路的余票。图中使用本地规则，配置模型后可由 Agent 根据已查到的票价、耗时和余票选择下一步查询。

## 两条业务流程

- **城际出行**　乘客选择城市和偏好，系统比较有余票的直达班次。查看时刻表后由乘客手动预订。管理员负责维护线路与班次。
- **网约车**　乘客查看预估费用并下单，司机可以接单或确认派单。行程结束后，乘客能查看参考账单和评价司机。系统不收款。

## Agent 怎么做决定

服务端先筛选在营线路。模型可以指定一条候选线路查余票，也可以要求比较剩余线路。若便宜的车已售罄，下一轮就能根据这次结果换线。服务端校验每个动作，按票价、耗时或发车时间计算推荐结果。

每次最多请求模型三轮。未配置密钥时直接在本地比较。超时、重复查询或指令无效时，服务端接手剩余查询。模型拿不到乘客身份、账号和预订权限。班次使用常规时刻表，暂不支持指定日期、跨线换乘和实时车况。

[规划代码](jiangnan-travel/src/main/java/com/jiangnan/travel/service/BusAgent.java) · [模型适配](jiangnan-travel/src/main/java/com/jiangnan/travel/service/RoutePlanner.java) · [测试用例](jiangnan-travel/src/test/java/com/jiangnan/travel/BusAgentTest.java)

## 本地运行

需要 Java 17、Maven、Node.js 22、MySQL 8 和 Redis。前端使用 Vue 3、Vite 6 和 Element Plus，后端使用 Spring Boot、MyBatis-Plus 和 Spring Security。

1. 在独立的空 MySQL 实例按[初始化顺序](docs/configuration.md)建表。设置数据库连接、Redis 和 `JWT_SECRET`。首次体验可按[隔离测试说明](tests/README.md)生成一次性乘客、司机、管理员和班次。
2. 在仓库根目录打开两个终端，分别启动后端和前端。

```sh
mvn -f jiangnan-travel/pom.xml spring-boot:run "-Dspring-boot.run.arguments=--server.address=127.0.0.1"
```

```sh
npm --prefix jiangnan-travel-web ci
JIANGNAN_API_BASE=http://127.0.0.1:8080 npm --prefix jiangnan-travel-web run dev -- --host 127.0.0.1
```

3. 打开 [乘客端](http://127.0.0.1:5173/login)，用测试乘客密码登录。进入「城际班线」，选择南昌和九江，点击「推荐班次」。全新环境没有默认账号，正式自助注册需要短信服务。

## 工程导航

| 入口 | 内容 |
| --- | --- |
| [系统设计](ARCHITECTURE.md) | 工具权限、派单竞争、幂等与会话隔离 |
| [后端](jiangnan-travel/src/main) · [前端](jiangnan-travel-web/src) | 接口、服务、数据访问和三端页面 |
| [接口测试](tests/README.md) · [浏览器测试](e2e/tests) | 并发接单、库存、角色隔离、推荐与预订 |
| [构建与验证](CONTRIBUTING.md) · [CI](.github/workflows/ci.yml) | 本地检查与持续集成 |
| [部署](deploy/README.md) | Docker Compose 和 Nginx 配置 |

项目采用 [MIT 许可](LICENSE)。
