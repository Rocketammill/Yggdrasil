#!/usr/bin/env bash
set -euo pipefail

# Builds signed Yggdrasil release APK & AAB, and optionally publishes a GitHub Release.
# Usage:
#   ./scripts/build-release.sh                # build APK & AAB locally
#   ./scripts/build-release.sh v1.0.1         # build and publish GitHub Release v1.0.1 (requires gh CLI)

TAG="${1:-}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

KEYSTORE_PATH="${KEYSTORE_PATH:-$ROOT_DIR/my-upload-key.jks}"
STORE_PASSWORD="${STORE_PASSWORD:-}"
KEY_PASSWORD="${KEY_PASSWORD:-}"

if [ ! -f "$KEYSTORE_PATH" ]; then
  if [ -z "$STORE_PASSWORD" ]; then
    STORE_PASSWORD="$(openssl rand -hex 16)"
  fi
  if [ -z "$KEY_PASSWORD" ]; then
    KEY_PASSWORD="$STORE_PASSWORD"
  fi
  echo "No keystore found at $KEYSTORE_PATH — generating a temporary upload keystore..."
  keytool -genkeypair -v \
    -keystore "$KEYSTORE_PATH" \
    -storepass "$STORE_PASSWORD" \
    -alias upload \
    -keypass "$KEY_PASSWORD" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=Yggdrasil Release,O=Yggdrasil,C=US"
  echo "NOTE: Keep this keystore and passwords safe if you plan to publish updates."
elif [ -z "$STORE_PASSWORD" ] || [ -z "$KEY_PASSWORD" ]; then
  echo "Error: STORE_PASSWORD and KEY_PASSWORD must be set for existing keystore $KEYSTORE_PATH." >&2
  exit 1
fi

export KEYSTORE_PATH STORE_PASSWORD KEY_PASSWORD

if [ -f "./gradlew" ] && [ -f "./gradle/wrapper/gradle-wrapper.jar" ]; then
  chmod +x ./gradlew
  ./gradlew :app:assembleRelease :app:bundleRelease --stacktrace
else
  gradle :app:assembleRelease :app:bundleRelease --stacktrace
fi

APK_PATH="$(find app/build/outputs/apk/release -name '*.apk' | head -n 1)"
AAB_PATH="$(find app/build/outputs/bundle/release -name '*.aab' | head -n 1)"

echo ""
echo "Release build complete:"
[ -n "$APK_PATH" ] && echo "  APK: $APK_PATH"
[ -n "$AAB_PATH" ] && echo "  AAB: $AAB_PATH"

if [ -n "$TAG" ]; then
  if ! command -v gh >/dev/null 2>&1; then
    echo "Error: GitHub CLI ('gh') is not installed. Upload the APK/AAB manually or install gh." >&2
    exit 1
  fi
  FILES=()
  [ -n "$APK_PATH" ] && FILES+=("$APK_PATH")
  [ -n "$AAB_PATH" ] && FILES+=("$AAB_PATH")
  echo "Publishing GitHub Release $TAG..."
  gh release create "$TAG" "${FILES[@]}" --title "Yggdrasil $TAG" --generate-notes --latest
  echo "Published GitHub Release $TAG."
fi
