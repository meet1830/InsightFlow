#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../analytics"
umask 077

dataset_compose() {
  docker compose -f ../../compose.yaml --profile analytics --profile setup "$@"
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

migrate_dataset() {
  load_dataset_password
  dataset_compose up -d --wait analytics-postgres
  dataset_compose run --rm --no-deps analytics-flyway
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
