#!/usr/bin/env bash
set -euo pipefail

# Validate only at startup so standalone analytics needs no identity credentials.
: "${BFF_SECRET:?Run ops/scripts/demo-env.sh}"
: "${ALICE_PASSWORD:?Run ops/scripts/demo-env.sh}"
: "${BOB_PASSWORD:?Run ops/scripts/demo-env.sh}"
: "${ADMIN_PASSWORD:?Run ops/scripts/demo-env.sh}"

exec /opt/keycloak/bin/kc.sh start-dev --import-realm
