#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
export COMPOSE_PROJECT_NAME="insightflow-smoke-$$"
export WEB_PORT="${WEB_PORT:-18081}"
export IDP_PORT=18180
for key in BFF_SECRET ALICE_PASSWORD BOB_PASSWORD ADMIN_PASSWORD; do
  export "$key=$(openssl rand -hex 18)"
done
url="http://127.0.0.1:$WEB_PORT"
cleanup() {
  if [ "$?" -ne 0 ]; then
    docker compose logs --tail 40
  fi
  docker compose down
}
trap cleanup EXIT
docker compose up --build --wait --wait-timeout 100
check_page() {
  curl -fsS --max-time 5 "$url/" | grep -q 'id="root"'
}
check_health() {
  curl -fsS --max-time 5 --retry 6 --retry-delay 2 "$url/api/health" |
    python3 -c 'import json,sys; assert json.load(sys.stdin)=={"status":"UP"}'
}
check_page
check_health
curl -sS "$url/api/v1/me" | python3 -c 'import json,sys; p=json.load(sys.stdin); assert p["status"]==401 and p["requestId"]'
curl -sS -o /dev/null -w '%{redirect_url}' "$url/api/login/keycloak" | grep -q 'code_challenge_method=S256'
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
docker compose up -d --wait --wait-timeout 100
check_health
echo "Backend recovered"
