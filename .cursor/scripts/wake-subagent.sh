#!/usr/bin/env bash
# Bound to one background subagent. Every WAKE_INTERVAL_SEC (default 180),
# print one sentinel so the parent session's notify_on_output can wake.
# If that subagent's transcript ends first, exit without another sentinel.
set -euo pipefail

ID="${1:?usage: wake-subagent.sh <agent-id>}"
if [[ ! "$ID" =~ ^[A-Za-z0-9._-]+$ ]]; then
  echo "wake-subagent: bad agent id" >&2
  exit 2
fi

INTERVAL="${WAKE_INTERVAL_SEC:-180}"
POLL="${WAKE_POLL_SEC:-5}"
if [[ ! "$INTERVAL" =~ ^[1-9][0-9]*$ || ! "$POLL" =~ ^[1-9][0-9]*$ ]]; then
  echo "wake-subagent: interval and poll must be positive integers" >&2
  exit 2
fi
if (( POLL > INTERVAL )); then
  POLL="$INTERVAL"
fi

PIDFILE="/tmp/mcbot-wake-subagent-${ID}.pid"
if [[ -f "$PIDFILE" ]]; then
  old="$(cat "$PIDFILE" 2>/dev/null || true)"
  if [[ "$old" =~ ^[0-9]+$ ]] && kill -0 "$old" 2>/dev/null; then
    exit 0
  fi
fi
printf '%s\n' "$$" >"$PIDFILE"
trap 'rm -f "$PIDFILE"' EXIT

file_size() {
  stat -f %z "$1" 2>/dev/null || stat -c %s "$1"
}

find_transcript() {
  find "${HOME}/.cursor/projects" \
    -path "*/agent-transcripts/*/subagents/${ID}.jsonl" \
    -print -quit 2>/dev/null || true
}

transcript=""
start_size=0
snapped=0
elapsed=0
grace_done=0

while true; do
  if [[ -z "$transcript" || ! -f "$transcript" ]]; then
    transcript="$(find_transcript)"
  fi
  if [[ -n "$transcript" && -f "$transcript" ]]; then
    size="$(file_size "$transcript")"
    if (( ! snapped )); then
      start_size="$size"
      snapped=1
    fi
    last="$(tail -n 1 "$transcript" 2>/dev/null || true)"
    if [[ "$last" == *'"type":"turn_ended"'* ]]; then
      if (( size > start_size )); then
        exit 0
      fi
      if (( grace_done && size == start_size )); then
        exit 0
      fi
    fi
  fi
  sleep "$POLL"
  grace_done=1
  elapsed=$((elapsed + POLL))
  if (( elapsed >= INTERVAL )); then
    printf '%s\n' "AGENT_LOOP_TICK_subagent_${ID} {\"prompt\":\"后台子代理 ${ID} 仍在运行。它已结束就读结果并收尾，不要再开唤醒脚本。仍在跑就结束本轮继续等，不要另派子代理，也不要 AwaitShell。\"}"
    elapsed=0
  fi
done
