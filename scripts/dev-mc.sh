#!/usr/bin/env bash
# dev-mc.sh — 启动 dev Minecraft 客户端；关闭后自动增量编译（有改动才重新构建）并再次启动。
#
# 用法:
#   scripts/dev-mc.sh            前台循环运行（Ctrl+C 结束循环并停止当前客户端）
#   scripts/dev-mc.sh --once     只启动一次，退出后不重启
#   scripts/dev-mc.sh --daemon   后台循环运行，日志写入 run/dev-mc.log
#   scripts/dev-mc.sh --stop     停止后台循环及其拉起的 Gradle / Minecraft 进程
#   scripts/dev-mc.sh --status   查看后台循环状态
#
# 环境变量:
#   MCBOT_DEV_WORLD         存档名（默认 mcbot-dev-control）
#   MCBOT_DEV_RESTART_DELAY 退出后重启前等待秒数（默认 2）
#   MCBOT_DEV_LOG           后台日志路径（默认 run/dev-mc.log）
set -uo pipefail

SCRIPT_PATH="${BASH_SOURCE[0]}"
SCRIPT_DIR="$(cd "$(dirname "$SCRIPT_PATH")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
SCRIPT_ABS="$SCRIPT_DIR/$(basename "$SCRIPT_PATH")"

cd "$ROOT" || exit 1

MODE="loop"
case "${1:-}" in
  --once) MODE="once" ;;
  --daemon) MODE="daemon" ;;
  --stop) MODE="stop" ;;
  --status) MODE="status" ;;
  --supervise) MODE="supervise" ;;
  -h|--help)
    sed -n '2,14p' "$0" | sed 's/^# \{0,1\}//'
    exit 0
    ;;
  "")
    ;;
  *)
    echo "dev-mc: unknown argument: $1" >&2
    sed -n '2,14p' "$0" | sed 's/^# \{0,1\}//' >&2
    exit 2
    ;;
esac

WORLD="${MCBOT_DEV_WORLD:-mcbot-dev-control}"
RESTART_DELAY="${MCBOT_DEV_RESTART_DELAY:-2}"
LOG_FILE="${MCBOT_DEV_LOG:-$ROOT/run/dev-mc.log}"
PID_FILE="$ROOT/run/.dev-mc.pid"

resolve_java() {
  if [[ -x /usr/libexec/java_home ]]; then
    local java17
    java17="$(/usr/libexec/java_home -v 17 2>/dev/null || true)"
    if [[ -n "$java17" ]]; then
      export JAVA_HOME="$java17"
    fi
  fi
  if [[ -n "${JAVA_HOME:-}" ]]; then
    export PATH="$JAVA_HOME/bin:$PATH"
  fi
}

pid_alive() {
  local pid="${1:-}"
  [[ "$pid" =~ ^[0-9]+$ ]] && kill -0 "$pid" 2>/dev/null
}

read_pid() {
  if [[ -f "$PID_FILE" ]]; then
    tr -d '[:space:]' < "$PID_FILE"
  fi
}

kill_tree() {
  local pid="$1" sig="$2" child
  [[ -n "$pid" ]] || return 0
  while read -r child; do
    [[ -n "$child" ]] && kill_tree "$child" "$sig"
  done < <(pgrep -P "$pid" 2>/dev/null || true)
  kill "-$sig" "$pid" 2>/dev/null || true
}

do_stop() {
  local pid
  pid="$(read_pid)"
  if ! pid_alive "$pid"; then
    rm -f "$PID_FILE"
    echo "dev-mc: not running"
    return 0
  fi
  echo "dev-mc: stopping pid $pid (including Gradle / Minecraft children)"
  kill_tree "$pid" TERM
  local i
  for i in $(seq 1 50); do
    pid_alive "$pid" || break
    sleep 0.2
  done
  if pid_alive "$pid"; then
    kill_tree "$pid" KILL
  fi
  rm -f "$PID_FILE"
  echo "dev-mc: stopped"
}

do_status() {
  local pid
  pid="$(read_pid)"
  if pid_alive "$pid"; then
    echo "dev-mc: running (pid $pid)"
    echo "log: $LOG_FILE"
  else
    echo "dev-mc: not running"
    return 1
  fi
}

do_daemon() {
  mkdir -p "$(dirname "$LOG_FILE")" "$(dirname "$PID_FILE")"
  local pid
  pid="$(read_pid)"
  if pid_alive "$pid"; then
    echo "dev-mc: already running (pid $pid); run --stop first" >&2
    exit 1
  fi
  : > "$LOG_FILE"
  nohup "$SCRIPT_ABS" --supervise >>"$LOG_FILE" 2>&1 </dev/null &
  pid=$!
  echo "$pid" > "$PID_FILE"
  echo "dev-mc: started in background (pid $pid)"
  echo "log: $LOG_FILE"
}

run_client_once() {
  echo "[dev-mc] $(date '+%F %T') launch: world=$WORLD"
  ./gradlew --console=plain :platform:forge:runClient \
    -PmcbotDevWorld="$WORLD" \
    -x :platform:forge:syncDevControlTestWorld \
    -x :platform:forge:syncFurinaYsmConfigClient
}

supervise() {
  local once="${1:-0}"
  local launch=0 code=0
  trap 'echo "[dev-mc] $(date "+%F %T") stopping"; exit 0' INT TERM
  while true; do
    launch=$((launch + 1))
    echo "[dev-mc] $(date '+%F %T') start #$launch"
    run_client_once
    code=$?
    echo "[dev-mc] $(date '+%F %T') runClient exited (code=$code)"
    if [[ "$once" == "1" ]]; then
      exit "$code"
    fi
    if [[ "$code" -eq 130 || "$code" -eq 143 ]]; then
      exit 0
    fi
    sleep "$RESTART_DELAY"
  done
}

case "$MODE" in
  stop)
    do_stop
    ;;
  status)
    do_status
    ;;
  daemon)
    resolve_java
    do_daemon
    ;;
  once)
    resolve_java
    supervise 1
    ;;
  supervise)
    resolve_java
    supervise 0
    ;;
  loop)
    resolve_java
    mkdir -p "$(dirname "$PID_FILE")"
    echo "$$" > "$PID_FILE"
    trap 'rm -f "$PID_FILE"' EXIT
    supervise 0
    ;;
esac
