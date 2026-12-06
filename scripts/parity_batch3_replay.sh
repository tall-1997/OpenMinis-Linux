#!/usr/bin/env bash
# PARITY 第三批真机回归 —— 场景重放判据固化（升 4）
#
# PARITY 文档（AGENT-LOOP-PARITY-2026-11-12.md §5 第三批）要求：
#   重放 minis-2026-11-12.log 场景：992 条历史 + cargo build 循环 ——
#   核对 ledger 无重执行、compact 触发、hint 形态、插话边界、重启不重播、
#   verifier 行为。
#
# 本脚本把「能在宿主机重放」的部分固化：JVM 回归测试（ParityBatch3Verifier
# RegressionTest）+ 真机 adb 可执行的手动步骤清单。设计原则与
# scripts/ci/check_*.py 一致：判据可机械核对，输出 PASS/FAIL，退出码可进 CI。
#
# 用法：
#   bash scripts/parity_batch3_replay.sh              # JVM 判据（无设备）
#   bash scripts/parity_batch3_replay.sh --device     # 连真机的扩展判据
set -euo pipefail

HERE="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_DIR="$HERE/src/android"
FAILURES=0

pass() { printf 'PASS  %s\n' "$*"; }
fail() { printf 'FAIL  %s\n' "$*"; FAILURES=$((FAILURES + 1)); }

echo '==> [1/4] JVM 回归判据（verifier / 续跑轮形态 / killed 语义 / 计数器复位）'
if (cd "$ANDROID_DIR" && ./gradlew -q :app:testReleaseUnitTest \
    --tests 'com.openminis.app.goal.ParityBatch3VerifierRegressionTest' \
    --tests 'com.openminis.app.goal.GoalCompletionVerifierCommandTest' \
    --tests 'com.openminis.app.goal.GoalManagerCommandVerificationTest' \
    --tests 'com.openminis.app.tools.AgentPlanToolTest' \
    --no-daemon > /tmp/parity_batch3_jvm.log 2>&1); then
  pass 'JVM verifier/command regression suite'
else
  fail 'JVM verifier/command regression suite (tail:)'
  tail -20 /tmp/parity_batch3_jvm.log || true
fi

echo '==> [2/4] 源码锚点：#333 的 stop=kill 链不能被后续批次拆断'
anchor() {
  local file="$1" needle="$2" what="$3"
  if grep -qF "$needle" "$ANDROID_DIR/$file" 2>/dev/null; then
    pass "anchor: $what"
  else
    fail "anchor missing: $what ($file)"
  fi
}
anchor 'app/src/main/java/com/openminis/app/sandbox/PersistentShell.kt' \
  'killCommandTree' 'stop=kill 进程树击杀入口'
anchor 'app/src/main/java/com/openminis/app/sandbox/PersistentShell.kt' \
  '[T-stop-keep-shell]' 'kill 命令不杀 shell 的注释锚'
anchor 'app/src/main/java/com/openminis/app/goal/GoalCompletionVerifier.kt' \
  'MAX_REJECTIONS' 'verifier 拒绝上限'
anchor 'app/src/main/java/com/openminis/app/goal/GoalContinuation.kt' \
  'goal-continuation' '结构化续跑轮 source 标记'
anchor 'app/src/main/java/com/openminis/app/ui/chat/ComposerPlaceholderUi.kt' \
  'T-composer-queued-hint' '输入框排队双态'

echo '==> [3/4] shell-keep 收口：deep-review 批已在 main（PARITY §8 残余 2 已过时）'
if git -C "$HERE" log --format='%B' -100 | grep -q '保 shell'; then
  pass 'deep-review shell-keep 提交在历史中'
else
  # 浅克隆下搜不到提交信息正文时退回源码锚点
  if grep -qF '[T-stop-keep-shell]' \
     "$ANDROID_DIR/app/src/main/java/com/openminis/app/sandbox/PersistentShell.kt"; then
    pass 'deep-review shell-keep 源码锚在场（提交信息浅历史不可见）'
  else
    fail 'shell-keep 既无提交记录也无源码锚'
  fi
fi

echo '==> [4/4] 真机重放清单（--device 时交互执行；否则仅打印判据）'
cat <<'LIST'
  真机判据（对照 PARITY §5）：
  R1. 992 条历史会话打开 → 无通知重播（NoticeLedgerStore 持久）
  R2. cargo build 900s 第 5s 点停止 → 第 6s 进程死（killCommandTree）
      验证命令: while pgrep -f cargo >/dev/null; do sleep 0.2; done && echo DEAD
  R3. 停止后 shell 存活: echo $PWD 与已装包仍在（[T-stop-keep-shell]）
  R4. 运行中输入 → placeholder 显示排队提示（queued hint）
  R5. board 含 verify_command 的步骤: update_goal(op=complete) → exit!=0 时拒绝
  R6. 拒绝回灌轮以 <system-reminder source="goal-continuation"> 开头
LIST

if [ "${1:-}" = '--device' ]; then
  if command -v adb >/dev/null 2>&1; then
    echo '--> R2 停止即杀: 需在真机开 900s 构建后由脚本点停止（手动配合）'
    adb shell 'while pgrep -f cargo >/dev/null; do sleep 0.2; done; echo DEAD' \
      && pass 'R2 cargo 进程在停止后死亡' \
      || fail 'R2 cargo 进程未死'
  else
    fail 'adb 不可用，真机判据跳过'
  fi
fi

echo
if [ "$FAILURES" -eq 0 ]; then
  echo '全部判据通过。'
  exit 0
else
  echo "$FAILURES 项判据失败。"
  exit 1
fi
