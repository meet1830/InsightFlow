#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
root=$PWD
work=$(mktemp -d)
export COMPOSE_PROJECT_NAME="insightflow-schema-$$"
export NATIVE_ANALYTICS=1
export ANALYTICS_PORT=${TEST_ANALYTICS_PORT:-55439}
mkdir -p "$work/ops/analytics" "$work/ops/scripts"
cp compose.yaml "$work/"
cp ops/scripts/analytics.sh "$work/ops/scripts/"
cp -R ops/analytics/migrations ops/analytics/native.yaml ops/analytics/*.sql "$work/ops/analytics/"
cleanup() {
  docker compose -f "$work/compose.yaml" -f "$work/ops/analytics/native.yaml" --profile setup down -v
  rm -rf "$work"
}
trap cleanup EXIT
reader="$work/ops/analytics/.env.reader"
for extra in '# extra line' 'ANALYTICS_PASSWORD=duplicate'; do
  printf 'ANALYTICS_PASSWORD=%048d\n%s\n' 0 "$extra" > "$reader"
  if output=$("$work/ops/scripts/analytics.sh" migrate 2>&1); then
    echo 'Malformed reader credentials were accepted' >&2
    exit 1
  fi
  [[ "$output" == 'Invalid ops/analytics/.env.reader.'* && "$output" != *00000000* ]]
done
rm "$reader"
"$work/ops/scripts/analytics.sh" test
# Simulate a removed Compose network while the disposable database is stopped.
"$work/ops/scripts/analytics.sh" stop
docker network rm "${COMPOSE_PROJECT_NAME}_analytics"
"$work/ops/scripts/analytics.sh" migrate
"$work/ops/scripts/analytics.sh" verify
export ANALYTICS_URL="jdbc:postgresql://127.0.0.1:$ANALYTICS_PORT/analytics"
export ANALYTICS_PASSWORD="$(cut -d= -f2 "$work/ops/analytics/.env.reader")"
export SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:$ANALYTICS_PORT/insightflow_app"
export APP_PASSWORD="$(cut -d= -f2 "$work/ops/analytics/.env.writer")"
export DISCOVERY_TEST_OWNER="$(cat "$work/ops/analytics/.env.dataset")"
cd "$root/backend/insightflow-app"
./mvnw -B -ntp -Dtest=PostgresDiscoveryIT,QueryExecutionIT,WorkspaceTest,BusinessGlossaryIT test
