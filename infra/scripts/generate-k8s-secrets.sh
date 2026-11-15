#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/../.."

OUTPUT="infra/k8s/reddit-secrets.local.yaml"

if [[ -e "$OUTPUT" ]]; then
  echo "Secret file already exists, keeping it: $OUTPUT"
  exit 0
fi

umask 077

random_password() {
  openssl rand -hex 24
}

# Written to a temporary file first, so a failure does not leave an empty or partial $OUTPUT
tmp="$(mktemp)"
trap 'rm -f "$tmp"' EXIT

kubectl create secret generic reddit-secrets \
  --namespace=ns-catatonics-staging \
  --from-literal=postgres-password="$(random_password)" \
  --from-literal=reddit-migrator-password="$(random_password)" \
  --from-literal=reddit-app-password="$(random_password)" \
  --from-literal=keycloak-db-password="$(random_password)" \
  --from-literal=keycloak-admin-user="admin" \
  --from-literal=keycloak-admin-password="$(random_password)" \
  --from-literal=minio-root-user="silo-admin" \
  --from-literal=minio-root-password="$(random_password)" \
  --dry-run=client \
  -o yaml > "$tmp"

mv "$tmp" "$OUTPUT"
echo "Created $OUTPUT"
