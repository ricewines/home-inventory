#!/usr/bin/env bash
# ================================================================
# 一键启动本地 3 节点 Eureka 集群（仅本地联调集群时使用；日常调试直接单机启动即可）
# 使用 chixuehuidocker 集群配置 + EUREKA_* 环境变量覆盖为 localhost:5110/5111/5112
# 用法：scripts/start-cluster.sh
# 兼容：Linux / macOS / Windows Git Bash
# 作者：池老师
# ================================================================
set -euo pipefail

MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$MODULE_DIR"

LOG_DIR="$MODULE_DIR/logs"
mkdir -p "$LOG_DIR"

# ---------- 解析 java（>= 21）----------
resolve_java() {
  local candidates=()
  if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    candidates+=("$JAVA_HOME/bin/java")
  elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java.exe" ]; then
    candidates+=("$JAVA_HOME/bin/java.exe")
  fi
  candidates+=("$HOME/.jdks/ms-21.0.13.1/bin/java.exe" "$HOME/.jdks/ms-21.0.13.1/bin/java")
  for d in "$HOME"/.jdks/ms-21* "$HOME"/.jdks/*21*; do
    [ -x "$d/bin/java" ] && candidates+=("$d/bin/java")
    [ -x "$d/bin/java.exe" ] && candidates+=("$d/bin/java.exe")
  done
  candidates+=("$(command -v java 2>/dev/null || true)")

  for c in "${candidates[@]}"; do
    [ -n "$c" ] && [ -x "$c" ] || continue
    local major
    major="$("$c" -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)"
    if [ -n "$major" ] && [ "$major" -ge 21 ]; then
      echo "$c"
      return 0
    fi
  done
  return 1
}

# ---------- 解析 mvn（仅构建时需要）----------
resolve_mvn() {
  if command -v mvn >/dev/null 2>&1; then
    command -v mvn
    return 0
  fi
  local candidates=(
    "$HOME/.workbuddy/binaries/maven/apache-maven-3.10.1/bin/mvn"
    "$HOME/.workbuddy/binaries/maven/apache-maven-3.10.1/bin/mvn.cmd"
  )
  for c in "${candidates[@]}"; do
    [ -x "$c" ] && { echo "$c"; return 0; }
  done
  return 1
}

JAVA_BIN="$(resolve_java || true)"
if [ -z "$JAVA_BIN" ]; then
  echo "[ERROR] 未找到 JDK 21+，请先设置 JAVA_HOME 指向 JDK 21" >&2
  exit 1
fi
echo "[INFO] Java: $JAVA_BIN"

# ---------- 定位 jar，不存在则打包 ----------
find_jar() {
  ls "$MODULE_DIR"/target/inventory-eureka-server-*.jar 2>/dev/null \
    | grep -v -- '-sources\.jar$' | grep -v -- '-plain\.jar$' | head -1 || true
}
JAR="$(find_jar)"
if [ -z "$JAR" ]; then
  echo "[INFO] 未找到可执行 jar，开始打包 inventory-eureka-server ..."
  MVN_BIN="$(resolve_mvn || true)"
  if [ -z "$MVN_BIN" ]; then
    echo "[ERROR] 未找到 mvn，请先安装 Maven 3.9+ 或手动执行 mvn -pl inventory-eureka-server -am -DskipTests package" >&2
    exit 1
  fi
  JAVA_HOME="$(dirname "$(dirname "$JAVA_BIN")")" "$MVN_BIN" -q -pl inventory-eureka-server -am -DskipTests package
  JAR="$(find_jar)"
fi
if [ -z "$JAR" ]; then
  echo "[ERROR] 打包后仍未找到 inventory-eureka-server-*.jar" >&2
  exit 1
fi

# ---------- 端口占用检查 ----------
port_in_use() {
  local port="$1"
  if command -v ss >/dev/null 2>&1; then
    ss -ltn 2>/dev/null | grep -q "[:.]$port[[:space:]]"
  elif command -v netstat >/dev/null 2>&1; then
    netstat -ano 2>/dev/null | grep -qE "[:.]$port[[:space:]].*LISTEN"
  else
    return 1
  fi
}

# ---------- 启动单个 peer ----------
start_peer() {
  local profile="$1" port="$2"
  local pid_file="$LOG_DIR/$profile.pid"
  local log_file="$LOG_DIR/$profile.log"

  if port_in_use "$port"; then
    echo "[WARN] 端口 $port 已被占用，跳过 $profile（请先停止占用进程或执行 stop-cluster.sh）"
    return 0
  fi

  # 集群配置位于 application.yml 的 chixuehuidocker profile 段，通过 EUREKA_* 覆盖为 localhost 端口
  local zone="" other op
  for other in 5110 5111 5112; do
    op="$other"
    [ "$op" = "$port" ] && continue
    zone="${zone:+$zone,}http://localhost:$op/eureka/"
  done

  echo "[INFO] 启动 $profile (port $port) ..."
  EUREKA_PORT="$port" \
  EUREKA_HOST="localhost" \
  EUREKA_MY_URL="http://localhost:$port/eureka/" \
  EUREKA_DEFAULT_ZONE="$zone" \
  nohup "$JAVA_BIN" -jar "$JAR" --spring.profiles.active="chixuehuidocker,$profile" >"$log_file" 2>&1 &
  echo $! >"$pid_file"
}

start_peer peer1 5110
start_peer peer2 5111
start_peer peer3 5112

# ---------- 等待健康检查通过 ----------
echo "[INFO] 等待三节点就绪 ..."
FAILED=0
for peer in peer1:5110 peer2:5111 peer3:5112; do
  name="${peer%%:*}"
  port="${peer##*:}"
  ok=""
  for _ in $(seq 1 60); do
    body="$(curl -s --max-time 2 "http://localhost:$port/actuator/health" || true)"
    case "$body" in
      *'"status":"UP"'*) ok=1; break ;;
    esac
    sleep 1
  done
  if [ -n "$ok" ]; then
    echo "  [UP]   $name  http://localhost:$port  (Eureka: http://localhost:$port/)"
  else
    echo "  [DOWN] $name  http://localhost:$port  启动超时，见日志 $LOG_DIR/$name.log"
    FAILED=1
  fi
done

if [ "$FAILED" -ne 0 ]; then
  echo "[ERROR] 部分节点未就绪，请查看 $LOG_DIR/ 下日志" >&2
  exit 1
fi

echo
echo "[OK] Eureka 集群已启动（3 节点对等复制）"
echo "     Eureka 控制台：http://localhost:5110/  |  http://localhost:5111/  |  http://localhost:5112/"
echo "     日志目录：$LOG_DIR"
echo "     停止集群：$MODULE_DIR/scripts/stop-cluster.sh"
