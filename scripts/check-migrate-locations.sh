#!/usr/bin/env bash
# Read-only check: the Flyway `migrate` steps must cover EVERY per-module folder under src/main/resources/db/migration and nothing else
# (no files, no folder root, no db/demo). Runs the real shell snippet from both compose files (with compose's $$ unescaped) against the
# real tree, and the MODULES discovery of scripts/backup-restore-rehearsal.sh. No Docker needed.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MIG="$ROOT/src/main/resources/db/migration"
expected="$(find "$MIG" -mindepth 1 -maxdepth 1 -type d -printf '%f\n' | grep -vx demo | sort | sed 's|^|filesystem:/migrations/|')"
[ -n "$expected" ] || { echo "FAIL no module folders found"; exit 1; }
bad=0
for f in deploy/compose/docker-compose.yml docker-compose.local.yml; do
    # the literal block of the migrate service: lines after "- |" up to the exec line, $$ -> $, /migrations/*/ -> the real folder
    snippet="$(awk '/^  migrate:/{m=1} m&&/^      - \|/{b=1;next} b&&/exec flyway/{exit} b{print}' "$ROOT/$f" | sed 's/\$\$/$/g')"
    [ -n "$snippet" ] || { echo "FAIL $f: migrate discovery snippet not found"; bad=1; continue; }
    got="$(cd "$MIG" && sh -c "$(printf '%s\n' "$snippet" | sed "s|for d in /migrations/\*/|for d in \"$MIG\"/*/|"); printf '%s\n' \"\$L\"" 2>/dev/null | tail -1 | tr ',' '\n' | sort)"
    if [ "$got" = "$expected" ]; then echo "ok    $f ($(wc -l <<< "$got") locations)"; else echo "FAIL  $f"; diff <(echo "$expected") <(echo "$got") || true; bad=1; fi
done
got="$(MIGRATIONS="$MIG" bash -c "$(grep -E '^(MODULES=\(\)|for d in "\$\{MIGRATIONS\}")' "$ROOT/scripts/backup-restore-rehearsal.sh"); printf 'filesystem:/migrations/%s\n' \"\${MODULES[@]}\"" | sort)"
if [ "$got" = "$expected" ]; then echo "ok    scripts/backup-restore-rehearsal.sh ($(wc -l <<< "$got") modules)"; else echo "FAIL  scripts/backup-restore-rehearsal.sh"; diff <(echo "$expected") <(echo "$got") || true; bad=1; fi
[ "$bad" = 0 ]
