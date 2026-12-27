#!/usr/bin/env bash
set -euo pipefail

project_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
"$project_dir/gradlew" -p "$project_dir" :app:assembleDebug "$@"
mkdir -p "$project_dir/dist"
cp "$project_dir/app/build/outputs/apk/debug/app-debug.apk" "$project_dir/dist/PRSS-debug.apk"
echo "Built $project_dir/dist/PRSS-debug.apk"
