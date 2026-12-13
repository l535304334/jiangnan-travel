# 本地配置

## 新建数据库

仅在全新的独立 MySQL 8 实例执行。`init.sql` 包含重建表语句。已有数据的库不能重跑初始化。脚本位于 [sql](../jiangnan-travel/src/main/resources/sql)，默认库名为 `smart_travel`。

1. `init.sql`
2. `seed_data.sql`
3. `migration_v1.1.sql`
4. `migration_v1.2.sql`
5. `migration_state_machine.sql`
6. `migration_optimize.sql`
7. `migration_runtime_schema.sql`
8. `migration_order_consistency.sql`

使用自定义测试库名时，先创建以 `qa_` 开头的空库，再按 [CI](../.github/workflows/ci.yml) 替换脚本里的库名。只改变连接参数不会改变 SQL 里的 `USE` 语句。

## 启动参数

本地 Maven 和 Java 进程从当前终端读取环境变量。Compose 使用 `deploy/.env`。本地前端用 `jiangnan-travel-web/.env.local`。仓库只保留空白示例。

| 变量 | 用途 |
| --- | --- |
| `DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USER`、`DB_PASS` | MySQL 连接。使用项目专用账号 |
| `SPRING_DATA_REDIS_HOST`、`SPRING_DATA_REDIS_PORT` | 本地 Redis 连接。prod 配置也可用 `REDIS_HOST`、`REDIS_PORT` |
| `JWT_SECRET` | 每个环境独立生成随机签名密钥，至少 32 字节 |
| `SPRING_PROFILES_ACTIVE` | 设为 `prod` 后关闭接口文档和 SQL 输出。数据库连接默认要求 TLS |
| `ADMIN_BOOTSTRAP_ENABLED`、`ADMIN_BOOTSTRAP_USERNAME`、`ADMIN_BOOTSTRAP_PASSWORD` | 仅 prod 且管理员表为空时可创建首个管理员。用户名为 3 至 32 位字母、数字、点、下划线或短横线。密码至少 12 个字符，最多 72 字节。创建后关闭并移除参数 |
| `DEEPSEEK_API_KEY` | 聊天和班线规划共用。未配置时隐藏聊天，班线仍可在本地比较 |
| `SMS_GATEWAY_URL`、`SMS_GATEWAY_TOKEN` | 短信服务接收带 Bearer 认证的 POST，请求体为 phone 和 code。生产使用 HTTPS。未配置时已有账号仍可用密码登录 |
| `AMAP_WEB_API_KEY` | 后端地图服务。缺少地图配置时可用坐标下单 |
| `VITE_AMAP_KEY`、`VITE_AMAP_SECURITY_JS_CODE` | 浏览器地图配置，构建时写入前端资源。请限制可用域名，不可填入后端私钥 |
| `JIANGNAN_API_BASE` | Vite 的 API 和 WebSocket 代理目标。后端只监听回环 IPv4 时建议明确设为 `http://127.0.0.1:8080` |

首次体验可使用[隔离测试账号](../tests/README.md)。普通初始化不会自动写入乘客、司机和管理员。不要把测试账号用于正式环境。

[默认配置](../jiangnan-travel/src/main/resources/application.yml) · [生产配置](../jiangnan-travel/src/main/resources/application-prod.yml)
