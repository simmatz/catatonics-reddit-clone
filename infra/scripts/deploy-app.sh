#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/../.."

docker compose -f infra/docker-compose.yml -f infra/docker-compose.prod.yml --env-file .env up -d --build "$1"

docker image prune -f
docker builder prune -f --filter until=72h
