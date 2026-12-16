#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../analytics"
umask 077
if [[ ! -f .env.dataset ]]; then
  (set -C; openssl rand -hex 24 > .env.dataset)
fi
export DATASET_PASSWORD
DATASET_PASSWORD=$(cat .env.dataset)

dataset_compose() {
  docker compose -f ../../compose.yaml --profile analytics --profile setup "$@"
}
dataset_sql() {
  dataset_compose exec -T analytics-postgres psql -X -U postgres -d analytics -v ON_ERROR_STOP=1
}
migrate_dataset() {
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
