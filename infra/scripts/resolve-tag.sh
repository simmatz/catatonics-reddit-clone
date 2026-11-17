#!/usr/bin/env bash
# Usage: resolve-tag.sh <image-name>
# Prints the newest short-SHA tag (walking back along main) that exists in the registry.
set -euo pipefail
image="$1"
for sha in $(git rev-list --first-parent -n 100 HEAD); do
  tag="$(git rev-parse --short=8 "$sha")"
  if skopeo inspect --creds "gitlab-ci-token:${CI_JOB_TOKEN}" \
       "docker://${CI_REGISTRY_IMAGE}/${image}:${tag}" >/dev/null 2>&1; then
    echo "$tag"
    exit 0
  fi
done
echo "No tag found for ${image} in the last 100 commits" >&2
exit 1
