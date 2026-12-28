#!/bin/bash
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive
apt-get -o Acquire::Retries=3 update
apt-get -o Acquire::Retries=3 install -y docker.io docker-compose-v2 curl python3
systemctl enable --now docker
docker compose version
install -d -m 0700 /opt/insightflow
