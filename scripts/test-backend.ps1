# 仅使用当前进程显式提供的隔离连接。不要读取部署凭据。
$ErrorActionPreference = 'Stop'
if ($env:DB_HOST -ne '127.0.0.1' -or $env:DB_NAME -cnotmatch '^qa_[a-z0-9_]+$' -or
    !$env:DB_PORT -or !$env:DB_USER -or !$env:JWT_SECRET -or
    $env:SPRING_DATA_REDIS_HOST -ne '127.0.0.1' -or !$env:SPRING_DATA_REDIS_PORT) {
    throw '请先按 tests/README.md 配置回环测试库、独立 Redis 和临时签名密钥。'
}
mvn -B -f "$PSScriptRoot/../jiangnan-travel/pom.xml" test
exit $LASTEXITCODE
