# 构建与验证

使用 Java 17 和 Node.js 22。从仓库根目录执行。不要使用业务数据库或共享 Redis 运行集成测试。

## 快速检查

```sh
mvn -B -f jiangnan-travel/pom.xml -Dtest=BusAgentTest,OrderStateMachineTest test
npm --prefix jiangnan-travel-web ci
npm --prefix jiangnan-travel-web test
npm --prefix jiangnan-travel-web run build
```

班线测试使用本机 HTTP 替身验证模型协议，覆盖无票换线、无直达车、非法动作、请求轮数和异常回退。测试不需要外部模型密钥。

## 完整回归

按[配置说明](docs/configuration.md)准备两个隔离库和独立 Redis。先对第一个库执行 `mvn -B -f jiangnan-travel/pom.xml clean verify`。第二个库用于生成临时账号与库存，再运行[浏览器和接口测试](tests/README.md)。库存用例会实际预订座位，每轮从空库开始。

```sh
npm --prefix e2e ci
cd e2e
npx playwright install chromium
```

改接口时一起维护前端请求、接口注解和边界测试。改数据结构时提供迁移顺序、保留旧数据的方式和验证步骤。PR 请说明场景、验证命令和仍需人工确认的外部依赖。禁止提交个人资料、本机配置、测试账号文件和构建产物。
