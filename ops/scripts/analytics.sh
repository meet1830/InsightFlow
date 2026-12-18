#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../analytics"
umask 077

dataset_compose() {
  local files=(-f ../../compose.yaml)
  if [[ "${NATIVE_ANALYTICS:-0}" == 1 ]]; then
    files+=(-f ../../ops/analytics/native.yaml)
  fi
  docker compose "${files[@]}" --profile analytics --profile setup "$@"
}

load_dataset_password() {
  if [[ ! -f .env.dataset ]]; then
    local volumes
    volumes=$(dataset_compose volumes -q)
    if [[ "$volumes" == *"_analytics-data"* ]]; then
      echo 'Existing volume found. Restore ops/analytics/.env.dataset before migrating.' >&2
      exit 1
    fi
    (set -C; openssl rand -hex 24 > .env.dataset)
  fi
  if [[ ! -s .env.dataset ]]; then
    echo 'Empty ops/analytics/.env.dataset. Restore the original database password.' >&2
    exit 1
  fi
  export DATASET_PASSWORD
  DATASET_PASSWORD=$(cat .env.dataset)
}

dataset_sql() {
  dataset_compose exec -T analytics-postgres psql -X -U postgres -d analytics -v ON_ERROR_STOP=1
}

start_postgres() {
  local output status
  if output=$(dataset_compose up -d --wait analytics-postgres 2>&1); then
    printf '%s\n' "$output"
    return 0
  else
    status=$?
  fi
  # A stopped container can retain a deleted network ID after Compose recreates the network.
  if [[ "$output" =~ network[[:space:]][0-9a-f]{64}[[:space:]]not[[:space:]]found ]]; then
    echo 'Stale Docker network. Recreating only analytics-postgres with its existing data volume.' >&2
    dataset_compose up -d --wait --force-recreate --no-deps analytics-postgres
  else
    printf '%s\n' "$output" >&2
    return "$status"
  fi
}

migrate_dataset() {
  # Validate before Compose loads the reader env file or psql consumes any input.
  local password
  if [[ ! -f .env.reader ]]; then
    password=$(openssl rand -hex 24)
    (set -C; printf 'ANALYTICS_PASSWORD=%s\n' "$password" > .env.reader)
  fi
  if ! password=$(LC_ALL=C awk '
      NR == 1 && /^ANALYTICS_PASSWORD=[0-9a-f]+$/ { sub(/^ANALYTICS_PASSWORD=/, ""); value = $0 }
      END { if (NR != 1 || length(value) != 48) exit 1; print value }
    ' .env.reader); then
    echo 'Invalid ops/analytics/.env.reader. Expected one ANALYTICS_PASSWORD entry with 48 lowercase hex digits.' >&2
    exit 1
  fi
  local writer
  if [[ ! -f .env.writer ]]; then
    (set -C; printf 'APP_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env.writer)
  fi
  writer=$(awk 'NR==1 && /^APP_PASSWORD=[0-9a-f]+$/ { sub(/^APP_PASSWORD=/,""); v=$0 }
      END { if (NR!=1 || length(v)!=48) exit 1; print v }' .env.writer) || {
    echo 'Invalid application credentials' >&2; exit 1;
  }
  load_dataset_password
  start_postgres
  dataset_compose run --rm --no-deps analytics-flyway
  dataset_sql <<'SQL'
SELECT 'CREATE ROLE insightflow_writer LOGIN' WHERE NOT EXISTS
  (SELECT 1 FROM pg_roles WHERE rolname='insightflow_writer') \gexec
SELECT 'CREATE DATABASE insightflow_app OWNER insightflow_writer' WHERE NOT EXISTS
  (SELECT 1 FROM pg_database WHERE datname='insightflow_app') \gexec
REVOKE CONNECT ON DATABASE insightflow_app FROM PUBLIC;
GRANT CONNECT ON DATABASE insightflow_app TO insightflow_writer;
REVOKE CONNECT ON DATABASE analytics FROM PUBLIC;
GRANT CONNECT ON DATABASE analytics TO analytics_reader;
\connect insightflow_app
CREATE EXTENSION IF NOT EXISTS vector;
SQL
  printf '\\password insightflow_writer\n%s\n%s\n' "$writer" "$writer" | dataset_sql
  # psql hashes the password before sending it to PostgreSQL.
  printf '\\password analytics_reader\n%s\n%s\n' "$password" "$password" | dataset_sql
}

prepare_dataset() {
  migrate_dataset
  dataset_sql < seed.sql
}

verify_dataset() {
  cat reference.sql verify.sql | dataset_sql
}

snapshot_dataset() {
  for table in regions customers categories products orders order_items payments returns; do
    echo "COPY (SELECT * FROM analytics.$table ORDER BY id) TO STDOUT;"
  done | dataset_sql
}

case "${1:-}" in
  migrate) migrate_dataset ;;
  setup) prepare_dataset ;;
  verify) verify_dataset ;;
  test)
    prepare_dataset
    verify_dataset
    first=$(snapshot_dataset)
    prepare_dataset
    verify_dataset
    second=$(snapshot_dataset)
    [[ "$first" == "$second" ]] || { echo 'Seed changed on replay' >&2; exit 1; }
    echo 'Analytics checks passed'
    ;;
  stop) dataset_compose stop analytics-postgres ;;
  *) echo 'Usage: analytics.sh migrate|setup|verify|test|stop' >&2; exit 2 ;;
esac
