#!/usr/bin/env bash

set -euo pipefail

show_usage() {
  cat <<'EOF'
Usage: ./run-ganttproject.sh [--app|--core] [--check]

  --app    Build and launch the full desktop application.
  --core   Launch the core Gradle run task instead of the full app (default).
  --check  Run a non-interactive smoke check and exit.
EOF
}

# Prevent multiple script instances
LOCKFILE="/tmp/run-ganttproject.lock"
cleanup() {
    if [ -n "${BACKEND_PID:-}" ]; then
        echo "Stopping Planovia Backend (PID $BACKEND_PID)..."
        kill $BACKEND_PID 2>/dev/null || true
    fi
    rm -f "$LOCKFILE"
    exit
}

if [ -e "$LOCKFILE" ]; then
    PID=$(cat "$LOCKFILE")
    if kill -0 "$PID" 2>/dev/null; then
        echo "Error: Another instance of run-ganttproject.sh is already running (PID $PID)."
        exit 1
    fi
fi
echo $$ > "$LOCKFILE"
trap cleanup EXIT INT TERM

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
cd "$script_dir"

mode="core"
check_only=0

for arg in "$@"; do
  case "$arg" in
    --app)
      mode="app"
      ;;
    --core)
      mode="core"
      ;;
    --check)
      check_only=1
      ;;
    -h|--help)
      show_usage
      exit 0
      ;;
    *)
      echo "Unknown option: $arg" >&2
      show_usage >&2
      exit 1
      ;;
  esac
done

if [[ ! -x ./gradlew ]]; then
  echo "Error: ./gradlew was not found or is not executable." >&2
  exit 1
fi

# Safe Gradle options
GRADLE_OPTS="-Dorg.gradle.jvmargs=-Xmx1024m -Dorg.gradle.parallel=false -Dorg.gradle.workers.max=2"
gradle_args=(-Pgpcloud=local)
gradle_opts=(--no-daemon --no-parallel)

if [[ "$check_only" -eq 1 ]]; then
  exec ./gradlew $GRADLE_OPTS -Pgpcloud=local run --args='--help'
fi

echo "Starting Planovia Backend..."
check_port() {
  nc -z 127.0.0.1 8080 >/dev/null 2>&1
}

if check_port; then
  echo "Backend appears to be already listening on 127.0.0.1:8080 — skipping start."
  UP=1
else
  # Avoid cleaning every time, just run
  ./gradlew $GRADLE_OPTS :planovia-backend:run > planovia-backend.log 2>&1 &
  BACKEND_PID=$!
  # Give it a name to find it later if needed
  echo $BACKEND_PID > /tmp/planovia-backend.pid
fi

echo "Waiting for backend to be ready (http://127.0.0.1:8080/api/health)..."
for i in {1..30}; do
  if curl -s http://127.0.0.1:8080/api/health 2>/dev/null | grep -q "ok"; then
    echo "Backend is UP!"
    UP=1
    break
  fi
  echo -n "."
  sleep 2
done

if [[ -z "${UP:-}" ]]; then
  echo "Backend failed to start! Last 20 lines of planovia-backend.log:"
  tail -n 20 planovia-backend.log
  exit 1
fi

# Function to check if UI is already running
is_ui_running() {
  pgrep -f "net.sourceforge.ganttproject.AppKt|biz.ganttproject.app.GanttProjectFxApp" >/dev/null 2>&1
}

if is_ui_running; then
  echo "GanttProject UI already running — skipping launch."
  exit 0
fi

if [[ "$mode" == "core" ]]; then
  ./gradlew $GRADLE_OPTS "${gradle_opts[@]}" "${gradle_args[@]}" run
else
  if [[ -n "${DISPLAY:-}" || -n "${WAYLAND_DISPLAY:-}" ]]; then
    ./gradlew $GRADLE_OPTS "${gradle_opts[@]}" "${gradle_args[@]}" runApp
  elif command -v xvfb-run >/dev/null 2>&1; then
    xvfb-run -a ./gradlew $GRADLE_OPTS "${gradle_opts[@]}" "${gradle_args[@]}" runApp
  else
    echo "No graphical display detected and xvfb-run is unavailable." >&2
    echo "Run with --core, or install xvfb-run to launch the full app headlessly." >&2
    exit 1
  fi
fi