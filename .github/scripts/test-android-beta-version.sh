#!/usr/bin/env bash
# Exercise the release step with real tags, isolated from the checkout and runner outputs.
set -euo pipefail
script="$(cd "$(dirname "$0")" && pwd)/android-beta-version.sh"
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
cd "$scratch"
git init -q
git -c user.name=Test -c user.email=test@example.invalid -c commit.gpgSign=false commit --allow-empty -qm fixture
export GITHUB_OUTPUT="$scratch/output"

expect_beta() {
    local version=$1 ordinal=$2 code=$3 event=${4:-push}
    EVENT_NAME="$event" BRANCH_NAME="release-beta/v$version" INPUT_VERSION="$version" bash "$script"
    grep -Fxq "tag=v$version-beta.$ordinal" "$GITHUB_OUTPUT"
    grep -Fxq "apk_version=$version-beta.$ordinal" "$GITHUB_OUTPUT"
    grep -Fxq "expected_code=$code" "$GITHUB_OUTPUT"
    if [[ $event == workflow_dispatch ]]; then
        grep -Fxq 'build_only=true' "$GITHUB_OUTPUT"
    else
        grep -Fxq 'build_only=false' "$GITHUB_OUTPUT"
    fi
    : > "$GITHUB_OUTPUT"
}

expect_rejection() {
    if EVENT_NAME=push BRANCH_NAME="release-beta/v$1" bash "$script" > log; then
        echo "Unexpectedly accepted $1" >&2
        exit 1
    fi
    grep -Fq "$2" log
    : > "$GITHUB_OUTPUT"
}

git tag v0.11.18-beta.6
expect_beta 0.11.18 7 11179
git tag v0.11.18-beta.7
expect_rejection 0.11.18 "already has 7 betas"
git tag v0.12.0-beta.5
expect_beta 0.12.0 6 11998
git tag v0.12.0-beta.6
expect_beta 0.12.0 7 119909
git tag v0.12.0-beta.9
git tag v0.12.0-beta.10
expect_beta 0.12.0 11 119913 workflow_dispatch
git tag v0.12.0-beta.96
expect_beta 0.12.0 97 119999
git tag v0.12.0-beta.97
expect_rejection 0.12.0 "already has 97 betas"
expect_beta 0.12.1 1 120003
git tag v0.12.1
expect_rejection 0.12.1 "Stable tag v0.12.1 already exists"
