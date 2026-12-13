# Docker Compose 部署

在仓库根目录执行。构建需要 Java 17、Maven、Node.js 22 和 PowerShell。运行需要 Docker Compose、MySQL 8 与 Redis 7 镜像。

1. 参考 [.env.example](.env.example) 新建本地 `deploy/.env`，分别设置数据库 root 口令、独立应用账号和口令、JWT 密钥。前端构建时只使用可公开的浏览器配置。
2. 构建前先完成[验证](../CONTRIBUTING.md)。构建脚本将 JAR 和静态文件放到各自的镜像目录。
3. 检查配置后再启动。默认入口为 http://127.0.0.1:8080 。

```powershell
npm --prefix jiangnan-travel-web ci
./deploy/build.ps1
docker compose --env-file deploy/.env -f deploy/docker-compose.yml config --quiet
docker compose --env-file deploy/.env -f deploy/docker-compose.yml up -d --build
docker compose --env-file deploy/.env -f deploy/docker-compose.yml ps
```

首次创建空数据卷时，MySQL 按挂载文件编号初始化。已有数据卷不会自动迁移。升级前备份数据库，分别核对已执行的迁移、旧版本镜像和恢复方式。不要对有数据的库执行 `init.sql`。

对外提供服务时启用 HTTPS，设置 `BROWSER_SESSION_HTTPS_ONLY=true`，保留原始 Host。仅在经过受控反向代理且覆盖客户端转发头时信任代理。管理员初始化和可选的模型、短信、地图配置见[环境变量](../docs/configuration.md)。
