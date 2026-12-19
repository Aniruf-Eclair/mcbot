#!/usr/bin/env bash
# Run one local `codex exec` job with on-disk lifecycle for orchestrators.
set -euo pipefail

usage() {
  cat <<'EOF'
Usage: run-codex-job.sh <run-dir> [options] [prompt-file]

Options:
  --model MODEL     Default: gpt-6.3-astra (or CODEX_SUBAGENT_MODEL)
  --effort EFFORT   model_reasoning_effort (default: high)
  --cwd DIR         Codex -C working root (default: git top-level or pwd)
  --sandbox MODE    read-only | workspace-write | danger-full-access (default:
                    danger-full-access = 用户「无沙箱」；勿改默认 workspace-write)
  --detach          Spawn codex in background; exit 0 when started (monitor status.json)
  -h, --help

Prompt from prompt-file, or stdin when omitted or "-".
If prompt-file is already <run-dir>/prompt.txt, it is used in place (no copy).
EOF
}

if [[ $# -lt 1 ]]; then usage; exit 2; fi

RUN_DIR="$(mkdir -p "$1" && cd "$1" && pwd)"
shift

MODEL="${CODEX_SUBAGENT_MODEL:-gpt-6.3-astra}"
EFFORT="${CODEX_SUBAGENT_EFFORT:-high}"
WORKDIR=""
SANDBOX="danger-full-access"
DETACH=0
PROMPT_FILE=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --model) MODEL="$2"; shift 2 ;;
    --effort) EFFORT="$2"; shift 2 ;;
    --cwd) WORKDIR="$2"; shift 2 ;;
    --sandbox) SANDBOX="$2"; shift 2 ;;
    --detach) DETACH=1; shift ;;
    -h|--help) usage; exit 0 ;;
    -*) echo "unknown option: $1" >&2; exit 2 ;;
    *) PROMPT_FILE="$1"; shift ;;
  esac
done

STATUS="$RUN_DIR/status.json"
LOG="$RUN_DIR/codex.stdout.log"
LAST="$RUN_DIR/last-message.txt"
PIDFILE="$RUN_DIR/codex.pid"
PROMPT_DEST="$RUN_DIR/prompt.txt"
LOCK="$RUN_DIR/.run.lock"

STARTED_AT="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"
STARTED_EPOCH="$(date +%s)"

write_status() {
  local phase="$1"
  local json_tail="${2:-}"
  local ts tmp
  ts="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"
  tmp="$STATUS.tmp.$$"
  mkdir -p "$RUN_DIR"
  if [[ -n "$json_tail" ]]; then
    printf '%s\n' "{\"phase\":\"$phase\",\"updatedAt\":\"$ts\",\"startedAt\":\"$STARTED_AT\",$json_tail}" >"$tmp"
  else
    printf '%s\n' "{\"phase\":\"$phase\",\"updatedAt\":\"$ts\",\"startedAt\":\"$STARTED_AT\"}" >"$tmp"
  fi
  mv "$tmp" "$STATUS"
}

read_tokens_used() {
  local n
  n="$(awk '/^tokens used$/ { getline; gsub(/,/,""); print; exit }' "$LOG" 2>/dev/null || true)"
  if [[ "$n" =~ ^[0-9]+$ ]]; then
    echo "$n"
  fi
}

timing_json_tail() {
  local completed_at completed_epoch duration tokens_extra="" tokens
  completed_at="$(date -u +"%Y-%m-%dT%H:%M:%SZ")"
  completed_epoch="$(date +%s)"
  duration=$((completed_epoch - STARTED_EPOCH))
  tokens="$(read_tokens_used)"
  if [[ -n "$tokens" ]]; then
    tokens_extra=",\"tokensUsed\":$tokens"
  fi
  printf '"completedAt":"%s","durationSec":%s%s' "$completed_at" "$duration" "$tokens_extra"
}

resolve_codex() {
  if [[ -n "${CODEX_BIN:-}" && -x "${CODEX_BIN}" ]]; then
    echo "${CODEX_BIN}"
    return 0
  fi
  local c
  for c in \
    "$(command -v codex 2>/dev/null || true)" \
    /opt/homebrew/bin/codex \
    /usr/local/bin/codex \
    /Applications/Codex.app/Contents/Resources/codex \
    /Applications/ChatGPT.app/Contents/Resources/codex-cli/CodexCLI.app/Contents/MacOS/codex; do
    if [[ -n "$c" && -x "$c" ]]; then
      echo "$c"
      return 0
    fi
  done
  return 1
}

# The owner alone publishes state. Never replace a live or finished run.
if ! ( set -o noclobber; echo "$$" >"$LOCK" ) 2>/dev/null; then
  echo "run exists or locked; use a new RUN_ID" >&2
  exit 3
fi
trap 'rm -f "$LOCK"' EXIT
if [[ -e "$STATUS" || -e "$PIDFILE" ]]; then
  echo "run exists; use a new RUN_ID" >&2
  exit 3
fi
STOP="$RUN_DIR/.stop-request"
STOP_SCRIPT="$(cd "$(dirname "$0")" && pwd)/stop-codex-job.sh"

CODEX="$(resolve_codex)" || {
  write_status "failed" "\"error\":\"未找到本机 Codex；设置 CODEX_BIN 或安装 ChatGPT 自带 CLI\",$(timing_json_tail)"
  exit 127
}

if [[ -z "$WORKDIR" ]]; then
  if git rev-parse --show-toplevel &>/dev/null; then
    WORKDIR="$(git rev-parse --show-toplevel)"
  else
    WORKDIR="$(pwd)"
  fi
fi

write_status "created" "\"model\":\"$MODEL\",\"effort\":\"$EFFORT\",\"cwd\":\"$WORKDIR\",\"codex\":\"$CODEX\""

install_prompt() {
  if [[ -n "$PROMPT_FILE" && "$PROMPT_FILE" != "-" ]]; then
    local src dir base
    dir="$(cd "$(dirname "$PROMPT_FILE")" && pwd)"
    base="$(basename "$PROMPT_FILE")"
    src="$dir/$base"
    if [[ "$src" == "$PROMPT_DEST" ]]; then
      :
    else
      cp "$src" "$PROMPT_DEST"
    fi
  elif [[ ! -t 0 ]]; then
    cat >"$PROMPT_DEST"
  else
    write_status "failed" "\"error\":\"no prompt (pass a file or stdin)\",$(timing_json_tail)"
    exit 2
  fi
}

install_prompt

if [[ ! -s "$PROMPT_DEST" ]]; then
  write_status "failed" "\"error\":\"empty prompt\",$(timing_json_tail)"
  exit 2
fi

codex_argv=(
  exec
  -m "$MODEL"
  -c "model_reasoning_effort=$EFFORT"
  -c approval_policy=never
  -C "$WORKDIR"
  -s "$SANDBOX"
  -o "$LAST"
  --skip-git-repo-check
  -
)

worker_prompt() {
  cat <<'ROLE'
Role: Codex Worker
你是主会话直属的非交互执行子代理。直接执行下方已明确授权的范围，不重复确认，不再派工或递归启动脚本，不调用提问工具。
不得推断额外授权。确实缺少必要信息或授权时，停止操作，最终只输出一行 CODEX_NEEDS_INPUT: 具体问题
仅在最终回复中报告结果。result.md 由外层 Worker 写入，即使任务正文要求也不要自行写入。

ROLE
  cat "$PROMPT_DEST"
}

run_job() {
  local code=0 phase=completed extra="" interrupted=0 owner
  trap 'rm -f "$PIDFILE" "$LOCK" "$STOP"' EXIT
  # Bash 3.2 keeps $$ unchanged in a detached subshell.
  owner="$(sh -c 'echo "$PPID"')"
  trap 'interrupted=1' TERM INT
  : >"$LAST"
  "$CODEX" "${codex_argv[@]}" < <(worker_prompt) >"$LOG" 2>&1 &
  CODEX_PID=$!
  write_status "running" "\"pid\":$CODEX_PID,\"wrapperPid\":$owner"
  echo "$CODEX_PID" >"$PIDFILE"
  trap 'interrupted=1; trap "" TERM INT; bash "$STOP_SCRIPT" "$RUN_DIR" --reason signal --signal-only' TERM INT
  if [[ $interrupted == 1 ]]; then
    trap '' TERM INT
    bash "$STOP_SCRIPT" "$RUN_DIR" --reason signal --signal-only
    interrupted=0
  fi
  wait "$CODEX_PID" || code=$?
  # A trapped signal interrupts bash wait before it returns the child status.
  if [[ $interrupted == 1 ]]; then
    wait "$CODEX_PID" && code=0 || code=$?
  fi
  trap '' TERM INT
  rm -f "$PIDFILE"
  if [[ -f "$STOP" ]]; then
    phase=stopped
    extra=",\"reason\":$(cat "$STOP")"
  elif tail -n 6 "$LOG" | awk '
    NF { if ($0 == "tokens used") before_tokens=last; last=$0 }
    END {exit !(last == "turn interrupted" ||
      (last ~ /^[0-9,]+$/ && before_tokens == "turn interrupted"))}
  '; then
    phase=failed
    extra=',"reason":"turn interrupted"'
  elif [[ $code == 137 ]]; then
    phase=failed
  elif awk 'NF {found=($0 ~ /^[[:space:]]*CODEX_NEEDS_INPUT:/); exit} END {exit !found}' "$LAST"; then
    phase=needs_input
  elif [[ $code -ne 0 ]]; then
    phase=failed
  elif ! grep -q '[^[:space:]]' "$LAST"; then
    phase=failed
    extra=',"reason":"empty last message"'
  fi
  write_status "$phase" "\"exitCode\":$code,\"lastMessage\":\"$LAST\",\"log\":\"$LOG\"$extra,$(timing_json_tail)"
  [[ $phase != needs_input ]] || return 4
  [[ $phase == completed || $code != 0 ]] || return 1
  return "$code"
}

if [[ "$DETACH" == 1 ]]; then
  trap - EXIT
  # Explicit subshell ensures Bash 3.2 runs the cleanup trap.
  (run_job; exit 0) </dev/null >/dev/null 2>&1 &
else
  run_job
fi
