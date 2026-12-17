<#
.SYNOPSIS
  一键发布 home-inventory 到 Docker（Windows PowerShell）。

.DESCRIPTION
  流程：从 GitHub 拉取源码（替代 npm pack）→ 构建后端 jar 与前端 dist →
  docker compose up -d（Eureka 3 节点集群 + 业务服务 + 网关 + Nginx）→ 健康检查。

.PARAMETER RepoUrl
  GitHub 仓库地址，默认 https://github.com/ricewines/home-inventory.git（可用环境变量 INVENTORY_REPO 覆盖）。

.PARAMETER Version
  发布版本号（默认 1.0.0，可用环境变量 INVENTORY_VERSION 覆盖）。
  优先检出 git 标签 v<Version>；标签不存在时使用默认分支源码，需保证 pom/package 版本号一致。

.PARAMETER SourceDir
  使用本地源码目录替代 GitHub 克隆（离线/本地联调验证用）；构建产物会同步到 ~/run/home-inventory 供容器挂载。

.PARAMETER SkipTests
  跳过 Maven 测试，加快发布。

.PARAMETER Pull
  启动前执行 docker compose pull 拉取基础镜像。

.EXAMPLE
  .\publish.ps1
  .\publish.ps1 -Version 1.0.0 -Pull
  .\publish.ps1 -SourceDir C:\Users\chixu\IdeaProjects\ricewines\home-inventory
#>
param(
  [string]$RepoUrl = $(if ($env:INVENTORY_REPO) { $env:INVENTORY_REPO } else { 'https://github.com/ricewines/home-inventory.git' }),
  [string]$Version = $(if ($env:INVENTORY_VERSION) { $env:INVENTORY_VERSION } else { '1.0.0' }),
  [string]$SourceDir = $env:INVENTORY_SOURCE_DIR,
  [string]$RunDir = (Join-Path $HOME 'run\home-inventory'),
  [switch]$SkipTests,
  [switch]$Pull
)

$ErrorActionPreference = 'Stop'
$DeployDir = $PSScriptRoot
$BasePort = 6080

function Write-Step([string]$msg) { Write-Host "`n[STEP] $msg" -ForegroundColor Cyan }
function Write-Info([string]$msg) { Write-Host "[INFO] $msg" }
function Write-Ok([string]$msg) { Write-Host "[OK]   $msg" -ForegroundColor Green }

# ---------- 1. 工具链探测 ----------
function Resolve-JdkHome {
  $candidates = @()
  if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
  $candidates += (Join-Path $HOME '.jdks\ms-21.0.13.1')
  $jdks = Join-Path $HOME '.jdks'
  if (Test-Path $jdks) {
    $candidates += (Get-ChildItem $jdks -Directory -Filter 'ms-21*' -ErrorAction SilentlyContinue |
      Sort-Object Name -Descending | ForEach-Object { $_.FullName })
  }
  foreach ($home_ in ($candidates | Where-Object { $_ } | Select-Object -Unique)) {
    $java = Join-Path $home_ 'bin\java.exe'
    if (-not (Test-Path $java)) { continue }
    # Windows PowerShell 5.1：原生命令写 stderr 时在 Stop 策略下会被当作异常，这里临时放宽
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
      $verOut = (& $java -version 2>&1 | Select-Object -First 1).ToString()
    } finally { $ErrorActionPreference = $prevEap }
    if ($verOut -match '"(\d+)' -and [int]$Matches[1] -ge 21) { return $home_ }
  }
  throw '未找到 JDK 21+：请设置 JAVA_HOME 指向 JDK 21'
}

function Resolve-Mvn {
  $cmd = Get-Command mvn -ErrorAction SilentlyContinue
  if ($cmd) { return $cmd.Source }
  $p = Join-Path $HOME '.workbuddy\binaries\maven\apache-maven-3.10.1\bin\mvn.cmd'
  if (Test-Path $p) { return $p }
  throw '未找到 Maven：请安装 Maven 3.9+ 或将其加入 PATH'
}

function Resolve-Npm {
  $cmd = Get-Command npm -ErrorAction SilentlyContinue
  if ($cmd) { return $cmd.Source }
  $jbNode = Join-Path $env:APPDATA 'JetBrains\IntelliJIdea2026.3\node\versions\26.13.1'
  $candidate = Join-Path $jbNode 'npm.cmd'
  if (Test-Path $candidate) {
    $env:PATH = "$jbNode;$env:PATH"
    return $candidate
  }
  throw '未找到 npm：请安装 Node.js 18+ 或将其加入 PATH'
}

$jdkHome = Resolve-JdkHome
$env:JAVA_HOME = $jdkHome
Write-Info "Java : $jdkHome"
$mvn = Resolve-Mvn
Write-Info "Maven: $mvn"
$npm = Resolve-Npm
Write-Info "npm  : $npm"

$dockerVer = (& docker version --format '{{.Server.Version}}' 2>$null)
if ($LASTEXITCODE -ne 0 -or -not $dockerVer) { throw 'Docker 未就绪：请先启动 Docker Desktop' }
Write-Info "Docker: $dockerVer"

# ---------- 2. 获取源码（GitHub 克隆 / 本地源码） ----------
Write-Step "获取源码（版本 $Version）"
if ($SourceDir) {
  $src = (Resolve-Path $SourceDir).Path
  if (-not (Test-Path (Join-Path $src 'backend\pom.xml'))) { throw "SourceDir 不是 home-inventory 工程：$src" }
  Write-Info "使用本地源码：$src（跳过 GitHub 克隆）"
} else {
  if (-not (Get-Command git -ErrorAction SilentlyContinue)) { throw '未找到 git：请安装 Git 并加入 PATH' }
  if (Test-Path (Join-Path $RunDir '.git')) {
    Write-Info "更新 GitHub 仓库：$RepoUrl -> $RunDir"
    & git -C $RunDir remote set-url origin $RepoUrl
    & git -C $RunDir fetch --tags --prune
    if ($LASTEXITCODE -ne 0) { throw "git fetch 失败：$RepoUrl" }
  } else {
    if (Test-Path $RunDir) { Remove-Item -Recurse -Force $RunDir }
    New-Item -ItemType Directory -Path (Split-Path $RunDir -Parent) -Force | Out-Null
    Write-Info "克隆 GitHub 仓库：$RepoUrl -> $RunDir"
    & git clone $RepoUrl $RunDir
    if ($LASTEXITCODE -ne 0) { throw "git clone 失败：$RepoUrl" }
  }
  $tag = "v$Version"
  & git -C $RunDir rev-parse -q --verify "refs/tags/$tag" *> $null
  if ($LASTEXITCODE -eq 0) {
    & git -C $RunDir checkout -f $tag
    if ($LASTEXITCODE -ne 0) { throw "git checkout $tag 失败" }
    Write-Info "已切换到标签 $tag"
  } else {
    & git -C $RunDir checkout -f
    Write-Warning "未找到标签 $tag，使用默认分支源码（请确认仓库 pom 版本与 Version=$Version 一致）"
  }
  $src = $RunDir
}
$RunDir = [System.IO.Path]::GetFullPath($RunDir)

# ---------- 3. 构建后端 ----------
Write-Step '构建后端（mvn clean package）'
Push-Location (Join-Path $src 'backend')
try {
  $mvnArgs = @('-B', 'clean', 'package')
  if ($SkipTests) { $mvnArgs += '-DskipTests' }
  & $mvn @mvnArgs
  if ($LASTEXITCODE -ne 0) { throw '后端构建失败' }
} finally { Pop-Location }

$artifacts = @(
  "backend\inventory-eureka-server\target\inventory-eureka-server-$Version.jar",
  "backend\inventory-gateway\target\inventory-gateway-$Version.jar",
  "backend\inventory-service\target\inventory-service-$Version.jar",
  "frontend\dist"
)

# ---------- 4. 构建前端 ----------
Write-Step '构建前端（npm ci + npm run build）'
Push-Location (Join-Path $src 'frontend')
try {
  if (Test-Path 'package-lock.json') {
    & $npm 'ci' '--prefer-offline' '--no-audit' '--no-fund'
  } else {
    & $npm 'install' '--prefer-offline' '--no-audit' '--no-fund'
  }
  if ($LASTEXITCODE -ne 0) { throw '前端依赖安装失败' }
  & $npm 'run' 'build'
  if ($LASTEXITCODE -ne 0) { throw '前端构建失败' }
} finally { Pop-Location }

# ---------- 5. 校验产物并同步到运行目录 ----------
Write-Step '校验构建产物'
foreach ($rel in $artifacts) {
  if (-not (Test-Path (Join-Path $src $rel))) {
    throw "缺少构建产物：$rel（请检查版本号 $Version 与 pom / package 是否一致）"
  }
  Write-Info "OK  $rel"
}

if ($src -ne $RunDir) {
  Write-Info "同步构建产物到容器挂载目录：$RunDir"
  foreach ($rel in $artifacts) {
    $dest = Join-Path $RunDir $rel
    $destParent = Split-Path $dest -Parent
    New-Item -ItemType Directory -Path $destParent -Force | Out-Null
    if (Test-Path $dest) { Remove-Item -Recurse -Force $dest }
    Copy-Item (Join-Path $src $rel) $dest -Recurse -Force
  }
}

# ---------- 6. Docker 网络与 compose 启动 ----------
Write-Step '启动 Docker 容器'
$networks = (& docker network ls --format '{{.Name}}')
if ($LASTEXITCODE -ne 0) { throw 'docker network ls 失败' }
if ($networks -notcontains 'shared') {
  Write-Info '创建外部网络 shared'
  & docker network create shared | Out-Null
  if ($LASTEXITCODE -ne 0) { throw 'docker network create shared 失败' }
}

$env:INVENTORY_VERSION = $Version
Push-Location $DeployDir
try {
  if ($Pull) {
    & docker compose pull
    if ($LASTEXITCODE -ne 0) { throw 'docker compose pull 失败' }
  }
  & docker compose up -d --remove-orphans
  if ($LASTEXITCODE -ne 0) { throw 'docker compose up -d 失败' }
} finally { Pop-Location }

# ---------- 7. 健康检查（Nginx → 网关 → 业务服务 → H2 全链路） ----------
Write-Step '等待服务就绪（登录接口连通性检查，最长约 120 秒）'
$ready = $false
$loginBody = '{"username":"admin","password":"123456"}'
for ($i = 1; $i -le 60; $i++) {
  try {
    $resp = Invoke-RestMethod -Uri "http://localhost:$BasePort/api/auth/login" -Method Post `
      -ContentType 'application/json' -Body $loginBody -TimeoutSec 5
    if ($resp.code -eq '0' -and $resp.data.token) { $ready = $true; break }
  } catch {
    Start-Sleep -Seconds 2
  }
}
if (-not $ready) {
  Push-Location $DeployDir
  try { & docker compose ps } finally { Pop-Location }
  throw "服务未在预期时间内就绪，请查看日志：docker compose -f `"$DeployDir\docker-compose.yaml`" logs --tail=200"
}
Write-Ok '全链路就绪（Nginx → Gateway → Service → H2）'

Write-Host @"

============================================================
 home-inventory 发布完成（版本 $Version）
   前端入口 : http://localhost:$BasePort/
   网关直连 : http://localhost:6081/api/
   Eureka   : http://localhost:8761/  |  :8762/  |  :8763/
   运行目录 : $RunDir
   停止服务 : cd "$DeployDir"; docker compose down
============================================================

池老师出品
"@ -ForegroundColor Green
