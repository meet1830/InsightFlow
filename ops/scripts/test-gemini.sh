#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
case "$*" in
  "") test_class=GeminiLiveIT ;;
  planning) test_class=PlanningLiveIT ;;
  *) echo "Usage: $0 [planning]" >&2; exit 2 ;;
esac
if [[ -z "${GEMINI_API_KEY:-}" && -f .env ]]; then
  GEMINI_API_KEY=$(sed -n 's/^GEMINI_API_KEY=//p' .env)
fi
: "${GEMINI_API_KEY:?Set GEMINI_API_KEY in the environment or root .env}"
export GEMINI_API_KEY
cd backend/insightflow-app
exec ./mvnw -ntp -Dtest="$test_class" test
