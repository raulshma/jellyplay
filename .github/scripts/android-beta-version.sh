#!/usr/bin/env bash
set -eo pipefail

if [ "$EVENT_NAME" = "workflow_dispatch" ]; then
  BASE="v${INPUT_VERSION}"
  echo "build_only=true" >> "$GITHUB_OUTPUT"
else
  # The branch carries the v (release-beta/v0.11.18); the dispatch
  # input does not (0.11.18).
  BASE="${BRANCH_NAME#release-beta/}"
  echo "build_only=false" >> "$GITHUB_OUTPUT"
fi
if ! [[ "$BASE" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  echo "::error::'$BASE' is not a plain vX.Y.Z. Name the branch release-beta/vX.Y.Z — the channel lives in the tag, not the branch."
  exit 1
fi

# git tag -l prints nothing (exit 0) when no tag matches.
latest_beta=$(git tag -l "${BASE}-beta.*" | sort -V | tail -n 1)
if [ -n "$latest_beta" ]; then
  ordinal=$(( ${latest_beta##*.} + 1 ))
else
  ordinal=1
fi
IFS='.' read -r major minor patch <<< "${BASE#v}"
patch_index=$(( major * 10000 + minor * 100 + patch ))
stride=100
# Keep the original codes through 0.11.x and 0.12.0-beta.6.
if (( patch_index < 1200 || (patch_index == 1200 && ordinal <= 6) )); then
  stride=10
fi
max_ordinal=$(( stride - 3 ))
if (( ordinal > max_ordinal )); then
  echo "::error::$BASE already has $max_ordinal betas. Cut the stable or bump the version."
  exit 1
fi
expected_code=$(( patch_index * stride - max_ordinal - 1 + ordinal ))
echo "expected_code=$expected_code" >> "$GITHUB_OUTPUT"

# A beta is a release candidate, so one of a version that already shipped is
# none. It would also code below that stable — and below anything the Beta
# app may have moved on to — so no Beta app could update to it.
if [ -n "$(git tag -l "$BASE")" ]; then
  echo "::error::Stable tag $BASE already exists — a beta of a shipped version is no release candidate, and no Beta app could update to it. Bump the version."
  exit 1
fi

previous_stable=$(git tag -l 'v[0-9]*' | grep -v -e '-' | sort -V | tail -n 1 || true)

BETA_TAG="${BASE}-beta.${ordinal}"
echo "Next beta tag: $BETA_TAG"
echo "Previous stable: ${previous_stable:-none}"
echo "Build only: $(cat "$GITHUB_OUTPUT" | grep -oE 'build_only=(true|false)')"
echo "tag=$BETA_TAG" >> "$GITHUB_OUTPUT"
echo "apk_version=${BETA_TAG#v}" >> "$GITHUB_OUTPUT"
echo "previous_stable=$previous_stable" >> "$GITHUB_OUTPUT"
