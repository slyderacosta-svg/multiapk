#!/usr/bin/env bash
set -euo pipefail
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
for attempt in 1 2 3 4; do
  set +e
  gradle --no-daemon "$@" 2>&1 | tee "$log"
  rc=${PIPESTATUS[0]}
  set -e
  if [ "$rc" -eq 0 ]; then exit 0; fi
  if ! grep -Eqi 'status code (429|502|503|504)|Too Many Requests|Read timed out|Connection reset|Connect timed out' "$log"; then exit "$rc"; fi
  if [ "$attempt" -eq 4 ]; then exit "$rc"; fi
  echo "::warning::Temporary dependency download failure, retry $attempt of 3"
  sleep "$((attempt * 30))"
done
