#!/usr/bin/env bash
# ================================================================
# 停止 Eureka 3 节点集群（按 logs/peerN.pid 停止）
# 用法：scripts/stop-cluster.sh
# 作者：池老师
# ================================================================
set -uo pipefail

MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG_DIR="$MODULE_DIR/logs"

stop_pid() {
  local pid="$1"
  if [ -z "$pid" ] || ! kill -0 "$pid" 2>/dev/null; then
    return 1
  fi
  if kill "$pid" 2>/dev/null; then
    for _ in $(seq 1 20); do
      kill -0 "$pid" 2>/dev/null || return 0
      sleep 1
    done
  fi
  # Git Bash / Windows 兜底
  if command -v taskkill >/dev/null 2>&1; then
    taskkill //PID "$pid" //F >/dev/null 2>&1 && return 0
  fi
  kill -9 "$pid" 2>/dev/null && return 0
  return 1
}

STOPPED=0
for name in peer1 peer2 peer3; do
  pid_file="$LOG_DIR/$name.pid"
  [ -f "$pid_file" ] || continue
  pid="$(cat "$pid_file" 2>/dev/null || true)"
  if stop_pid "$pid"; then
    echo "[STOP] $name (pid $pid) 已停止"
    STOPPED=1
  else
    echo "[SKIP] $name (pid $pid) 未运行"
  fi
  rm -f "$pid_file"
done

# 兜底：按命令行特征清理残留进程（仅限本模块 jar）
if command -v wmic >/dev/null 2>&1; then
  wmic process where "commandline like '%inventory-eureka-server%' and commandline like '%spring.profiles.active%'" call terminate >/dev/null 2>&1 || true
fi

if [ "$STOPPED" -eq 0 ]; then
  echo "[INFO] 未发现运行中的集群节点"
else
  echo "[OK] Eureka 集群已停止"
fi
