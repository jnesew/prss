#!/usr/bin/env bash
set -euo pipefail

project_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$project_dir"
mkdir -p build/security
# A failed resolution must not leave an earlier inventory or clean report looking current.
rm -f build/security/inventory.json build/security/github-advisories.json
./gradlew --no-configuration-cache securityInventory
exec python3 scripts/audit-dependencies.py
