#!/usr/bin/env bash
# ==============================================================================
# OPES Health Platform — GitHub Branch Protection & Environment Gate Setup
# Enforces PR review by CODEOWNERS (@exerateanalytical), enforce_admins: true,
# required CI status checks (backend-verify, frontend-and-parity-verify),
# linear history, no force pushes, no deletions, and manual approval on the
# `production` deployment environment.
# ==============================================================================
set -euo pipefail

REPO="${1:-exerateanalytical/mobileclinic}"
BRANCH="main"

echo "Applying strict branch protection rules to ${REPO}:${BRANCH}..."

gh api \
  --method PUT \
  -H "Accept: application/vnd.github+json" \
  "/repos/${REPO}/branches/${BRANCH}/protection" \
  --input - << 'EOF'
{
  "required_status_checks": {
    "strict": true,
    "contexts": [
      "backend-verify",
      "frontend-and-parity-verify"
    ]
  },
  "enforce_admins": true,
  "required_pull_request_reviews": {
    "dismiss_stale_reviews": true,
    "require_code_owner_reviews": true,
    "required_approving_review_count": 1,
    "require_last_push_approval": true
  },
  "restrictions": null,
  "required_linear_history": true,
  "allow_force_pushes": false,
  "allow_deletions": false,
  "required_conversation_resolution": true
}
EOF

echo "Configuring 'staging' and 'production' GitHub Environments on ${REPO}..."
gh api --method PUT -H "Accept: application/vnd.github+json" "/repos/${REPO}/environments/staging"

OWNER_ID=$(gh api "/users/exerateanalytical" --jq '.id')
gh api \
  --method PUT \
  -H "Accept: application/vnd.github+json" \
  "/repos/${REPO}/environments/production" \
  --input - << EOF
{
  "wait_timer": 0,
  "prevent_self_review": true,
  "reviewers": [
    {
      "type": "User",
      "id": ${OWNER_ID}
    }
  ],
  "deployment_branch_policy": {
    "protected_branches": true,
    "custom_branch_policies": false
  }
}
EOF

echo "Branch protection and environment gates configured successfully."
