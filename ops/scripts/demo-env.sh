#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
umask 077
set -C
{
  for key in BFF_SECRET ALICE_PASSWORD BOB_PASSWORD ADMIN_PASSWORD; do
    printf '%s=%s\n' "$key" "$(openssl rand -hex 18)"
  done
} > .env
