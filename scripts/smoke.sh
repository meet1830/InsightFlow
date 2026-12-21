#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export GEMINI_API_KEY="" MODEL_ENABLED=false
export COMPOSE_PROJECT_NAME="insightflow-smoke-$$"
export WEB_PORT="${WEB_PORT:-18081}"
export REDIS_PORT=26379 DB_PORT=25432 IDP_PORT=28080
url="http://127.0.0.1:$WEB_PORT"
cookies=$(mktemp)
cleanup() {
  if [ "$?" -ne 0 ]; then
    docker compose logs --tail 40
  fi
  rm -f "$cookies"
  docker compose down -v
}
trap cleanup EXIT
docker compose up --build --wait --wait-timeout 200
check_page() {
  curl -fsS --max-time 5 "$url/" | grep -q 'id="root"'
}
check_health() {
  curl -fsS --max-time 5 --retry 6 --retry-delay 2 "$url/api/health" |
    python3 -c 'import json,sys; assert json.load(sys.stdin)=={"status":"UP"}'
}
check_page
check_health
curl -sS --max-time 5 "$url/api/v1/me" |
  python3 -c 'import json,sys; p=json.load(sys.stdin); assert p["status"]==401 and p["requestId"]'

curl -sS --max-time 5 "$url/api/missing" |
  python3 -c 'import json,sys; p=json.load(sys.stdin); assert p["status"]==404 and p["errorCode"]=="NOT_FOUND" and p["requestId"]'
docker compose logs --no-log-prefix backend | python3 -c '
import json, sys
events = [json.loads(line) for line in sys.stdin if line.startswith("{")]
assert any(e.get("requestId") and e.get("status")==404 and "durationMs" in e for e in events), "Missing structured request log"
'
docker compose stop backend
check_page
case "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$url/api/health")" in
  502|503|504) echo "Backend outage detected" ;;
  *) exit 1 ;;
esac
docker compose up -d --wait --wait-timeout 200
check_health
echo "Backend recovered"

# Start the authorization flow without following the redirect or using credentials.
curl -fsS --max-time 5 -c "$cookies" -o /dev/null "$url/oauth2/authorization/keycloak"
grep -q SESSION "$cookies"
docker compose stop redis
curl -sS --max-time 10 -b "$cookies" "$url/api/v1/me" |
  python3 -c 'import json,sys; p=json.load(sys.stdin); assert p["status"]==503 and p["errorCode"]=="SERVICE_UNAVAILABLE" and p["requestId"]'
docker compose start redis
check_health
echo "Session storage recovered"
