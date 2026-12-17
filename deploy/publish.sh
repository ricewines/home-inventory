#!/usr/bin/env bash
# ================================================================
# 一键发布 home-inventory 到 Docker（Git Bash / Linux / macOS）
# 流程：GitHub 拉取源码（替代 npm pack）→ 构建后端 jar 与前端 dist →
#       docker compose up -d → 健康检查
#
# 用法：
#   bash deploy/publish.sh [--version 1.0.0] [--repo <url>] [--source-dir <dir>] [--skip-tests] [--pull]
# 环境变量：INVENTORY_REPO / INVENTORY_VERSION / INVENTORY_SOURCE_DIR
# 作者：池老师
# ================================================================
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_URL="${INVENTORY_REPO:-https://github.com/ricewines/home-inventory.git}"
VERSION="${INVENTORY_VERSION:-1.0.0}"
SOURCE_DIR="${INVENTORY_SOURCE_DIR:-}"
RUN_DIR="${INVENTORY_RUN_DIR:-$HOME/run/home-inventory}"
SKIP_TESTS=0
DO_PULL=0
BASE_PORT=6080

while [ $# -gt 0 ]; do
  case "$1" in
    --version) VERSION="$2"; shift 2 ;;
    --repo) REPO_URL="$2"; shift 2 ;;
    --source-dir) SOURCE_DIR="$2"; shift 2 ;;
    --skip-tests) SKIP_TESTS=1; shift ;;
    --pull) DO_PULL=1; shift ;;
    -h|--help) sed -n '2,14p' "$0"; exit 0 ;;
    *) echo "[ERROR] 未知参数：$1" >&2; exit 1 ;;
  esac
done

step() { echo; echo "[STEP] $*"; }
info() { echo "[INFO] $*"; }
ok()   { echo "[OK]   $*"; }

# ---------- 1. 工具链探测 ----------
find_java_home() {
  local candidates=()
  [ -n "${JAVA_HOME:-}" ] && candidates+=("$JAVA_HOME")
  candidates+=("$HOME/.jdks/ms-21.0.13.1")
  for d in "$HOME"/.jdks/ms-21*; do [ -d "$d" ] && candidates+=("$d"); done
  for c in "${candidates[@]}"; do
    local java="$c/bin/java"
    [ -x "$java" ] || java="$c/bin/java.exe"
    [ -x "$java" ] || continue
    local major
    major="$("$java" -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)"
    if [ -n "$major" ] && [ "$major" -ge 21 ]; then echo "$c"; return 0; fi
  done
  return 1
}

find_mvn() {
  if command -v mvn >/dev/null 2>&1; then command -v mvn; return 0; fi
  for c in "$HOME/.workbuddy/binaries/maven/apache-maven-3.10.1/bin/mvn" "$HOME/.workbuddy/binaries/maven/apache-maven-3.10.1/bin/mvn.cmd"; do
    [ -x "$c" ] && { echo "$c"; return 0; }
  done
  return 1
}

find_npm() {
  if command -v npm >/dev/null 2>&1; then command -v npm; return 0; fi
  local jb="$APPDATA/JetBrains/IntelliJIdea2026.3/node/versions/26.13.1"
  if [ -x "$jb/npm" ]; then echo "$jb/npm"; return 0; fi
  if [ -f "$jb/npm.cmd" ]; then echo "$jb/npm.cmd"; return 0; fi
  return 1
}

JAVA_HOME_FOUND="$(find_java_home || true)"
if [ -z "$JAVA_HOME_FOUND" ]; then echo "[ERROR] 未找到 JDK 21+，请设置 JAVA_HOME" >&2; exit 1; fi
export JAVA_HOME="$JAVA_HOME_FOUND"
info "Java : $JAVA_HOME"

MVN_BIN="$(find_mvn || true)"
if [ -z "$MVN_BIN" ]; then echo "[ERROR] 未找到 Maven（mvn）" >&2; exit 1; fi
info "Maven: $MVN_BIN"

NPM_BIN="$(find_npm || true)"
if [ -z "$NPM_BIN" ]; then echo "[ERROR] 未找到 npm，请安装 Node.js 18+" >&2; exit 1; fi
info "npm  : $NPM_BIN"

if ! docker version --format '{{.Server.Version}}' >/dev/null 2>&1; then
  echo "[ERROR] Docker 未就绪：请先启动 Docker Desktop" >&2
  exit 1
fi
info "Docker: $(docker version --format '{{.Server.Version}}')"

# ---------- 2. 获取源码 ----------
step "获取源码（版本 $VERSION）"
if [ -n "$SOURCE_DIR" ]; then
  SRC="$(cd "$SOURCE_DIR" && pwd)"
  [ -f "$SRC/backend/pom.xml" ] || { echo "[ERROR] SourceDir 不是 home-inventory 工程：$SRC" >&2; exit 1; }
  info "使用本地源码：$SRC（跳过 GitHub 克隆）"
else
  if ! command -v git >/dev/null 2>&1; then echo "[ERROR] 未找到 git" >&2; exit 1; fi
  if [ -d "$RUN_DIR/.git" ]; then
    info "更新 GitHub 仓库：$REPO_URL -> $RUN_DIR"
    git -C "$RUN_DIR" remote set-url origin "$REPO_URL"
    git -C "$RUN_DIR" fetch --tags --prune
  else
    rm -rf "$RUN_DIR"
    mkdir -p "$(dirname "$RUN_DIR")"
    info "克隆 GitHub 仓库：$REPO_URL -> $RUN_DIR"
    git clone "$REPO_URL" "$RUN_DIR"
  fi
  tag="v$VERSION"
  if git -C "$RUN_DIR" rev-parse -q --verify "refs/tags/$tag" >/dev/null 2>&1; then
    git -C "$RUN_DIR" checkout -f "$tag"
    info "已切换到标签 $tag"
  else
    git -C "$RUN_DIR" checkout -f
    echo "[WARN] 未找到标签 $tag，使用默认分支源码（请确认仓库 pom 版本与 Version=$VERSION 一致）" >&2
  fi
  SRC="$RUN_DIR"
fi
mkdir -p "$(dirname "$RUN_DIR")"
RUN_DIR="$(cd "$(dirname "$RUN_DIR")" && pwd)/$(basename "$RUN_DIR")"

# ---------- 3. 构建后端 ----------
step "构建后端（mvn clean package）"
MVN_ARGS=(-B clean package)
[ "$SKIP_TESTS" -eq 1 ] && MVN_ARGS+=(-DskipTests)
(cd "$SRC/backend" && "$MVN_BIN" "${MVN_ARGS[@]}")

ARTIFACTS=(
  "backend/inventory-eureka-server/target/inventory-eureka-server-$VERSION.jar"
  "backend/inventory-gateway/target/inventory-gateway-$VERSION.jar"
  "backend/inventory-service/target/inventory-service-$VERSION.jar"
  "frontend/dist"
)

# ---------- 4. 构建前端 ----------
step "构建前端（npm ci + npm run build）"
(
  cd "$SRC/frontend"
  if [ -f package-lock.json ]; then
    "$NPM_BIN" ci --prefer-offline --no-audit --no-fund
  else
    "$NPM_BIN" install --prefer-offline --no-audit --no-fund
  fi
  "$NPM_BIN" run build
)

# ---------- 5. 校验产物并同步到运行目录 ----------
step "校验构建产物"
for rel in "${ARTIFACTS[@]}"; do
  [ -e "$SRC/$rel" ] || { echo "[ERROR] 缺少构建产物：$rel（请检查版本号 $VERSION 与 pom/package 是否一致）" >&2; exit 1; }
  info "OK  $rel"
done

if [ "$SRC" != "$RUN_DIR" ]; then
  info "同步构建产物到容器挂载目录：$RUN_DIR"
  for rel in "${ARTIFACTS[@]}"; do
    dest="$RUN_DIR/$rel"
    mkdir -p "$(dirname "$dest")"
    rm -rf "$dest"
    cp -a "$SRC/$rel" "$dest"
  done
fi

# ---------- 6. Docker 启动 ----------
step "启动 Docker 容器"
if ! docker network ls --format '{{.Name}}' | grep -qx 'shared'; then
  info "创建外部网络 shared"
  docker network create shared >/dev/null
fi
if [ "$DO_PULL" -eq 1 ]; then
  (cd "$DEPLOY_DIR" && docker compose pull)
fi
(cd "$DEPLOY_DIR" && INVENTORY_VERSION="$VERSION" docker compose up -d --remove-orphans)

# ---------- 7. 健康检查 ----------
step "等待服务就绪（登录接口连通性检查，最长约 120 秒）"
READY=0
for _ in $(seq 1 60); do
  body="$(curl -s --max-time 5 -X POST "http://localhost:$BASE_PORT/api/auth/login" \
    -H 'Content-Type: application/json' \
    -d '{"username":"admin","password":"123456"}' || true)"
  case "$body" in
    *'"code":"0"'*'"token"'*) READY=1; break ;;
  esac
  sleep 2
done
if [ "$READY" -ne 1 ]; then
  (cd "$DEPLOY_DIR" && docker compose ps) || true
  echo "[ERROR] 服务未在预期时间内就绪，请查看日志：cd \"$DEPLOY_DIR\" && docker compose logs --tail=200" >&2
  exit 1
fi
ok "全链路就绪（Nginx → Gateway → Service → H2）"

cat <<EOF

============================================================
 home-inventory 发布完成（版本 $VERSION）
   前端入口 : http://localhost:$BASE_PORT/
   网关直连 : http://localhost:6081/api/
   Eureka   : http://localhost:8761/  |  :8762/  |  :8763/
   运行目录 : $RUN_DIR
   停止服务 : cd "$DEPLOY_DIR" && docker compose down
============================================================

池老师出品
EOF
