#!/usr/bin/env bash
set -euo pipefail

# Offline Smart Delta Patch Generator for MS Player
# Usage:
#   ./tools/generate_delta_patch.sh <new_apk_path> [old_apk_path] [full_apk_drive_url] [patch_drive_url] [release_notes]
#
# Example:
#   ./tools/generate_delta_patch.sh dist/MS-Player-v2.9.0.apk release-archive/msplayer_v10_2.8.0.apk \
#     "https://drive.google.com/file/d/FULL_APK_ID/view" \
#     "https://drive.google.com/file/d/PATCH_ID/view" \
#     "MS Player v2.9.0 Smart Delta Update"

if [ "$#" -lt 1 ]; then
  echo "Usage: $0 <new_apk_path> [old_apk_path] [full_apk_url] [patch_url] [notes]"
  exit 1
fi

NEW_APK="$1"
OLD_APK="${2:-}"
FULL_URL="${3:-https://drive.google.com/file/d/REPLACE_WITH_FULL_APK_ID/view}"
PATCH_URL="${4:-https://drive.google.com/file/d/REPLACE_WITH_PATCH_ID/view}"
NOTES="${5:-MS Player verified smart update release.}"

GRADLE_ARGS=(
  ":app:generateDeltaPatch"
  "-PnewApk=$NEW_APK"
  "-ParchiveDir=release-archive"
  "-PoutDir=dist/delta-update"
  "-PfullUrl=$FULL_URL"
  "-PpatchUrl=$PATCH_URL"
  "-Pnotes=$NOTES"
)

if [ -n "$OLD_APK" ]; then
  GRADLE_ARGS+=("-PoldApk=$OLD_APK")
fi

if [ -x "./gradlew" ]; then
  ./gradlew "${GRADLE_ARGS[@]}"
else
  gradle "${GRADLE_ARGS[@]}"
fi
