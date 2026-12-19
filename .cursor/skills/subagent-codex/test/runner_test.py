"""Run with python3 test/runner_test.py. No real model calls."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import time
import unittest

SCRIPTS = Path(__file__).resolve().parents[1] / "scripts"
RUN = SCRIPTS / "run-codex-job.sh"
STOP = SCRIPTS / "stop-codex-job.sh"

FAKE = r'''#!/usr/bin/env bash
set -eu
while [[ "$1" != -o ]]; do shift; done
out="$2"
cat >"$out.stdin"
case "$MODE" in
  ok) printf 'turn interrupted\ncodex\nOK\n'; echo OK >"$out" ;;
  need) printf '\n CODEX_NEEDS_INPUT: 哪个提交？\n' >"$out" ;;
  empty) printf ' \t\n' >"$out" ;;
  interrupt) echo partial >"$out"; echo 'turn interrupted' ;;
  killed) kill -KILL $$ ;;
  slow|stubborn)
    trap 'exit 42' TERM
    if [[ "$MODE" == stubborn ]]; then trap '' TERM; fi
    touch "$out.ready"
    for ((i=0; i<200; i++)); do sleep .05 || true; done ;;
esac
printf 'tokens used\n1,234\n'
'''


def until(condition):
    for _ in range(300):
        if condition():
            return
        time.sleep(.02)
    raise AssertionError("timed out waiting for runner")


class RunnerTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.cli = self.root / "codex"
        self.cli.write_text(FAKE)
        self.cli.chmod(0o700)

    def start(self, mode, detached=False):
        self.job = self.root / (mode + str(detached))
        self.job.mkdir()
        prompt = self.job / "prompt.txt"
        prompt.write_text("原始任务\n")
        self.status = self.job / "status.json"
        self.lock = self.job / ".run.lock"
        self.pidfile = self.job / "codex.pid"
        args = [RUN, self.job, "--sandbox", "read-only"]
        if detached:
            args.append("--detach")
        proc = subprocess.Popen([*args, prompt], cwd=self.root,
                                env=dict(os.environ, MODE=mode, CODEX_BIN=str(self.cli)))
        if detached:
            self.assertEqual(proc.wait(5), 0)
        return proc

    def check(self, phase, code):
        until(lambda: not self.lock.exists())
        self.assertFalse(self.pidfile.exists())
        raw = self.status.read_bytes()
        data = json.loads(raw)
        self.assertEqual((data["phase"], data["exitCode"]), (phase, code))
        self.assertGreaterEqual(data["durationSec"], 0)
        subprocess.run([STOP, self.job], check=True, timeout=5)
        self.assertEqual(self.status.read_bytes(), raw)
        return data

    def test_outcomes(self):
        for mode, phase, rc, code in [
            ("ok", "completed", 0, 0), ("empty", "failed", 1, 0),
            ("need", "needs_input", 4, 0), ("interrupt", "failed", 1, 0),
            ("killed", "failed", 137, 137),
        ]:
            for detached in (False, True):
                with self.subTest(mode=mode, detached=detached):
                    proc = self.start(mode, detached)
                    self.assertEqual(proc.wait(5), 0 if detached else rc)
                    data = self.check(phase, code)
                    if mode != "killed":
                        self.assertEqual(data["tokensUsed"], 1234)
                    self.assertEqual((self.job / "prompt.txt").read_text(), "原始任务\n")
                    sent = (self.job / "last-message.txt.stdin").read_text()
                    self.assertTrue(sent.startswith("Role: Codex Worker\n"))
                    self.assertTrue(sent.endswith("原始任务\n"))
                    self.assertFalse((self.job / "result.md").exists())

    def test_stop(self):
        for detached, mode, reason, code in [
            (True, "stubborn", '用户"取消"', 137),
            (False, "slow", "", 42),
            (True, "slow", "signal", 42),
        ]:
            with self.subTest(detached=detached, reason=reason):
                proc = self.start(mode, detached)
                until(lambda: self.pidfile.exists() and (self.job / "last-message.txt.ready").exists())
                raw = self.status.read_bytes()
                self.assertEqual(subprocess.run([RUN, self.job], timeout=5).returncode, 3)
                self.assertEqual(self.status.read_bytes(), raw)
                if reason == "signal":
                    os.kill(json.loads(raw)["wrapperPid"], 15)
                else:
                    subprocess.run([STOP, self.job, "--reason", reason], check=True, timeout=8)
                self.assertEqual(proc.wait(5), 0 if detached else code)
                self.assertEqual(self.check("stopped", code)["reason"], reason)

    def test_stale_pid(self):
        with subprocess.Popen(["sleep", "10"]) as sleeper:
            try:
                (self.root / "codex.pid").write_text(f"{sleeper.pid}\n")
                (self.root / ".run.lock").touch()
                status = self.root / "status.json"
                status.write_text(json.dumps(dict(phase="running", pid=sleeper.pid, wrapperPid=1)))
                subprocess.run([STOP, self.root], check=True, timeout=5)
                self.assertIsNone(sleeper.poll())
                self.assertFalse((self.root / ".stop-request").exists())
            finally:
                sleeper.terminate()


if __name__ == "__main__":
    unittest.main()
