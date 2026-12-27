#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export GEMINI_API_KEY="" MODEL_ENABLED=false
export COMPOSE_PROJECT_NAME="insightflow-smoke-$$"
export WEB_PORT="${WEB_PORT:-18081}"
export REDIS_PORT=36379 DB_PORT=35432 IDP_PORT=38080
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
migration_history() {
  docker compose exec -T database psql -XAt -U insightflow -d insightflow -v ON_ERROR_STOP=1 \
    -c 'SELECT script FROM flyway_schema_history WHERE success ORDER BY script COLLATE "C"'
}
expected=$(find backend/insightflow-app/src/main/resources/db/{migration,demo} -name 'V*.sql' -exec basename {} \; | LC_ALL=C sort)
check_page
check_health
history=$(migration_history)
[[ -n "$expected" && "$history" == "$expected" ]] || { echo "Unexpected demo migration history"; exit 1; }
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
[[ "$(migration_history)" == "$history" ]] || { echo "Migration history changed on restart"; exit 1; }
echo "Backend recovered with unchanged demo migrations"

# Start the authorization flow without following the redirect or using credentials.
curl -fsS --max-time 5 -c "$cookies" -o /dev/null "$url/oauth2/authorization/keycloak"
grep -q SESSION "$cookies"
docker compose stop redis
curl -sS --max-time 10 -b "$cookies" "$url/api/v1/me" |
  python3 -c 'import json,sys; p=json.load(sys.stdin); assert p["status"]==503 and p["errorCode"]=="SERVICE_UNAVAILABLE" and p["requestId"]'
docker compose start redis
check_health
echo "Session storage recovered"
