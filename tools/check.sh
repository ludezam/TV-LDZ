#!/usr/bin/env bash
# Validate the Android TV app without release credentials.
set -euo pipefail
cd "$(dirname "$0")/.."
case "${1:-android}" in
  all|android) ;;
  *) echo "Usage: tools/check.sh [android]" >&2; exit 2 ;;
esac

"${PYTHON:-python3}" tools/translate.py --check
"$BASH" build.sh --release --verify

test_dir="$(mktemp -d out/tests.XXXXXX)"
src=app/src/br/com/ldz/tvldz
tests=app/tests/br/com/ldz/tvldz
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -encoding UTF-8 -d "$test_dir" \
  "$src/SpeedTestSampling.java" "$src/GridFocus.java" "$src/RecentTasks.java" \
  "$tests/SpeedTestSamplingTest.java" "$tests/GridFocusTest.java" "$tests/RecentTasksTest.java"
for test in SpeedTestSamplingTest GridFocusTest RecentTasksTest; do
  "${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$test_dir" "br.com.ldz.tvldz.$test"
done
echo "All Android TV checks passed."
