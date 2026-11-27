#!/usr/bin/env bash
# Publish an UNSIGNED OTA update (Expo Starter plan: code signing off) to channel "preview".
# Usage: ota-publish.sh --runtime <fingerprint hash> --message "1.0.3: ..." [--repo /home/user/wt-int] [--rev HEAD] [--dry-run]
# Makes a snapshot exactly like the APK build (git archive of <rev> mobile/, own git repo, node_modules symlink, the repo's
# committed mobile/.gitignore), checks its Android fingerprint equals --runtime, then runs eas update with the preview env vars.
set -euo pipefail
REPO=/home/user/wt-int; REV=HEAD; RUNTIME=; MSG=; DRY=0
while [ $# -gt 0 ]; do case "$1" in
  --runtime) RUNTIME=$2; shift 2;; --message) MSG=$2; shift 2;; --repo) REPO=$2; shift 2;;
  --rev) REV=$2; shift 2;; --dry-run) DRY=1; shift;; *) echo "unknown arg $1" >&2; exit 2;; esac; done
[ -n "$RUNTIME" ] || { echo "--runtime <hash> required" >&2; exit 2; }
[ "$DRY" = 1 ] || [ -n "$MSG" ] || { echo "--message required" >&2; exit 2; }
SCRATCH=/tmp/claude-0/-home-user-mobileclinic/e0174ef2-1506-5e0e-91a7-2a4a213be862/scratchpad
SNAP="$SCRATCH/ota-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$SNAP"
git -C "$REPO" archive "$REV" mobile/ | tar -x -C "$SNAP"
cd "$SNAP/mobile"
cmp .gitignore <(git -C "$REPO" show "$REV:mobile/.gitignore")   # same .gitignore as the build snapshot
ln -s "$REPO/mobile/node_modules" node_modules
git init -q && git add -A && git -c user.email=ota@local -c user.name=ota commit -qm "ota snapshot $(git -C "$REPO" rev-parse --short "$REV")"
LOCAL=$(npx expo-updates fingerprint:generate --platform android 2>/dev/null | python3 -c 'import json,sys;print(json.load(sys.stdin)["hash"])')
echo "snapshot: $SNAP/mobile  local fingerprint: $LOCAL  expected runtime: $RUNTIME"
[ "$LOCAL" = "$RUNTIME" ] || { echo "FINGERPRINT MISMATCH: this update would reach no installed build. Ship a new APK instead." >&2; exit 1; }
[ "$DRY" = 1 ] && { echo "dry run: fingerprint matches, not publishing"; exit 0; }
echo "!!! WARNING: publishing an UNSIGNED OTA update (code signing is OFF on the Expo Starter plan) !!!" >&2
export EXPO_PUBLIC_API_BASE_URL=https://medicabria.com
export EXPO_PUBLIC_KEYCLOAK_ISSUER=https://medicabria.com/auth/realms/opes
export EXPO_PUBLIC_BROWSER_SIGNIN=1
export RELEASE_CHANNEL=preview
EXPO_TOKEN=${EXPO_TOKEN:-proxy-injected-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa} \
  npx -y eas-cli@16.28.0 update --channel preview --platform android --message "$MSG" --non-interactive
