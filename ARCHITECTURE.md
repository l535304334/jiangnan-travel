# 系统设计

乘客、司机和管理端共用 Vue 应用。开发环境由 Vite 代理 `/api` 和 `/ws`，部署环境由 Nginx 转发。Spring Boot 提供接口和事务边界，MySQL 保存订单、班次与预订，Redis 处理验证码、限流和会话撤销。

## 城际班线

```mermaid
sequenceDiagram
    participant P as 乘客
    participant A as BusAgent
    participant M as RoutePlanner
    participant B as BusLineService
    P->>A: 起点、终点、偏好
    A->>B: 查询在营直达线路
    loop 最多三轮模型决策
        A->>M: 候选序号、价格、耗时、已查余票
        M-->>A: CHECK n 或 COMPARE
        A->>B: 读取候选线路的时刻表
        B-->>A: 班次与余票
    end
    A-->>P: 推荐班次、查询步骤、决策来源
    opt 乘客确认
        P->>B: 单独提交预订
    end
```

`POST /api/bus-line/plan` 仅限乘客。请求示例

```json
{"startCity":"南昌","endCity":"九江","preference":"PRICE"}
```

- `PRICE` 比较票价，`FAST` 比较线路预计时长，`EARLY` 比较时刻表发车时间。每条线路取最早有余票的班次，并列时按发车时间和线路 ID 排序。
- 模型看到临时序号，不接收用户资料、线路名称或聊天记录。`CHECK n` 只接受尚未查询的候选序号。`COMPARE` 查询剩余候选。某条有票线路在票价或耗时上严格优于全部剩余线路时可以提前结束。
- 模型客户端关闭重试，单次超时配置为 3 秒。`LOCAL` 表示本地比较，`MODEL` 表示模型参与工具选择，`FALLBACK` 表示转入本地计算。查询数据库失败会返回错误。超过 30 条直达线路时请在列表中查看。
- `NO_ROUTE` 表示没有在营直达线路，`NO_SEATS` 表示没有可订班次。`OK` 返回 `trip` 和 `steps`。推荐不锁座，预订接口按当前库存重新核验。
- [班线服务](jiangnan-travel/src/main/java/com/jiangnan/travel/service/impl/BusLineServiceImpl.java)在事务内锁定班次，核对线路状态和已有预订。同一乘客重复预订返回原记录。旧版 `purchase` 路径兼容免支付预订。

## 网约车调度

[订单状态](jiangnan-travel/src/main/java/com/jiangnan/travel/enums/OrderStatus.java)约束下单、接单、到达、行程、完成和取消。请求幂等键与乘客关联。派单先锁订单，再从空闲司机中选取候选。[司机查询](jiangnan-travel/src/main/java/com/jiangnan/travel/mapper/DriverMapper.java)使用 `SKIP LOCKED` 跳过正被其他事务占用的记录。

直接接单和系统派单都需要校验当前状态。拒单后排除已拒绝的司机，按可用情况重派或回到待接单。订单事件保留变更记录。完单保存参考金额，历史发票和既有会员权益仍可查询。支付、充值、会员购买和新开票均不开放。

## 鉴权

浏览器按角色携带 HttpOnly Cookie，由 `X-Jiangnan-Role` 选择会话。服务端验证请求来源、身份和资源归属。退出只撤销当前角色。非浏览器客户端支持 Bearer 令牌。WebSocket 订阅同样检查订单归属。

班线规划与普通聊天使用不同入口。聊天需要额外配置模型，会处理当前消息和会话上下文。班线规划只读取结构化业务数据。
