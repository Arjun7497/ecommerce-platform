#!/usr/bin/env bash
# Push the current AWS credentials to GitHub Actions repo secrets.
# Run this after each new KodeKloud playground session / credential expiry.
#
# Usage:
#   scripts/refresh-aws-secrets.sh
#
# Requires: aws CLI (configured), gh CLI (authenticated: `gh auth login`).
set -euo pipefail

command -v aws >/dev/null || { echo "aws CLI not found" >&2; exit 1; }
command -v gh  >/dev/null || { echo "gh CLI not found (install from https://cli.github.com and run 'gh auth login')" >&2; exit 1; }

# Prints lines like: export AWS_ACCESS_KEY_ID=...
creds="$(aws configure export-credentials --format env)" || {
  echo "No AWS credentials found in this shell. Set AWS_ACCESS_KEY_ID, AWS_SECRET_ACCESS_KEY and AWS_SESSION_TOKEN first." >&2
  exit 1
}
eval "$creds"
AWS_SESSION_TOKEN="${AWS_SESSION_TOKEN:-}"

echo "Credentials belong to: $(AWS_ACCESS_KEY_ID=$AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY=$AWS_SECRET_ACCESS_KEY AWS_SESSION_TOKEN=$AWS_SESSION_TOKEN aws sts get-caller-identity --query Arn --output text)"

gh secret set AWS_ACCESS_KEY_ID     --body "$AWS_ACCESS_KEY_ID"
gh secret set AWS_SECRET_ACCESS_KEY --body "$AWS_SECRET_ACCESS_KEY"
# Empty token (long-lived IAM user keys) would make gh fail, so skip it in that case.
if [[ -n "$AWS_SESSION_TOKEN" ]]; then
  gh secret set AWS_SESSION_TOKEN --body "$AWS_SESSION_TOKEN"
else
  echo "No session token present; leaving AWS_SESSION_TOKEN secret unchanged." >&2
fi

echo "GitHub secrets updated."
