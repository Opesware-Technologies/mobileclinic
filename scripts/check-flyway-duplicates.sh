#!/usr/bin/env bash
# Read-only: report duplicate Flyway version numbers across db/migration/** (per-module folders).
# Usage: scripts/check-flyway-duplicates.sh [ref]   (default: the working tree; with a ref it reads git objects of that ref, e.g. origin/main)
set -euo pipefail
REF="${1:-}"
DIR="src/main/resources/db/migration"
if [ -n "$REF" ]; then LIST=$(git ls-tree -r --name-only "$REF" -- "$DIR"); else LIST=$(find "$DIR" -type f); fi
echo "$LIST" | grep -E '/V[0-9]+(_[0-9]+)*__.*\.sql$' | awk -F/ '{n=$NF; sub(/^V/,"",n); sub(/__.*/,"",n); print n"\t"$0}' | sort -t$'\t' -k1,1 > /tmp/flyway-versions.$$
total=$(wc -l < /tmp/flyway-versions.$$)
dups=$(cut -f1 /tmp/flyway-versions.$$ | uniq -d)
echo "migrations: $total"
if [ -n "$dups" ]; then echo "DUPLICATE VERSIONS:"; for v in $dups; do grep -P "^$v\t" /tmp/flyway-versions.$$; done; rm -f /tmp/flyway-versions.$$; exit 1; fi
rm -f /tmp/flyway-versions.$$; echo "no duplicate versions"
