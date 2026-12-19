#!/usr/bin/env bash
# Request cancellation. The runner owns status.json and reaps the CLI.
set -euo pipefail
RUN_DIR="$(cd "${1:?Usage: stop-codex-job.sh <run-dir> [--reason REASON]}" && pwd)"
shift
REASON=cancelled
SIGNAL_ONLY=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    --reason) REASON="$2"; shift 2 ;;
    --signal-only) SIGNAL_ONLY=1; shift ;;
    *) echo "unknown option: $1" >&2; exit 2 ;;
  esac
done

PIDFILE="$RUN_DIR/codex.pid"
LOCK="$RUN_DIR/.run.lock"
STOP="$RUN_DIR/.stop-request"
# A detached runner may still be starting.
for ((i=0; i<50; i++)); do
  [[ -f "$LOCK" ]] || exit 0
  [[ ! -s "$PIDFILE" ]] || break
  sleep 0.05
done
[[ -s "$PIDFILE" ]] && read -r pid <"$PIDFILE" || exit 0
[[ "$pid" =~ ^[1-9][0-9]+$ ]] && kill -0 "$pid" 2>/dev/null || exit 0
owner="$(JOB_PID="$pid" perl -MJSON::PP -0777 -ne '
  my $s=decode_json($_);
  print $s->{wrapperPid} if $s->{phase} eq "running" && $s->{pid} == $ENV{JOB_PID}
' "$RUN_DIR/status.json")"
is_job() {
  [[ -f "$PIDFILE" && "$owner" =~ ^[1-9][0-9]+$ &&
     "$(ps -p "$pid" -o ppid= | tr -d ' ')" == "$owner" ]]
}
is_job || exit 0
tmp="$(mktemp "$RUN_DIR/.stop.XXXXXX")"
trap 'rm -f "$tmp"' EXIT
perl -MJSON::PP -e 'print JSON::PP->new->allow_nonref->encode($ARGV[0])' -- "$REASON" >"$tmp"
ln "$tmp" "$STOP" 2>/dev/null || [[ -f "$STOP" ]]
if is_job; then
  pkill -TERM -P "$pid" 2>/dev/null || true
  kill -TERM "$pid" 2>/dev/null || true
  for ((i=0; i<20; i++)); do
    kill -0 "$pid" 2>/dev/null || break
    sleep 0.05
  done
  if is_job; then
    pkill -KILL -P "$pid" 2>/dev/null || true
    kill -KILL "$pid" 2>/dev/null || true
  fi
fi
if [[ $SIGNAL_ONLY == 0 ]]; then
  for ((i=0; i<100; i++)); do
    [[ -f "$LOCK" ]] || exit 0
    sleep 0.05
  done
  echo "Runner did not finalize $RUN_DIR" >&2
  exit 1
fi
