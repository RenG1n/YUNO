#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GO_VERSION="${GO_VERSION:-1.27.0}"
GOMOBILE_VERSION="${GOMOBILE_VERSION:-latest}"
ANDROID_NDK_VERSION="${ANDROID_NDK_VERSION:-27.2.12479018}"

if ! command -v go >/dev/null 2>&1; then
  echo "Go ${GO_VERSION} is required. Install it before running this script." >&2
  exit 1
fi
if [[ -z "${ANDROID_HOME:-}" ]]; then
  echo "Set ANDROID_HOME to your Android SDK directory." >&2
  exit 1
fi

export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_HOME}/ndk/${ANDROID_NDK_VERSION}}"
if [[ ! -d "${ANDROID_NDK_HOME}" ]]; then
  echo "Android NDK not found at ${ANDROID_NDK_HOME}. Install NDK ${ANDROID_NDK_VERSION}." >&2
  exit 1
fi

go install golang.org/x/mobile/cmd/gomobile@${GOMOBILE_VERSION}
export PATH="$(go env GOPATH)/bin:${PATH}"
gomobile init
mkdir -p "${ROOT}/app/libs"
cd "${ROOT}/xraybridge"
go mod tidy
gomobile bind -v -ldflags='-s -w -checklinkname=0' -target=android -androidapi 23 -o "${ROOT}/app/libs/xray.aar" .
echo "Created app/libs/xray.aar"
