#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/../.."

export COMMIT_HASH=$(git rev-parse --short HEAD)

docker compose -f infra/docker-compose.yml -f infra/docker-compose.prod.yml --env-file .env up -d --build --wait --wait-timeout 180 "$1"

docker image prune -f
docker builder prune -f --filter until=72h
