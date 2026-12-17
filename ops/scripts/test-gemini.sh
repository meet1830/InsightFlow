#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
if [[ -z "${GEMINI_API_KEY:-}" && -f .env ]]; then
  GEMINI_API_KEY=$(sed -n 's/^GEMINI_API_KEY=//p' .env)
fi
: "${GEMINI_API_KEY:?Set GEMINI_API_KEY in the environment or root .env}"
export GEMINI_API_KEY
cd backend/insightflow-app
exec ./mvnw -ntp -Dtest=GeminiLiveIT test
