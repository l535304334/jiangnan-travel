$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$jar = 'jiangnan-travel-1.0.0-SNAPSHOT.jar'
mvn -B -f "$root/jiangnan-travel/pom.xml" package -DskipTests
if ($LASTEXITCODE -ne 0) { throw '后端打包失败' }

$dist = Join-Path $PSScriptRoot 'frontend/dist'
$next = Join-Path $PSScriptRoot ('.build-' + [guid]::NewGuid())
npm --prefix "$root/jiangnan-travel-web" run build -- --outDir $next
if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath "$next/index.html")) {
    throw '前端构建失败'
}
if (Test-Path -LiteralPath $dist) {
    $previous = Get-Item -LiteralPath $dist
    if ($previous.LinkType -or !$previous.PSIsContainer -or
        $previous.FullName -ne [IO.Path]::GetFullPath($dist)) { throw '静态资源目录异常' }
    Move-Item -LiteralPath $previous.FullName -Destination (Join-Path $PSScriptRoot ('.previous-' + [guid]::NewGuid()))
}
Move-Item -LiteralPath $next -Destination $dist
Copy-Item -LiteralPath "$root/jiangnan-travel/target/$jar" -Destination "$PSScriptRoot/backend/$jar"
Write-Host '镜像构建文件已准备好。'
