#!/usr/bin/env bash
# 全量构建 + 启动 Python 参考服务与 C++ 服务 + 端到端差分测试。
# 用法：cd server-cpp && ./tests/run_diff.sh
set -uo pipefail
cd "$(dirname "$0")/.."
REPO="$(cd .. && pwd)"
BUILD=${BUILD:-build}

echo "[1/4] 构建 C++ ..."
cmake -S . -B "$BUILD" > /dev/null || exit 1
cmake --build "$BUILD" -j > /dev/null || exit 1

TMP=$(mktemp -d /tmp/wd_diff.XXXXXX)
mkdir -p "$TMP/py" "$TMP/cpp"
echo "[2/4] 启动参考服务 :8001 与 C++ 服务 :8002 （临时目录 $TMP）"
(cd "$TMP/py" && exec python3 -m uvicorn main:app --app-dir "$REPO/server" --host 127.0.0.1 --port 8001) > "$TMP/py.log" 2>&1 &
PY_PID=$!
"$BUILD/word_dungeon_server" --host 127.0.0.1 --port 8002 --data "$REPO/server/data" --db "$TMP/cpp/word_dungeon.db" > "$TMP/cpp.log" 2>&1 &
CPP_PID=$!

ready=0
for _ in $(seq 1 60); do
  if curl -s -o /dev/null http://127.0.0.1:8001/bank/meta && curl -s -o /dev/null http://127.0.0.1:8002/bank/meta; then
    ready=1; break
  fi
  sleep 0.25
done
if [ "$ready" != 1 ]; then
  echo "服务未就绪"; cat "$TMP/py.log" "$TMP/cpp.log"
  kill "$PY_PID" "$CPP_PID" 2>/dev/null
  exit 1
fi

echo "[3/4] 差分测试 ..."
python3 tests/diff_test.py --py http://127.0.0.1:8001 --cpp http://127.0.0.1:8002 \
  --py-db "$TMP/py/word_dungeon.db" --cpp-db "$TMP/cpp/word_dungeon.db"
RC=$?

echo "[4/4] 清理服务进程"
kill "$CPP_PID" 2>/dev/null
kill "$PY_PID" 2>/dev/null
wait "$CPP_PID" 2>/dev/null
wait "$PY_PID" 2>/dev/null
echo "日志与数据库保留在 $TMP"
exit $RC