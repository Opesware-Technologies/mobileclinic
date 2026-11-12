#!/usr/bin/env bash
# ==============================================================================
# OPES Health Platform — GCP Regional Latency Probe (Run from Douala / Yaoundé)
# Measures TCP connect, TLS handshake, and HTTP TTFB across candidate GCP regions
# so Cloud Run, Cloud SQL, and Artifact Registry are co-located in the lowest-
# latency region for Cameroon clinical sites.
# ==============================================================================
set -euo pipefail

SAMPLES="${1:-10}"

declare -A REGION_ENDPOINTS=(
  ["europe-west1 (Belgium)"]="https://europe-west1-docker.pkg.dev"
  ["europe-west9 (Paris)"]="https://europe-west9-docker.pkg.dev"
  ["africa-south1 (Johannesburg)"]="https://africa-south1-docker.pkg.dev"
)

echo "=============================================================================="
echo " OPES Health Platform — GCP Region Latency Benchmark (${SAMPLES} samples/region)"
echo " Timestamp (UTC): $(date -u +"%Y-%m-%dT%H:%M:%SZ")"
echo "=============================================================================="
echo ""

for label in "${!REGION_ENDPOINTS[@]}"; do
  url="${REGION_ENDPOINTS[$label]}"
  echo ">>> Probing ${label} -> ${url}"
  total_connect=0
  total_tls=0
  total_ttfb=0

  for ((i = 1; i <= SAMPLES; i++)); do
    metrics=$(curl -o /dev/null -s -w "%{time_connect} %{time_appconnect} %{time_starttransfer}" "$url")
    read -r t_conn t_tls t_ttfb <<< "$metrics"
    printf "  Sample %2d: TCP=%6ss | TLS=%6ss | TTFB=%6ss\n" "$i" "$t_conn" "$t_tls" "$t_ttfb"
    total_connect=$(awk -v a="$total_connect" -v b="$t_conn" 'BEGIN { printf "%.6f", a + b }')
    total_tls=$(awk -v a="$total_tls" -v b="$t_tls" 'BEGIN { printf "%.6f", a + b }')
    total_ttfb=$(awk -v a="$total_ttfb" -v b="$t_ttfb" 'BEGIN { printf "%.6f", a + b }')
  done

  avg_connect=$(awk -v t="$total_connect" -v n="$SAMPLES" 'BEGIN { printf "%.1f", (t / n) * 1000 }')
  avg_tls=$(awk -v t="$total_tls" -v n="$SAMPLES" 'BEGIN { printf "%.1f", (t / n) * 1000 }')
  avg_ttfb=$(awk -v t="$total_ttfb" -v n="$SAMPLES" 'BEGIN { printf "%.1f", (t / n) * 1000 }')

  echo "  ----------------------------------------------------------------------------"
  echo "  AVERAGE (${label}): TCP=${avg_connect} ms | TLS=${avg_tls} ms | TTFB=${avg_ttfb} ms"
  echo ""
done

echo "Once you pick the winning region (e.g. europe-west1 or africa-south1), set:"
echo "  gh variable set GCP_REGION --body \"<region>\" --repo exerateanalytical/mobileclinic"
