#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
root=$PWD
work=$(mktemp -d)
# Build a disposable stack so smoke setup never changes local credentials or data.
mkdir -p "$work"/{backend/insightflow-app,ops/analytics,ops/scripts}
cp compose.yaml "$work/"
cp -R ops/keycloak "$work/ops/"
cp ops/scripts/analytics.sh "$work/ops/scripts/"
cp -R ops/analytics/migrations ops/analytics/*.sql "$work/ops/analytics/"
cp -R backend/insightflow-app/{.mvn,mvnw,pom.xml,Dockerfile,.dockerignore,src} "$work/backend/insightflow-app/"
if [[ ${BROWSER_TEST:-0} == 1 ]]; then
  cp ops/smoke/FixtureConfiguration.java "$work/backend/insightflow-app/src/main/java/com/meetmehta/insightflow/analysis/internal/"
fi
ln -s "$root/frontend" "$work/frontend"
cd "$work"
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
  docker compose --profile setup down -v
  cd "$root"
  rm -rf "$work"
}
trap cleanup EXIT
./ops/scripts/analytics.sh setup
export DATASET_PASSWORD="$(cat ops/analytics/.env.dataset)"
export COMPOSE_PROFILES=analytics ANALYTICS_BATCH_SIZE=2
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
if [[ ${BROWSER_TEST:-0} == 1 ]]; then
  (cd "$root/frontend" && BASE_URL="$url" node smoke/browser.mjs)
fi
docker compose stop backend
check_page
case "$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$url/api/health")" in
  502|503|504) echo "Backend outage detected" ;;
  *) exit 1 ;;
esac
docker compose up -d --wait --wait-timeout 100
check_health
echo "Backend recovered"
